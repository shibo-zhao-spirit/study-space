package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.dto.SeatBatchRequest;
import com.studyspace.entity.Room;
import com.studyspace.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalTime;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class AdminBookingRaceTest extends BookingTestData {
    @Autowired private UserService userService;

    @Test
    void disablingSeatCompetesWithBooking() throws Exception {
        race("seat", ResultCode.SEAT_DISABLED, ResultCode.SEAT_HAS_ACTIVE_BOOKING);
    }

    @Test
    void closingRoomCompetesWithBooking() throws Exception {
        race("CLOSED", ResultCode.ROOM_CLOSED, ResultCode.ROOM_HAS_ACTIVE_BOOKING);
    }

    @Test
    void maintenanceCompetesWithBooking() throws Exception {
        race("MAINTENANCE", ResultCode.ROOM_CLOSED, ResultCode.ROOM_HAS_ACTIVE_BOOKING);
    }

    @Test
    void laterOpeningCompetesWithBooking() throws Exception {
        race("openLater", ResultCode.OUT_OF_OPEN_TIME, ResultCode.ROOM_HOURS_CONFLICT);
    }

    @Test
    void earlierClosingCompetesWithBooking() throws Exception {
        race("closeEarlier", ResultCode.OUT_OF_OPEN_TIME, ResultCode.ROOM_HOURS_CONFLICT);
    }

    @Test
    void disablingStudentCompetesWithBooking() throws Exception {
        race("student", ResultCode.ACCOUNT_DISABLED, ResultCode.USER_HAS_ACTIVE_BOOKING);
    }

    @Test
    void deletingRoomCompetesWithBooking() throws Exception {
        race("delete", ResultCode.SEAT_NOT_FOUND, ResultCode.ROOM_HAS_ACTIVE_BOOKING);
    }

    @Test
    void replacingSeatsCompetesWithBooking() throws Exception {
        race("rebuild", ResultCode.SEAT_NOT_FOUND, ResultCode.ROOM_SEAT_LOCKED);
    }

    private void race(String action, ResultCode bookingDenied, ResultCode changeDenied) throws Exception {
        Long adminId = addAdmin();
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> booking = pool.submit(() -> tryBooking(ready, go));
            Future<Integer> change = pool.submit(() -> tryChange(action, adminId, ready, go));
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            int bookingCode = booking.get(20, TimeUnit.SECONDS);
            int changeCode = change.get(20, TimeUnit.SECONDS);

            if (bookingCode == 0) {
                assertEquals(changeDenied.getCode(), changeCode);
                assertEquals(1, bookingMapper.countActiveBySeat(seatId));
                assertEquals(1, bookingMapper.countActiveByUser(userId));
                assertUnchanged();
            } else {
                assertEquals(bookingDenied.getCode(), bookingCode);
                assertEquals(0, changeCode);
                assertEquals(0, bookingMapper.countActiveByUser(userId));
                assertChangeSaved(action);
            }
        } finally {
            go.countDown();
            pool.shutdownNow();
            pool.awaitTermination(10, TimeUnit.SECONDS);
        }
    }

    private int tryBooking(CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        ready.countDown();
        assertTrue(go.await(10, TimeUnit.SECONDS));
        try {
            bookingService.create(userId, request(seatId, start, start.plusHours(2)));
            return 0;
        } catch (BusinessException error) {
            return error.getCode();
        }
    }

    private int tryChange(String action, Long admin, CountDownLatch ready, CountDownLatch go) throws InterruptedException {
        ready.countDown();
        assertTrue(go.await(10, TimeUnit.SECONDS));
        try {
            switch (action) {
                case "seat" -> roomService.updateSeat(seatId, seatChange(null, "DISABLED"));
                case "student" -> userService.updateStatus(userId, admin, 0);
                case "CLOSED", "MAINTENANCE" -> roomService.updateRoom(roomId, roomChange(action, 7, 23));
                case "openLater" -> roomService.updateRoom(roomId, roomChange("OPEN", 10, 23));
                case "closeEarlier" -> roomService.updateRoom(roomId, roomChange("OPEN", 7, 10));
                case "delete" -> roomService.deleteRoom(roomId);
                case "rebuild" -> rebuildSeats();
                default -> fail("未知操作 " + action);
            }
            return 0;
        } catch (BusinessException error) {
            return error.getCode();
        }
    }

    private void rebuildSeats() {
        SeatBatchRequest batch = new SeatBatchRequest();
        batch.setRows(1);
        batch.setCols(2);
        roomService.generateSeats(roomId, batch);
    }

    private void assertUnchanged() {
        Room room = roomMapper.selectById(roomId);
        assertEquals("OPEN", room.getStatus());
        assertEquals(LocalTime.of(7, 0), room.getOpenTime());
        assertEquals(LocalTime.of(23, 0), room.getCloseTime());
        assertEquals("FREE", seatMapper.selectById(seatId).getStatus());
        assertEquals(1, userMapper.selectById(userId).getStatus());
    }

    private void assertChangeSaved(String action) {
        Room room = roomMapper.selectById(roomId);
        switch (action) {
            case "seat" -> assertEquals("DISABLED", seatMapper.selectById(seatId).getStatus());
            case "student" -> assertEquals(0, userMapper.selectById(userId).getStatus());
            case "CLOSED", "MAINTENANCE" -> assertEquals(action, room.getStatus());
            case "openLater" -> assertEquals(LocalTime.of(10, 0), room.getOpenTime());
            case "closeEarlier" -> assertEquals(LocalTime.of(10, 0), room.getCloseTime());
            case "delete" -> assertNull(room);
            case "rebuild" -> {
                assertNull(seatMapper.selectById(seatId));
                assertEquals(2, room.getSeatCount());
            }
            default -> fail("未知操作 " + action);
        }
    }
}
