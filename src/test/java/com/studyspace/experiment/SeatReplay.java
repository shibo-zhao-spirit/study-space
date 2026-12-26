package com.studyspace.experiment;

import com.studyspace.service.SeatScoreCalculator;
import com.studyspace.vo.RecommendedSeatVO;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.studyspace.experiment.ExperimentDataTest.*;

class SeatReplay {
    record Seat(String number, int type, double position) {}
    record Request(int day, int user, int start, int end) {}
    record Method(String group, double weight) {}
    record Result(int load, int seed, Method method, int requests, int candidates, int hits,
                  int fragments, int bookedMinutes, int capacityMinutes) {}

    private final List<Seat> seats = new ArrayList<>();
    private final int[][] history = new int[301][3];
    private final int[] labels = new int[301];
    private final List<Request> requests = new ArrayList<>();
    private final int seed;
    private final int load;

    SeatReplay(String stage, int seed, int load) throws IOException {
        this.seed = seed;
        this.load = load;
        Path folder = INPUT.resolve(stage);
        for (String line : dataRows(OriginalScoreTest.BASELINE.resolve("positions.csv"))) {
            String[] fields = line.split(",");
            seats.add(new Seat(fields[0], TYPES.indexOf(fields[3]), Double.parseDouble(fields[4])));
        }
        for (String line : dataRows(folder.resolve(seed + "-users.csv"))) {
            String[] fields = line.split(",");
            int user = Integer.parseInt(fields[0]);
            labels[user] = TYPES.indexOf(fields[1]);
            for (int type = 0; type < 3; type++) history[user][type] = Integer.parseInt(fields[type + 2]);
        }
        for (String line : dataRows(folder.resolve(seed + "-requests.csv"))) {
            String[] fields = line.split(",");
            if (Integer.parseInt(fields[0]) != load) continue;
            requests.add(new Request(Integer.parseInt(fields[1]), Integer.parseInt(fields[3]),
                    Integer.parseInt(fields[4]), Integer.parseInt(fields[5])));
        }
    }

    private List<String> dataRows(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path);
        return lines.subList(1, lines.size());
    }

    Result run(Method method) {
        int candidates = 0;
        int hits = 0;
        int bookedMinutes = 0;
        int fragments = 0;
        int index = 0;
        for (int day = 1; day <= DAYS; day++) {
            // 每组每天从空座开始，排程只在本次回放内有效。
            List<List<Request>> schedule = new ArrayList<>();
            for (Seat seat : seats) schedule.add(new ArrayList<>());
            while (index < requests.size() && requests.get(index).day() == day) {
                Request request = requests.get(index++);
                int best = chooseSeat(method, request, schedule);
                if (best < 0) continue;
                schedule.get(best).add(request);
                candidates++;
                bookedMinutes += request.end() - request.start();
                // 确定首位后才读取标签。即使无座也不会重抽请求。
                if (seats.get(best).type() == labels[request.user()]) hits++;
            }
            for (List<Request> bookings : schedule) fragments += countFragments(bookings);
        }
        return new Result(load, seed, method, index, candidates, hits, fragments, bookedMinutes,
                seats.size() * (CLOSE - OPEN) * DAYS);
    }

    private int chooseSeat(Method method, Request request, List<List<Request>> schedule) {
        int best = -1;
        RecommendedSeatVO first = null;
        int[] counts = history[request.user()];
        int total = counts[0] + counts[1] + counts[2];
        for (int i = 0; i < seats.size(); i++) {
            int timeScore = availableTimeScore(request, schedule.get(i));
            if (timeScore < 0) continue;
            Seat seat = seats.get(i);
            RecommendedSeatVO candidate = score(method, seat, counts[seat.type()], total, timeScore);
            // 只接受第一名，逐个比较即可，无需保存整份排名。
            if (first == null || better(method, candidate, first)) {
                best = i;
                first = candidate;
            }
        }
        return best;
    }

    private boolean better(Method method, RecommendedSeatVO candidate, RecommendedSeatVO first) {
        if (method.group().equals("A")) return RecommendedSeatVO.compareScores(candidate, first) < 0;
        if (candidate.getScore() != first.getScore()) return candidate.getScore() > first.getScore();
        // D 同分保留布局文件中的行列顺序，B 和 C 同分按座号升序。
        if (method.group().equals("D")) return false;
        return candidate.getSeatNo().compareTo(first.getSeatNo()) < 0;
    }

    private static double originalScore(int count, int total, double position) {
        double preference = total == 0 ? 30.0 : 60.0 * count / total;
        // D 组沿用原版，先四舍五入到一位小数再排序。
        return Math.round((preference + position) * 10.0) / 10.0;
    }

    static RecommendedSeatVO score(Method method, Seat seat, int count, int total, int timeScore) {
        RecommendedSeatVO result = new RecommendedSeatVO();
        result.setSeatNo(seat.number());
        double preferenceScore = SeatScoreCalculator.calculatePreferenceScore(count, total);
        result.setPreferenceScore(preferenceScore);
        result.setTimeScore(timeScore);
        if (method.group().equals("D")) {
            result.setScore(originalScore(count, total, seat.position()));
        } else if (method.group().equals("B")) {
            result.setScore(preferenceScore);
        } else if (method.group().equals("C")) {
            result.setScore(timeScore);
        } else {
            result.setScore(SeatScoreCalculator.calculateTotalScore(preferenceScore, timeScore, method.weight()));
        }
        return result;
    }

    // 所有请求均为次日预约，左边界从开门算。负值表示整段不可用。
    static int availableTimeScore(Request request, List<Request> bookings) {
        int left = OPEN;
        int right = CLOSE;
        for (Request old : bookings) {
            if (old.start() < request.end() && old.end() > request.start()) return -1;
            if (old.end() <= request.start()) left = Math.max(left, old.end());
            if (old.start() >= request.end()) right = Math.min(right, old.start());
        }
        return SeatScoreCalculator.calculateTimeScore(Duration.ofMinutes(request.start() - left),
                Duration.ofMinutes(right - request.end()), 60);
    }

    static int countFragments(List<Request> bookings) {
        // 日终再数。中途的空档可能被之后的请求填补。
        bookings.sort((a, b) -> Integer.compare(a.start(), b.start()));
        int boundary = OPEN;
        int count = 0;
        for (Request booking : bookings) {
            int gap = booking.start() - boundary;
            if (gap > 0 && gap < 60) count++;
            boundary = booking.end();
        }
        if (CLOSE - boundary > 0 && CLOSE - boundary < 60) count++;
        return count;
    }
}
