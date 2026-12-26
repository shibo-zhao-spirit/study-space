package com.studyspace.service.impl;

import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.vo.AdminStatisticsVO;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsReportTest {
    private final LocalDate date = LocalDate.of(2026, 3, 1);
    private final Room room = room(1L);
    private final Seat first = seat(1L, room);
    private final Seat second = seat(2L, room);

    private Room room(long id) {
        Room value = new Room();
        value.setId(id);
        value.setName("自习室" + id);
        value.setStatus("OPEN");
        value.setOpenTime(LocalTime.of(8, 0));
        value.setCloseTime(LocalTime.of(18, 0));
        return value;
    }

    private Seat seat(long id, Room room) {
        Seat seat = new Seat();
        seat.setId(id);
        seat.setRoomId(room.getId());
        seat.setStatus("FREE");
        return seat;
    }

    private Booking booking(Seat seat, LocalDateTime start, String status) {
        Booking booking = new Booking();
        booking.setSeatId(seat.getId());
        booking.setStartTime(start);
        booking.setEndTime(start.plusHours(3));
        booking.setStatus(status);
        return booking;
    }

    private Booking completed(Seat seat, int hour, int minute, int duration) {
        Booking booking = booking(seat, date.atTime(hour, minute), "COMPLETED");
        booking.setCheckInTime(booking.getStartTime());
        booking.setCheckOutTime(booking.getStartTime().plusMinutes(duration));
        return booking;
    }

    private AdminStatisticsVO calculate(LocalDateTime now, List<Booking> bookings) {
        StatisticsReport report = new StatisticsReport(date.atStartOfDay(), now, List.of(room), List.of(first, second));
        report.countBookings(bookings, 15);
        report.calculateUsage(bookings);
        return report.buildCharts(0);
    }

    @Test
    void fullDayAndFutureBookingMatchHandCalculation() {
        // 次日开门前，只有首日贡献 2 × 600 座位分钟，今天的未来单仍在日期范围内。
        LocalDateTime now = date.plusDays(1).atTime(7, 0);
        Booking morning = completed(first, 9, 0, 90);
        Booking afternoon = completed(second, 13, 0, 150);
        Booking missed = booking(first, date.atTime(13, 0), "NO_SHOW");
        Booking cancelled = booking(second, date.atTime(8, 0), "CANCELLED");
        Booking future = booking(first, now.plusHours(2), "PENDING_CHECKIN");

        AdminStatisticsVO before = calculate(now, List.of(morning, afternoon, missed, cancelled));
        AdminStatisticsVO after = calculate(now, List.of(morning, afternoon, missed, cancelled, future));

        assertEquals(4, before.getOverview().get("totalBookings"));
        assertEquals(25.0, before.getOverview().get("cancelRate"));
        assertEquals(5, after.getOverview().get("totalBookings"));
        assertEquals(20.0, after.getOverview().get("cancelRate"));
        for (AdminStatisticsVO result : List.of(before, after)) {
            assertEquals(20.0, result.getOverview().get("utilizationRate"));
            assertEquals(20.0, result.getRoomUtilization().get(0).get("utilizationRate"));
            assertEquals(66.7, result.getOverview().get("checkInRate"));
        }
    }

    @Test
    void deadlineItselfIsStillInsideCheckInWindow() {
        LocalDateTime deadline = date.atTime(9, 15);
        Booking pending = booking(first, date.atTime(9, 0), "PENDING_CHECKIN");

        Map<String, Object> at = calculate(deadline, List.of(pending)).getOverview();
        Map<String, Object> after = calculate(deadline.plusSeconds(1), List.of(pending)).getOverview();

        assertNull(at.get("checkInRate"));
        assertEquals(0.0, after.get("checkInRate"));
        assertEquals(0.0, at.get("utilizationRate"));
        assertEquals(0.0, at.get("cancelRate"));
    }

    @Test
    void noOrdersBeforeOpeningHaveNoRates() {
        LocalDateTime now = date.atTime(7, 59);

        AdminStatisticsVO result = calculate(now, List.of());

        assertNull(result.getOverview().get("checkInRate"));
        assertNull(result.getOverview().get("cancelRate"));
        assertNull(result.getOverview().get("utilizationRate"));
        assertNull(result.getRoomUtilization().get(0).get("utilizationRate"));
    }
}
