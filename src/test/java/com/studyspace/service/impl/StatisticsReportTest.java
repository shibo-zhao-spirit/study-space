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
            assertEquals(240.0, result.getOverview().get("usedMinutes"));
            assertEquals(1200.0, result.getOverview().get("openMinutes"));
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

    @Test
    void overlapAddsOnlyTheNewPartAndContainedIntervalsDoNotMoveTheEndBack() {
        Booking early = completed(first, 9, 0, 60);
        Booking contained = completed(first, 9, 10, 10);
        Booking late = completed(first, 9, 45, 45);

        AdminStatisticsVO pair = calculate(date.atTime(19, 0), List.of(early, late));
        AdminStatisticsVO nested = calculate(date.atTime(19, 0), List.of(early, contained, late));

        assertEquals(90.0, pair.getOverview().get("usedMinutes"));
        assertEquals(90.0, nested.getOverview().get("usedMinutes"));
        assertEquals(7.5, pair.getRoomUtilization().get(0).get("utilizationRate"));
    }

    @Test
    void disabledSeatContributesNeitherUsageNorCapacity() {
        second.setStatus("DISABLED");
        Booking active = completed(first, 9, 0, 60);
        Booking disabled = completed(second, 11, 0, 150);

        AdminStatisticsVO result = calculate(date.atTime(18, 0), List.of(active, disabled));

        Map<String, Object> row = result.getRoomUtilization().get(0);
        assertEquals(2, row.get("bookingCount"));
        assertEquals(1, row.get("seatCount"));
        assertEquals(60.0, row.get("usedMinutes"));
        assertEquals(600.0, row.get("openMinutes"));
        assertEquals(10.0, result.getOverview().get("utilizationRate"));
    }

    @Test
    void clipToOpeningHoursAndIgnoreNonPositiveIntervals() {
        Booking beforeOpen = completed(first, 7, 30, 60);
        Booking invalid = completed(first, 12, 0, -10);
        Booking afterClose = completed(second, 17, 0, 120);
        Booking atClose = completed(second, 18, 0, 20);

        AdminStatisticsVO result = calculate(date.atTime(21, 0), List.of(beforeOpen, invalid, afterClose, atClose));

        assertEquals(90.0, result.getOverview().get("usedMinutes"));
        assertEquals(1200.0, result.getOverview().get("openMinutes"));
    }

    @Test
    void withoutCheckOutStopAtBookingEndOrNowAndRestartForAnotherSeat() {
        Booking expired = booking(first, date.atTime(8, 0), "CHECKED_IN");
        expired.setCheckInTime(date.atTime(8, 15));
        Booking ongoing = booking(second, date.atTime(10, 0), "CHECKED_IN");
        ongoing.setCheckInTime(date.atTime(9, 50));

        AdminStatisticsVO result = calculate(date.atTime(12, 0), List.of(expired, ongoing));

        // 第一座 08:15–11:00，第二座 09:50–12:00，两个座位可以同时使用。
        assertEquals(295.0, result.getOverview().get("usedMinutes"));
        assertEquals(480.0, result.getOverview().get("openMinutes"));
        assertEquals(100.0, result.getOverview().get("checkInRate"));
    }

    @Test
    void combineMinutesAcrossRoomsAndExcludeClosedRoom() {
        Room small = room(2L);
        small.setOpenTime(LocalTime.of(13, 0));
        Room closed = room(3L);
        closed.setStatus("CLOSED");
        Seat third = seat(3L, small);
        Seat fourth = seat(4L, closed);
        StatisticsReport report = new StatisticsReport(date.atStartOfDay(), date.atTime(20, 0),
                List.of(room, small, closed), List.of(first, second, third, fourth));
        List<Booking> bookings = List.of(completed(third, 13, 0, 150), completed(fourth, 8, 0, 60));

        report.countBookings(bookings, 15);
        report.calculateUsage(bookings);
        AdminStatisticsVO result = report.buildCharts(0);

        assertEquals(0.0, result.getRoomUtilization().get(0).get("utilizationRate"));
        assertEquals(50.0, result.getRoomUtilization().get(1).get("utilizationRate"));
        assertNull(result.getRoomUtilization().get(2).get("utilizationRate"));
        assertEquals(1500.0, result.getOverview().get("openMinutes"));
        assertEquals(10.0, result.getOverview().get("utilizationRate"));
    }
}
