package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.entity.Booking;
import com.studyspace.enums.NotifyEvent;
import com.studyspace.mapper.CheckInMapper;
import com.studyspace.service.CheckInService;
import com.studyspace.service.impl.CheckInTransaction;
import com.studyspace.vo.BookingVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;

class CheckInConflictTest extends BookingTestData {
    @Autowired private CheckInService checkInService;
    @Autowired private CheckInMapper checkInMapper;
    @Autowired private CheckInTransaction transaction;
    private final LocalDateTime now = LocalDateTime.now().withNano(0);

    @Test
    void studentCanRetryWithSameCodeWhenPreviousUserLeavesEarly() {
        Long previousUser = addStudent();
        LocalDateTime change = now.plusMinutes(10);
        Booking previous = inUse(previousUser, seatId, change);
        Booking next = pending(seatId, change);

        BusinessException failure = rejected(next, userId, "1234", ResultCode.SEAT_STILL_IN_USE);
        assertTrue(failure.getMessage().contains("稍后重试"));
        assertPending(next);
        assertEquals(100, userMapper.selectById(userId).getCreditScore());
        assertTrue(checkInService.checkOut(previous.getId(), previousUser).isEarlyCheckOut());

        BookingVO signed = checkInService.checkIn(next.getId(), userId, "1234");
        assertEquals("CHECKED_IN", signed.getStatus());
        assertNull(bookingMapper.selectById(next.getId()).getCheckInCode());
        assertEquals("COMPLETED", bookingMapper.selectById(previous.getId()).getStatus());
    }

    @Test
    void newSeatRequiresCheckoutOfStudentsOtherSeat() {
        LocalDateTime change = now.plusMinutes(10);
        Booking previous = inUse(userId, seatId, change);
        Booking next = pending(addSeat(), change);

        BusinessException failure = rejected(next, userId, "1234", ResultCode.USER_STILL_CHECKED_IN);
        assertTrue(failure.getMessage().contains("先签退原座位"));
        assertPending(next);
        checkInService.checkOut(previous.getId(), userId);
        checkInService.checkIn(next.getId(), userId, "1234");

        assertEquals("CHECKED_IN", bookingMapper.selectById(next.getId()).getStatus());
        assertTrue(checkInMapper.selectUsingByUser(userId, next.getId()).isEmpty());
    }

    @Test
    void expiredSeatIsCompletedEvenWhenSchedulerHasNotRun() {
        LocalDateTime change = now.minusMinutes(2);
        Booking previous = inUse(addStudent(), seatId, change);
        Booking next = pending(seatId, change);

        checkInService.checkIn(next.getId(), userId, "1234");
        checkInService.completeExpired(previous.getId());

        assertCompletedOnce(previous, next);
    }

    @Test
    void expiredBookingOnAnotherSeatAlsoFinishesAtScheduledTime() {
        LocalDateTime change = now.minusMinutes(1);
        Booking previous = inUse(userId, seatId, change);
        Booking next = pending(addSeat(), change);
        checkInService.checkIn(next.getId(), userId, "1234");
        assertCompletedOnce(previous, next);
    }

    @Test
    void checkInAndSchedulerRacingToCompleteNotifyOnlyOnce() throws Exception {
        LocalDateTime change = now.minusMinutes(1);
        Booking previous = inUse(addStudent(), seatId, change);
        Booking next = pending(seatId, change);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Future<?> checkIn = pool.submit(() -> {
                ready.countDown();
                assertTrue(go.await(10, TimeUnit.SECONDS));
                return checkInService.checkIn(next.getId(), userId, "1234");
            });
            Future<?> scheduled = pool.submit(() -> {
                ready.countDown();
                assertTrue(go.await(10, TimeUnit.SECONDS));
                checkInService.completeExpired(previous.getId());
                return null;
            });
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            checkIn.get(10, TimeUnit.SECONDS);
            scheduled.get(10, TimeUnit.SECONDS);
        } finally {
            go.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
        assertCompletedOnce(previous, next);
    }

    @Test
    void invalidCodeAndWrongOwnerCannotReleasePreviousBooking() {
        LocalDateTime change = now.minusMinutes(1);
        Booking previous = inUse(addStudent(), seatId, change);
        Booking next = pending(seatId, change);

        rejected(next, userId, "0000", ResultCode.CHECK_IN_CODE_ERROR);
        rejected(next, previous.getUserId(), "1234", ResultCode.FORBIDDEN);
        assertPending(next);
        assertEquals("CHECKED_IN", bookingMapper.selectById(previous.getId()).getStatus());
        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void stateIsReadAgainAfterLocatingSeat() {
        Booking next = pending(seatId, now.plusMinutes(10));
        Long located = checkInMapper.selectSeatId(next.getId());
        bookingMapper.markCancelled(next.getId(), "测试取消");

        BusinessException error = assertThrows(BusinessException.class,
                () -> transaction.checkIn(next.getId(), located, userId, "1234"));

        assertEquals(ResultCode.BOOKING_STATUS_NOT_ALLOWED.getCode(), error.getCode());
        assertEquals("CANCELLED", bookingMapper.selectById(next.getId()).getStatus());
    }

    @Test
    void windowIncludesBothEndpointsAndExpiredScanIncludesExactEnd() {
        LocalDateTime noon = LocalDateTime.of(2026, 12, 25, 12, 0);
        Booking previous = inUse(addStudent(), seatId, noon);
        assertDoesNotThrow(() -> transaction.checkWindow(noon, noon.minusMinutes(15)));
        assertDoesNotThrow(() -> transaction.checkWindow(noon, noon.plusMinutes(15)));
        assertThrows(BusinessException.class, () -> transaction.checkWindow(noon, noon.minusMinutes(15).minusSeconds(1)));
        assertThrows(BusinessException.class, () -> transaction.checkWindow(noon, noon.plusMinutes(15).plusSeconds(1)));
        assertFalse(checkInMapper.selectFinishedIds(noon.minusSeconds(1)).contains(previous.getId()));
        assertTrue(checkInMapper.selectFinishedIds(noon).contains(previous.getId()));
    }

    private Booking inUse(Long student, Long seat, LocalDateTime end) {
        Booking booking = insertBooking(student, seat, end.minusHours(2), end, "PENDING_CHECKIN");
        assertEquals(1, checkInMapper.markCheckedIn(booking.getId(), booking.getStartTime()));
        return booking;
    }

    private Booking pending(Long seat, LocalDateTime from) {
        return insertBooking(userId, seat, from, from.plusHours(2), "PENDING_CHECKIN");
    }

    private BusinessException rejected(Booking next, Long student, String code, ResultCode expected) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> checkInService.checkIn(next.getId(), student, code));
        assertEquals(expected.getCode(), failure.getCode());
        return failure;
    }

    private void assertPending(Booking next) {
        Booking saved = bookingMapper.selectById(next.getId());
        assertEquals("PENDING_CHECKIN", saved.getStatus());
        assertEquals("1234", saved.getCheckInCode());
        assertNull(saved.getCheckInTime());
    }

    private void assertCompletedOnce(Booking previous, Booking next) {
        Booking finished = bookingMapper.selectById(previous.getId());
        Booking signed = bookingMapper.selectById(next.getId());
        assertEquals("COMPLETED", finished.getStatus());
        assertEquals(previous.getEndTime(), finished.getCheckOutTime());
        assertEquals("CHECKED_IN", signed.getStatus());
        assertFalse(signed.getCheckInTime().isBefore(finished.getCheckOutTime()));
        assertEquals(previous.getId(), singleMessage(NotifyEvent.BOOKING_COMPLETED).getBookingId());
    }
}
