package com.studyspace.service.impl;

import com.studyspace.constants.RoomConstants;
import com.studyspace.entity.Booking;
import com.studyspace.entity.Room;
import com.studyspace.entity.Seat;
import com.studyspace.enums.BookingStatus;
import com.studyspace.vo.AdminStatisticsVO;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 每次查询单独计数，所有图表共用同一个起始日期和当前时刻。 */
class StatisticsReport {
    private final LocalDateTime from;
    private final LocalDateTime now;
    private final int[] dailyBookings;
    private final int[] dailyCheckIns;
    private final int[] hourlyBookings = new int[24];
    private final Map<Long, RoomTotals> rooms = new LinkedHashMap<>();
    private final Map<Long, RoomTotals> seatRooms = new HashMap<>();
    private final Map<Long, RoomTotals> availableSeats = new HashMap<>();
    private int totalBookings;
    private int cancelled;
    private int pastDeadline;
    private int checkedIn;

    private static class RoomTotals {
        final Room room;
        int bookings;
        int seats;
        double usedMinutes;
        double openMinutes;

        RoomTotals(Room room) {
            this.room = room;
        }
    }

    StatisticsReport(LocalDateTime from, LocalDateTime now, List<Room> roomList, List<Seat> seats) {
        this.from = from;
        this.now = now;
        int days = (int) ChronoUnit.DAYS.between(from.toLocalDate(), now.toLocalDate()) + 1;
        dailyBookings = new int[days];
        dailyCheckIns = new int[days];
        for (Room room : roomList) {
            rooms.put(room.getId(), new RoomTotals(room));
        }
        for (Seat seat : seats) {
            RoomTotals totals = rooms.get(seat.getRoomId());
            if (totals == null) continue;
            // 停用前的订单仍算预约量，当前不可用的座位不参与使用率的分子和分母。
            seatRooms.put(seat.getId(), totals);
            if (!RoomConstants.ROOM_STATUS_OPEN.equals(totals.room.getStatus())) continue;
            if (RoomConstants.SEAT_STATUS_DISABLED.equals(seat.getStatus())) continue;
            availableSeats.put(seat.getId(), totals);
            totals.seats++;
        }
    }

    void countBookings(List<Booking> bookings, int lateMinutes) {
        totalBookings = bookings.size();
        for (Booking booking : bookings) {
            LocalDateTime start = booking.getStartTime();
            int day = (int) ChronoUnit.DAYS.between(from.toLocalDate(), start.toLocalDate());
            dailyBookings[day]++;
            hourlyBookings[start.getHour()]++;
            RoomTotals totals = seatRooms.get(booking.getSeatId());
            if (totals != null) totals.bookings++;
            if (BookingStatus.CANCELLED.name().equals(booking.getStatus())) {
                cancelled++;
                continue;
            }
            boolean signed = BookingStatus.CHECKED_IN.name().equals(booking.getStatus())
                    || BookingStatus.COMPLETED.name().equals(booking.getStatus());
            if (signed) dailyCheckIns[day]++;
            // 截止那一刻仍可签到，只有严格超过才知道该单的签到结果。
            if (!now.isAfter(start.plusMinutes(lateMinutes))) continue;
            pastDeadline++;
            if (signed) checkedIn++;
        }
    }

    void calculateUsage(List<Booking> bookings) {
        calculateCapacity();
        Long previousSeat = null;
        LocalDateTime countedUntil = from;
        for (Booking booking : bookings) {
            RoomTotals totals = availableSeats.get(booking.getSeatId());
            if (totals == null || booking.getCheckInTime() == null) continue;
            if (BookingStatus.CANCELLED.name().equals(booking.getStatus())) continue;
            if (!booking.getSeatId().equals(previousSeat)) {
                previousSeat = booking.getSeatId();
                countedUntil = from;
            }
            // 同座已按签到时间排序，之前算过的部分不能再次累加。
            LocalDate date = booking.getStartTime().toLocalDate();
            LocalDateTime start = booking.getCheckInTime();
            LocalDateTime open = date.atTime(totals.room.getOpenTime());
            if (start.isBefore(open)) start = open;
            if (start.isBefore(countedUntil)) start = countedUntil;

            LocalDateTime end = booking.getCheckOutTime();
            if (end == null) end = booking.getEndTime();
            LocalDateTime close = date.atTime(totals.room.getCloseTime());
            if (end.isAfter(close)) end = close;
            // 统计结束是明天零点，当前时刻一定更早。
            if (end.isAfter(now)) end = now;
            if (!end.isAfter(start)) continue;
            totals.usedMinutes += minutes(start, end);
            countedUntil = end;
        }
    }

