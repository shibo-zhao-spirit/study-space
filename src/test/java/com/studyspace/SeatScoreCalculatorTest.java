package com.studyspace;

import com.studyspace.vo.RecommendedSeatVO;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static com.studyspace.service.SeatScoreCalculator.*;
import static org.junit.jupiter.api.Assertions.*;

class SeatScoreCalculatorTest {
    private RecommendedSeatVO score(String seatNo, int count, int total, int right) {
        RecommendedSeatVO seat = new RecommendedSeatVO();
        seat.setSeatNo(seatNo);
        seat.setPreferenceScore(calculatePreferenceScore(count, total));
        seat.setTimeScore(calculateTimeScore(Duration.ZERO, Duration.ofMinutes(right), 60));
        seat.setScore(calculateTotalScore(seat.getPreferenceScore(), seat.getTimeScore(), 0.6));
        return seat;
    }

    private void check(RecommendedSeatVO seat, String number, double preference, int time, double total) {
        assertEquals(number, seat.getSeatNo());
        assertEquals(preference, seat.getPreferenceScore(), 1e-9);
        assertEquals(time, seat.getTimeScore());
        assertEquals(total, seat.getScore(), 1e-9);
    }

    @Test
    void oneWindowVisit() {
        List<RecommendedSeatVO> seats = new ArrayList<>(List.of(
                score("A01", 1, 1, 30), score("B03", 0, 1, 0), score("B01", 1, 1, 120)));

        seats.sort(RecommendedSeatVO::compareScores);

        check(seats.get(0), "B01", 50, 80, 62);
        check(seats.get(1), "B03", 25, 100, 55);
        check(seats.get(2), "A01", 50, 40, 46);
    }

    @Test
    void noHistory() {
        List<RecommendedSeatVO> seats = new ArrayList<>(List.of(
                score("A01", 0, 0, 30), score("B01", 0, 0, 120), score("B03", 0, 0, 0)));

        seats.sort(RecommendedSeatVO::compareScores);

        check(seats.get(0), "B03", 100.0 / 3, 100, 60);
        check(seats.get(1), "B01", 100.0 / 3, 80, 52);
        check(seats.get(2), "A01", 100.0 / 3, 40, 36);
    }

    @Test
    void fiveLevelsAndExactBoundaries() {
        Duration zero = Duration.ZERO;
        Duration hour = Duration.ofHours(1);
        Duration half = Duration.ofMinutes(30);

        assertEquals(100, calculateTimeScore(zero, zero, 60));
        assertEquals(80, calculateTimeScore(zero, hour, 60));
        assertEquals(80, calculateTimeScore(hour, zero, 60));
        assertEquals(60, calculateTimeScore(hour, hour, 60));
        assertEquals(40, calculateTimeScore(zero, half, 60));
        assertEquals(40, calculateTimeScore(half, hour, 60));
        assertEquals(20, calculateTimeScore(half, half, 60));
        assertEquals(20, calculateTimeScore(Duration.ofSeconds(1), hour.minusSeconds(1), 60));
    }

    @Test
    void todayAndTomorrow() {
        LocalDateTime open = LocalDateTime.of(2026, 12, 25, 8, 0);
        LocalDateTime now = open.withHour(13).withMinute(56);
        LocalDateTime start = open.withHour(14).withMinute(30);
        Duration right = Duration.ofHours(6);

        Duration today = leftGap(open, null, start, now);
        Duration tomorrow = leftGap(open.plusDays(1), null, start.plusDays(1), now);

        assertEquals(Duration.ofMinutes(30), today);
        assertEquals(Duration.ofMinutes(390), tomorrow);
        assertEquals(40, calculateTimeScore(today, right, 60));
        assertEquals(60, calculateTimeScore(tomorrow, right, 60));
        assertEquals(Duration.ZERO, leftGap(open, null, start, start.minusMinutes(30)));
        assertEquals(Duration.ZERO, leftGap(open, null, start.minusMinutes(31), now));
        assertEquals(Duration.ZERO, leftGap(open, start.minusMinutes(20), start, now));
        assertEquals(Duration.ofMinutes(30), leftGap(open, open.plusHours(2), start, now));
    }

    @Test
    void fullPrecisionThenTimePreferenceAndSeatNumber() {
        RecommendedSeatVO first = score("Z01", 0, 1, 0);
        RecommendedSeatVO byTime = score("D01", 1, 1, 0);
        RecommendedSeatVO byPreference = score("C01", 1, 1, 120);
        RecommendedSeatVO a = score("A01", 0, 1, 120);
        RecommendedSeatVO b = score("B01", 0, 1, 120);
        first.setScore(47.001);
        byTime.setScore(47);
        byPreference.setScore(47);
        List<RecommendedSeatVO> seats = new ArrayList<>(List.of(b, a, byPreference, byTime, first));

        seats.sort(RecommendedSeatVO::compareScores);

        assertEquals(List.of(first, byTime, byPreference, a, b), seats);
    }
}
