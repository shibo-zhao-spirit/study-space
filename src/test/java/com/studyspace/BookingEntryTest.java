package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.common.ResultCode;
import com.studyspace.dto.CreateBookingRequest;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class BookingEntryTest extends BookingTestData {
    @Test
    void allEntriesRejectInvalidTime() {
        assertAllReject(start, start.plusMinutes(59), ResultCode.BOOKING_DURATION_TOO_SHORT);
        assertAllReject(start, start.plusMinutes(240).plusSeconds(1), ResultCode.BOOKING_DURATION_TOO_LONG);
        assertAllReject(start, start.plusMinutes(241), ResultCode.BOOKING_DURATION_TOO_LONG);
        assertAllReject(start.plusDays(7), start.plusDays(7).plusHours(1), ResultCode.BOOKING_DATE_OUT_OF_RANGE);
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM booking WHERE user_id = ?", Integer.class, userId));
    }

    @Test
    void dailyLimitCountsStartDateAndIgnoresCancellation() {
        for (int i = 0; i < 3; i++) {
            insertBooking(userId, seatId, start.plusHours(i), start.plusHours(i + 1), "PENDING_CHECKIN");
        }
        LocalDateTime from = start.plusHours(4);
        assertAllReject(from, from.plusHours(1), ResultCode.BOOKING_DAILY_LIMIT);
        jdbc.update("UPDATE booking SET status = 'CANCELLED' WHERE user_id = ? AND start_time = ?", userId, start);

        LocalDate date = from.toLocalDate();
        assertEquals(1, roomService.listFreeSeats(roomId, date, "13:00", "14:00", userId).size());
        assertEquals(1, roomService.recommendSeats(roomId, date, "13:00", "14:00", 5, userId).size());
        assertNotNull(bookingService.create(userId, request(seatId, from, from.plusHours(1))).getId());
        assertEquals(3, bookingMapper.countUserBookingsOnDay(userId, date.atStartOfDay(), date.plusDays(1).atStartOfDay()));
        assertEquals(1, roomService.listFreeSeats(roomId, date.plusDays(1), "13:00", "14:00", userId).size());
    }

    private void assertAllReject(LocalDateTime from, LocalDateTime to, ResultCode expected) {
        LocalDate date = from.toLocalDate();
        String begin = from.toLocalTime().toString();
        String end = to.toLocalTime().toString();
        CreateBookingRequest body = request(seatId, from, to);
        BusinessException free = assertThrows(BusinessException.class,
                () -> roomService.listFreeSeats(roomId, date, begin, end, userId));
        BusinessException recommended = assertThrows(BusinessException.class,
                () -> roomService.recommendSeats(roomId, date, begin, end, 5, userId));
        BusinessException created = assertThrows(BusinessException.class, () -> bookingService.create(userId, body));
        assertEquals(expected.getCode(), free.getCode());
        assertEquals(expected.getCode(), recommended.getCode());
        assertEquals(expected.getCode(), created.getCode());
    }
}