    private void calculateCapacity() {
        LocalDate today = now.toLocalDate();
        int fullDays = dailyBookings.length - 1;
        for (RoomTotals totals : rooms.values()) {
            if (totals.seats == 0) continue;
            LocalDateTime open = today.atTime(totals.room.getOpenTime());
            LocalDateTime close = today.atTime(totals.room.getCloseTime());
            // 没有历史布局，以当前开放时间估算往日容量。今天只累加已经开放的部分。
            double previousMinutes = fullDays * minutes(open, close);
            double todayMinutes = minutes(open, now.isBefore(close) ? now : close);
            totals.openMinutes = totals.seats * (previousMinutes + todayMinutes);
        }
    }

    private double minutes(LocalDateTime start, LocalDateTime end) {
        if (!end.isAfter(start)) return 0;
        // 签到记录精确到秒，逐单舍去不足一分钟的部分会低估总用时。
        return Duration.between(start, end).toSeconds() / 60.0;
    }

    AdminStatisticsVO buildCharts(long violations) {
        Map<String, Object> overview = new LinkedHashMap<>();
        overview.put("totalBookings", totalBookings);
        overview.put("checkInRate", rate(checkedIn, pastDeadline));
        overview.put("cancelRate", rate(cancelled, totalBookings));
        overview.put("violationCount", violations);
        overview.put("avgDailyBookings", round((double) totalBookings / dailyBookings.length));

        List<Map<String, Object>> utilization = new ArrayList<>();
        double usedMinutes = 0;
        double openMinutes = 0;
        for (RoomTotals totals : rooms.values()) {
            utilization.add(roomRow(totals));
            usedMinutes += totals.usedMinutes;
            openMinutes += totals.openMinutes;
        }
        // 各室容量不同，先加总座位分钟，再相除。
        addUsage(overview, usedMinutes, openMinutes);
        List<Map<String, Object>> trend = new ArrayList<>();
        for (int day = 0; day < dailyBookings.length; day++) {
            String date = from.toLocalDate().plusDays(day).toString();
            trend.add(Map.of("date", date, "bookings", dailyBookings[day], "checkIns", dailyCheckIns[day]));
        }
        List<Map<String, Object>> peak = new ArrayList<>();
        for (int hour = 0; hour < hourlyBookings.length; hour++) {
            peak.add(Map.of("hour", hour, "count", hourlyBookings[hour]));
        }
        AdminStatisticsVO result = new AdminStatisticsVO();
        result.setOverview(overview);
        result.setRoomUtilization(utilization);
        result.setDailyTrend(trend);
        result.setPeakHours(peak);
        return result;
    }

    private Map<String, Object> roomRow(RoomTotals totals) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("roomId", totals.room.getId());
        row.put("roomName", totals.room.getName());
        row.put("bookingCount", totals.bookings);
        row.put("seatCount", totals.seats);
        addUsage(row, totals.usedMinutes, totals.openMinutes);
        return row;
    }

    private void addUsage(Map<String, Object> row, double usedMinutes, double openMinutes) {
        row.put("usedMinutes", round(usedMinutes));
        row.put("openMinutes", round(openMinutes));
        row.put("utilizationRate", rate(usedMinutes, openMinutes));
    }

    private Double rate(double part, double total) {
        if (total == 0) return null;
        return round(part * 100 / total);
    }

    private double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
