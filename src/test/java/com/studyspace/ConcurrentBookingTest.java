package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.entity.Booking;
import com.studyspace.vo.BookingVO;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;

class ConcurrentBookingTest extends BookingTestData {
    private record Attempt(Long student, Long seat, LocalDateTime from) {}
    private record Result(BookingVO booking, BusinessException failure) {}

    @Test
    void onlyOneConcurrentRequestCanBookTheSameSeatAndTime() throws Exception {
        List<Attempt> requests = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            requests.add(new Attempt(i == 0 ? userId : addStudent(), seatId, start));
        }

        List<Result> results = submitTogether(requests);
        assertOneWinner(results, ResultCode.SEAT_ALREADY_BOOKED);
        assertEquals(1, bookingMapper.countSeatOverlap(seatId, start, start.plusHours(2)));
        assertEquals(1, bookingMapper.countActiveByRoom(roomId));
    }

    @Test
    void sameUserCannotReserveTwoSeatsForTheSameTime() throws Exception {
        Long other = addSeat();
        List<Attempt> requests = List.of(new Attempt(userId, seatId, start), new Attempt(userId, other, start));
        List<Result> results = submitTogether(requests);

        assertOneWinner(results, ResultCode.BOOKING_TIME_CONFLICT);
        assertEquals(1, bookingMapper.countUserOverlap(userId, start, start.plusHours(2)));
        assertEquals(1, bookingMapper.countActiveByRoom(roomId));
    }

    @Test
    void twoExistingBookingsLeaveOnlyOnePlaceForConcurrentRequests() throws Exception {
        insertBooking(userId, seatId, start, start.plusHours(1), "PENDING_CHECKIN");
        insertBooking(userId, seatId, start.plusHours(1), start.plusHours(2), "PENDING_CHECKIN");
        List<Attempt> requests = List.of(new Attempt(userId, seatId, start.plusHours(2)),
                new Attempt(userId, addSeat(), start.plusHours(4)));
        List<Result> results = submitTogether(requests);

        assertOneWinner(results, ResultCode.BOOKING_DAILY_LIMIT);
        LocalDateTime day = start.toLocalDate().atStartOfDay();
        assertEquals(3, bookingMapper.countUserBookingsOnDay(userId, day, day.plusDays(1)));
        assertEquals(3, bookingMapper.countActiveByRoom(roomId));
    }

    @Test
    void adjacentTimesOnOneSeatBothSucceed() throws Exception {
        List<Attempt> requests = List.of(new Attempt(userId, seatId, start),
                new Attempt(addStudent(), seatId, start.plusHours(2)));
        List<Result> results = submitTogether(requests);

        assertNumbersMatchIds(results);
        assertEquals(2, bookingMapper.countActiveByRoom(roomId));
        assertEquals(1, bookingMapper.countSeatOverlap(seatId, start, start.plusHours(2)));
        assertEquals(1, bookingMapper.countSeatOverlap(seatId, start.plusHours(2), start.plusHours(4)));
    }

    @Test
    void simultaneousBookingsOnDifferentSeatsUseUniquePrimaryKeys() throws Exception {
        List<Attempt> requests = new ArrayList<>();
        requests.add(new Attempt(userId, seatId, start));
        for (int i = 1; i < 12; i++) {
            requests.add(new Attempt(addStudent(), addSeat(), start));
        }
        List<Result> results = submitTogether(requests);

        assertNumbersMatchIds(results);
        assertEquals(12, bookingMapper.countActiveByRoom(roomId));
        int seconds = jdbc.queryForObject("""
                SELECT COUNT(DISTINCT b.create_time) FROM booking b JOIN seat s ON s.id = b.seat_id
                WHERE s.room_id = ?
                """, Integer.class, roomId);
        assertTrue(seconds < 12, "至少两笔实际在同一秒落库");
        assertNoTemporaryNumber();
    }

    @Test
    void duplicateFinalNumberRollsBackInsertAndSendsNothing() {
        Booking existing = insertBooking(userId, seatId, start, start.plusHours(1), "CANCELLED");
        String conflict = "BK-" + (existing.getId() + 1);
        jdbc.update("UPDATE booking SET booking_no = ? WHERE id = ?", conflict, existing.getId());

        assertThrows(DuplicateKeyException.class,
                () -> bookingService.create(userId, request(seatId, start, start.plusHours(2))));

        assertEquals(1, bookingMapper.countAllByRoom(roomId));
        assertEquals(conflict, bookingMapper.selectById(existing.getId()).getBookingNo());
        assertNoTemporaryNumber();
        verifyNoInteractions(rabbitTemplate);
    }

    private List<Result> submitTogether(List<Attempt> requests) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(requests.size());
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Result>> futures = new ArrayList<>();
        try {
            for (Attempt attempt : requests) {
                futures.add(pool.submit(() -> submit(attempt, ready, go)));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            List<Result> results = new ArrayList<>();
            for (Future<Result> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            go.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private Result submit(Attempt attempt, CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        var body = request(attempt.seat(), attempt.from(), attempt.from().plusHours(2));
        ready.countDown();
        assertTrue(go.await(10, TimeUnit.SECONDS));
        try {
            return new Result(bookingService.create(attempt.student(), body), null);
        } catch (BusinessException exception) {
            return new Result(null, exception);
        }
    }

    private void assertOneWinner(List<Result> results, ResultCode expected) {
        int successes = 0;
        for (Result result : results) {
            if (result.booking() != null) {
                successes++;
            } else {
                assertEquals(expected.getCode(), result.failure().getCode());
            }
        }
        assertEquals(1, successes);
    }

    private void assertNumbersMatchIds(List<Result> results) {
        Set<String> numbers = new HashSet<>();
        for (Result result : results) {
            assertNull(result.failure());
            BookingVO view = result.booking();
            Booking saved = bookingMapper.selectById(view.getId());
            assertEquals("BK-" + saved.getId(), saved.getBookingNo());
            assertEquals(saved.getBookingNo(), view.getBookingNo());
            assertTrue(view.getCheckInCode().matches("[0-9]{4}"));
            assertTrue(numbers.add(view.getBookingNo()));
        }
        assertEquals(results.size(), numbers.size());
    }

    private void assertNoTemporaryNumber() {
        int count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM booking b JOIN seat s ON s.id = b.seat_id
                WHERE s.room_id = ? AND b.booking_no LIKE 'TMP-%'
                """, Integer.class, roomId);
        assertEquals(0, count);
    }
}
