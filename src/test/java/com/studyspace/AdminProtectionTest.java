package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.dto.SeatBatchRequest;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class AdminProtectionTest extends BookingTestData {
    @Autowired private UserService userService;

    @Test
    void earlyCheckInAppearsInLayoutAndRemainsVisibleAfterSeatEdit() {
        LocalDateTime upcoming = LocalDateTime.now().plusMinutes(10);
        insertBooking(userId, seatId, upcoming, upcoming.plusHours(1), "CHECKED_IN");

        assertEquals("IN_USE", roomService.getSeatLayout(roomId).getSeats().get(0).getStatus());
        assertEquals("IN_USE", roomService.updateSeat(seatId, seatChange("POWER", null)).getStatus());
    }

    @Test
    void disabledSeatDisappearsFromFreeAndRecommendedListsUntilReenabled() {
        roomService.updateSeat(seatId, seatChange("POWER", "DISABLED"));
        assertEquals(0, roomService.listFreeSeats(roomId, start.toLocalDate(), "09:00", "11:00", userId).size());
        assertTrue(roomService.recommendSeats(roomId, start.toLocalDate(), "09:00", "11:00", 5, userId).isEmpty());
        BusinessException rejected = assertThrows(BusinessException.class,
                () -> bookingService.create(userId, request(seatId, start, start.plusHours(2))));
        assertEquals(ResultCode.SEAT_DISABLED.getCode(), rejected.getCode());

        roomService.updateSeat(seatId, seatChange(null, "FREE"));
        assertEquals("POWER", roomService.listFreeSeats(roomId, start.toLocalDate(), "09:00", "11:00", userId).get(0).getSeatType());
        assertEquals(seatId, roomService.recommendSeats(roomId, start.toLocalDate(), "09:00", "11:00", 5, userId).get(0).getId());
        assertNotNull(bookingService.create(userId, request(seatId, start, start.plusHours(2))).getId());
    }

    @Test
    void pendingBookingProtectsRoomSeatAndStudent() {
        Booking booking = insertBooking(userId, seatId, start, start.plusHours(2), "PENDING_CHECKIN");
        assertProtected(booking);
        assertEquals("PENDING_CHECKIN", bookingMapper.selectById(booking.getId()).getStatus());
    }

    @Test
    void checkedInBookingProtectsRoomSeatAndStudent() {
        Booking booking = insertBooking(userId, seatId, start, start.plusHours(2), "CHECKED_IN");
        assertProtected(booking);
        assertEquals("CHECKED_IN", bookingMapper.selectById(booking.getId()).getStatus());
    }

    @Test
    void unchangedBookingFitsExactlyInsideShortenedHoursAndOtherSeatsCanClose() {
        insertBooking(userId, seatId, start, start.plusHours(2), "PENDING_CHECKIN");
        Long spare = addSeat();
        roomService.updateRoom(roomId, roomChange("OPEN", 9, 11));
        roomService.updateSeat(spare, seatChange(null, "DISABLED"));
        roomService.updateSeat(seatId, seatChange("WINDOW", null));

        Room saved = roomMapper.selectById(roomId);
        assertEquals(LocalTime.of(9, 0), saved.getOpenTime());
        assertEquals(LocalTime.of(11, 0), saved.getCloseTime());
        assertEquals("WINDOW", seatMapper.selectById(seatId).getSeatType());
        assertEquals("DISABLED", seatMapper.selectById(spare).getStatus());
        assertEquals(1, bookingMapper.countActiveByRoom(roomId));
    }

    @Test
    void historyOnlyAllowsClosureAndDeletionButPreventsRebuilding() {
        insertBooking(userId, seatId, start, start.plusHours(1), "CANCELLED");
        SeatBatchRequest batch = new SeatBatchRequest();
        batch.setRows(1);
        batch.setCols(2);
        BusinessException denied = assertThrows(BusinessException.class, () -> roomService.generateSeats(roomId, batch));
        assertEquals(ResultCode.ROOM_SEAT_LOCKED.getCode(), denied.getCode());

        roomService.updateRoom(roomId, roomChange("MAINTENANCE", 11, 20));
        assertEquals("MAINTENANCE", roomMapper.selectById(roomId).getStatus());
        roomService.deleteRoom(roomId);
        assertNull(roomMapper.selectById(roomId));
        assertNull(seatMapper.selectById(seatId));
        assertEquals(1, bookingMapper.countAllByRoom(roomId));
    }

    private void assertProtected(Booking booking) {
        Long admin = addAdmin();
        BusinessException seat = assertThrows(BusinessException.class,
                () -> roomService.updateSeat(seatId, seatChange("POWER", "DISABLED")));
        BusinessException student = assertThrows(BusinessException.class,
                () -> userService.updateStatus(userId, admin, 0));
        BusinessException delete = assertThrows(BusinessException.class, () -> roomService.deleteRoom(roomId));
        assertEquals(ResultCode.SEAT_HAS_ACTIVE_BOOKING.getCode(), seat.getCode());
        assertEquals(ResultCode.USER_HAS_ACTIVE_BOOKING.getCode(), student.getCode());
        assertEquals(ResultCode.ROOM_HAS_ACTIVE_BOOKING.getCode(), delete.getCode());
        assertRoomDenied("CLOSED", 7, 23, ResultCode.ROOM_HAS_ACTIVE_BOOKING);
        assertRoomDenied("MAINTENANCE", 7, 23, ResultCode.ROOM_HAS_ACTIVE_BOOKING);
        assertRoomDenied("OPEN", 10, 23, ResultCode.ROOM_HOURS_CONFLICT);
        assertRoomDenied("OPEN", 7, 10, ResultCode.ROOM_HOURS_CONFLICT);
        assertEquals("NORMAL", seatMapper.selectById(seatId).getSeatType());
        assertEquals("FREE", seatMapper.selectById(seatId).getStatus());
        assertEquals(1, userMapper.selectById(userId).getStatus());
        assertEquals(booking.getSeatId(), bookingMapper.selectById(booking.getId()).getSeatId());
    }

    private void assertRoomDenied(String status, int open, int close, ResultCode expected) {
        BusinessException failure = assertThrows(BusinessException.class,
                () -> roomService.updateRoom(roomId, roomChange(status, open, close)));
        assertEquals(expected.getCode(), failure.getCode());
        Room saved = roomMapper.selectById(roomId);
        assertEquals("OPEN", saved.getStatus());
        assertEquals(LocalTime.of(7, 0), saved.getOpenTime());
        assertEquals(LocalTime.of(23, 0), saved.getCloseTime());
    }
}
