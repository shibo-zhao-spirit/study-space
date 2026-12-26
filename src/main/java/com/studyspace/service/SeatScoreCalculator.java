package com.studyspace.service;

import java.time.Duration;
import java.time.LocalDateTime;

public class SeatScoreCalculator {
    public static final double DEFAULT_PREFERENCE_WEIGHT = 0.6;

    public static double calculatePreferenceScore(long typeCount, long totalCount) {
        // 三种类型各补一次，零历史时三者同分。
        return 100.0 * (typeCount + 1) / (totalCount + 3);
    }

    public static int calculateTimeScore(Duration left, Duration right, int minMinutes) {
        Duration minimum = Duration.ofMinutes(minMinutes);
        int fragments = 0;
        if (left.compareTo(Duration.ZERO) > 0 && left.compareTo(minimum) < 0) fragments++;
        if (right.compareTo(Duration.ZERO) > 0 && right.compareTo(minimum) < 0) fragments++;
        if (fragments == 2) return 20;
        if (fragments == 1) return 40;
        if (left.isZero() && right.isZero()) return 100;
        if (left.isZero() || right.isZero()) return 80;
        return 60;
    }

    public static double calculateTotalScore(double preferenceScore, int timeScore, double preferenceWeight) {
        return preferenceWeight * preferenceScore + (1 - preferenceWeight) * timeScore;
    }

    public static Duration leftGap(LocalDateTime open, LocalDateTime previousEnd,
                                   LocalDateTime start, LocalDateTime now) {
        LocalDateTime boundary = open;
        if (previousEnd != null && previousEnd.isAfter(open)) boundary = previousEnd;
        if (open.toLocalDate().equals(now.toLocalDate())) {
            // 与选座页一样，从开门起排半小时档，当前时刻所在档已不能再约。
            LocalDateTime slot = open;
            while (!slot.isAfter(now) || slot.isBefore(boundary)) {
                slot = slot.plusMinutes(30);
            }
            boundary = slot;
        }
        // 接口允许传入早于页面下一档的合法起点。
        if (start.isBefore(boundary)) return Duration.ZERO;
        return Duration.between(boundary, start);
    }
}
