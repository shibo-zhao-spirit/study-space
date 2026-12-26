package com.studyspace;

import com.studyspace.vo.RecommendedSeatVO;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RecommendationDatabaseTest extends BookingTestData {
    private List<RecommendedSeatVO> recommend() {
        return roomService.recommendSeats(roomId, start.toLocalDate(), "14:00", "16:00", 5, userId);
    }

    @Test
    void excludesDisabledAndBusyThenReturnsEmpty() {
        Long disabled = addSeat();
        Long busy = addSeat();
        Long student = addStudent();
        jdbc.update("UPDATE seat SET status='DISABLED' WHERE id=?", disabled);
        insertBooking(student, busy, start.plusHours(4), start.plusHours(6), "CHECKED_IN");
        insertBooking(student, seatId, start.plusHours(5), start.plusHours(7), "CANCELLED");

        List<RecommendedSeatVO> available = recommend();
        insertBooking(addStudent(), seatId, start.plusHours(5), start.plusHours(7), "PENDING_CHECKIN");
        List<RecommendedSeatVO> full = recommend();

        assertEquals(List.of(seatId), available.stream().map(RecommendedSeatVO::getId).toList());
        assertTrue(full.isEmpty());
    }

    @Test
    void returnsFiveAndDoesNotInventHistoryOrAdjacentBookingsAtOpening() {
        for (int i = 0; i < 6; i++) addSeat();

        List<RecommendedSeatVO> result = roomService.recommendSeats(roomId, start.toLocalDate(), "07:00", "09:00", 5, userId);

        assertEquals(5, result.size());
        assertEquals("A05", result.get(4).getSeatNo());
        assertEquals(List.of("一侧空档可再预约"), result.get(0).getReasons());
    }

    @Test
    void findsNearestNeighboursAndUsesCurrentSeatType() {
        Long student = addStudent();
        insertBooking(userId, seatId, start.minusDays(3), start.minusDays(3).plusHours(2), "COMPLETED");
        jdbc.update("UPDATE seat SET seat_type='WINDOW' WHERE id=?", seatId);
        insertBooking(student, seatId, start.plusHours(4), start.plusHours(5), "PENDING_CHECKIN");
        insertBooking(student, seatId, start.plusHours(7), start.plusHours(8), "PENDING_CHECKIN");
        insertBooking(student, seatId, start, start.plusHours(1), "PENDING_CHECKIN");

        RecommendedSeatVO best = recommend().get(0);

        assertEquals(50, best.getPreferenceScore());
        assertEquals(100, best.getTimeScore());
        assertTrue(best.getReasons().contains("与前一段预约连续"));
        assertTrue(best.getReasons().contains("与后一段预约连续"));
    }

    @Test
    void compareSqlForOneAndHundredBookings() {
        insertBooking(userId, seatId, start.minusDays(2), start.minusDays(2).plusHours(1), "COMPLETED");
        System.out.println("BEGIN_HISTORY_1");
        RecommendedSeatVO one = recommend().get(0);
        System.out.println("END_HISTORY_1");
        for (int i = 3; i <= 101; i++) {
            LocalDateTime from = start.minusDays(i);
            insertBooking(userId, seatId, from, from.plusHours(1), "COMPLETED");
        }
        System.out.println("BEGIN_HISTORY_100");
        RecommendedSeatVO hundred = recommend().get(0);
        System.out.println("END_HISTORY_100");

        assertEquals(50, one.getPreferenceScore());
        assertEquals(10100.0 / 103, hundred.getPreferenceScore());
    }
}
