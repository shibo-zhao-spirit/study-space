package com.studyspace;

import com.studyspace.common.BusinessException;
import com.studyspace.entity.Booking;
import com.studyspace.service.StatisticsService;
import com.studyspace.vo.AdminStatisticsVO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StatisticsDatabaseTest extends BookingTestData {
    @Autowired private StatisticsService statistics;

    @Test
    void allChartsUseTheSameCalendarDays() {
        LocalDate today = LocalDate.now();
        LocalDateTime first = today.minusDays(6).atStartOfDay();
        addBooking(first.minusSeconds(1), "NO_SHOW");
        addBooking(first, "CANCELLED");
        addBooking(today.atTime(21, 0), "PENDING_CHECKIN");
        addBooking(today.plusDays(1).atStartOfDay(), "PENDING_CHECKIN");
        addViolation(first.minusSeconds(1), 0);
        addViolation(first, 0);
        addViolation(first.plusHours(3), 1);
        addViolation(today.plusDays(1).atStartOfDay(), 0);

        AdminStatisticsVO week = statistics.get(7);
        AdminStatisticsVO month = statistics.get(30);
        AdminStatisticsVO quarter = statistics.get(90);

        assertEquals(7, week.getDailyTrend().size());
        assertEquals(first.toLocalDate().toString(), week.getDailyTrend().get(0).get("date"));
        assertEquals(today.toString(), week.getDailyTrend().get(6).get("date"));
        assertEquals(1, week.getDailyTrend().get(0).get("bookings"));
        assertEquals(1, week.getDailyTrend().get(6).get("bookings"));
        assertEquals(2, week.getOverview().get("totalBookings"));
        assertEquals(50.0, week.getOverview().get("cancelRate"));
        assertEquals(1L, week.getOverview().get("violationCount"));
        assertEquals(0.3, week.getOverview().get("avgDailyBookings"));
        assertEquals(2, roomRow(week).get("bookingCount"));
        assertEquals(1, week.getPeakHours().get(21).get("count"));
        assertEquals(30, month.getDailyTrend().size());
        assertEquals(90, quarter.getDailyTrend().size());
        assertEquals(2L, month.getOverview().get("violationCount"));
        assertEquals(3, roomRow(month).get("bookingCount"));
        assertEquals(3, quarter.getOverview().get("totalBookings"));
    }

    private void addBooking(LocalDateTime time, String status) {
        insertBooking(userId, seatId, time, time.plusHours(1), status);
    }

    private void addViolation(LocalDateTime time, int revoked) {
        jdbc.update("INSERT INTO violation (user_id, type, happen_time, revoked) VALUES (?, 'MANUAL', ?, ?)",
                userId, time, revoked);
    }

    private Map<String, Object> roomRow(AdminStatisticsVO result) {
        for (Map<String, Object> row : result.getRoomUtilization()) {
            if (roomId.equals(row.get("roomId"))) return row;
        }
        throw new AssertionError("找不到测试自习室");
    }

    @Test
    void rejectUnsupportedPeriod() {
        int days = 8;

        BusinessException error = assertThrows(BusinessException.class, () -> statistics.get(days));

        assertTrue(error.getMessage().contains("7、30 或 90"));
    }

    @Test
    void databaseSortsOccupancyBySeatAndCheckInTimeBeforeMerging() {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        Long other = addSeat();
        // 故意先插入较晚签到的单，再插入另一座，验证数据库返回顺序。
        insertCompleted(seatId, yesterday.atTime(9, 45), 45);
        insertCompleted(other, yesterday.atTime(9, 0), 60);
        insertCompleted(seatId, yesterday.atTime(9, 0), 60);
        insertCompleted(seatId, yesterday.minusDays(7).atTime(12, 0), 120);

        Map<String, Object> row = roomRow(statistics.get(7));

        assertEquals(3, row.get("bookingCount"));
        assertEquals(150.0, row.get("usedMinutes"));
        assertEquals(2, row.get("seatCount"));
    }

    private void insertCompleted(Long seat, LocalDateTime checkIn, int duration) {
        Booking booking = insertBooking(userId, seat, checkIn, checkIn.plusHours(2), "COMPLETED");
        jdbc.update("UPDATE booking SET check_in_time = ?, check_out_time = ? WHERE id = ?",
                checkIn, checkIn.plusMinutes(duration), booking.getId());
    }
}
