package com.studyspace.experiment;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ExperimentDataTest {
    static final Path INPUT = Path.of("experiment/input");
    static final int[] TUNING = {11, 23, 37, 53, 71};
    static final int[] EVALUATION = {101, 113, 127, 139, 151};
    static final int[] LOADS = {100, 200, 300};
    static final List<String> TYPES = List.of("NORMAL", "WINDOW", "POWER");
    static final int OPEN = 480;
    static final int CLOSE = 1320;
    static final int DAYS = 7;

    @Test
    void generateSeparateSamples() throws IOException {
        Set<Integer> seeds = new HashSet<>();
        for (int seed : TUNING) assertTrue(seeds.add(seed));
        for (int seed : EVALUATION) assertTrue(seeds.add(seed));

        writeSamples("tuning", TUNING);
        writeSamples("evaluation", EVALUATION);

        assertEquals(10, seeds.size());
    }

    private void writeSamples(String stage, int[] seeds) throws IOException {
        Path folder = Files.createDirectories(INPUT.resolve(stage));
        for (int seed : seeds) {
            Random random = new Random(seed);
            String users = generateUsers(random);
            String requests = generateRequests(random);
            Random replay = new Random(seed);
            assertEquals(users, generateUsers(replay));
            assertEquals(requests, generateRequests(replay));
            checkUsers(users);
            checkRequests(requests);
            Files.writeString(folder.resolve(seed + "-users.csv"), users);
            Files.writeString(folder.resolve(seed + "-requests.csv"), requests);
        }
    }

    private String generateUsers(Random random) {
        StringBuilder csv = new StringBuilder("user,label,NORMAL,WINDOW,POWER\n");
        for (int user = 1; user <= 300; user++) {
            int preferred = (user - 1) / 100;
            // 每类前 20 人无历史。标签只决定生成概率，后续评分只能读次数。
            int total = (user - 1) % 100 < 20 ? 0 : 5 + random.nextInt(16);
            int[] counts = new int[3];
            for (int visit = 0; visit < total; visit++) {
                int draw = random.nextInt(100) + 1;
                int type = preferred;
                if (draw > 85) type = (preferred + 2) % 3;
                else if (draw > 70) type = (preferred + 1) % 3;
                counts[type]++;
            }
            csv.append(user).append(',').append(TYPES.get(preferred));
            for (int count : counts) csv.append(',').append(count);
            csv.append('\n');
        }
        return csv.toString();
    }

    private String generateRequests(Random random) {
        StringBuilder csv = new StringBuilder("load,day,sequence,user,startMinute,endMinute\n");
        for (int load : LOADS) {
            for (int day = 1; day <= DAYS; day++) {
                generateDay(random, csv, load, day);
            }
        }
        return csv.toString();
    }

    private void generateDay(Random random, StringBuilder csv, int load, int day) {
        int[] dailyCount = new int[301];
        boolean[][] busy = new boolean[301][(CLOSE - OPEN) / 30];
        int[] eligible = new int[300];
        for (int sequence = 1; sequence <= load; sequence++) {
            int duration = 60 + 30 * random.nextInt(7);
            // 加一包含刚好在 22:00 结束的最后一个起点。
            int start = OPEN + 30 * random.nextInt((CLOSE - OPEN - duration) / 30 + 1);
            int end = start + duration;
            int count = 0;
            for (int user = 1; user <= 300; user++) {
                if (dailyCount[user] >= 3 || overlaps(busy[user], start, end)) continue;
                eligible[count++] = user;
            }
            int selected = eligible[random.nextInt(count)];
            dailyCount[selected]++;
            for (int minute = start; minute < end; minute += 30) {
                busy[selected][(minute - OPEN) / 30] = true;
            }
            csv.append(load).append(',').append(day).append(',').append(sequence).append(',')
                    .append(selected).append(',').append(start).append(',').append(end).append('\n');
        }
    }

    private boolean overlaps(boolean[] busy, int start, int end) {
        for (int minute = start; minute < end; minute += 30) {
            if (busy[(minute - OPEN) / 30]) return true;
        }
        return false;
    }

    private void checkUsers(String csv) {
        String[] rows = csv.split("\n");
        assertEquals(301, rows.length);
        int[] users = new int[3];
        int[] cold = new int[3];
        for (int i = 1; i < rows.length; i++) {
            String[] fields = rows[i].split(",");
            assertEquals(i, Integer.parseInt(fields[0]));
            int label = TYPES.indexOf(fields[1]);
            users[label]++;
            int total = Integer.parseInt(fields[2]) + Integer.parseInt(fields[3]) + Integer.parseInt(fields[4]);
            if (total == 0) cold[label]++;
            else assertTrue(total >= 5 && total <= 20);
        }
        assertArrayEquals(new int[]{100, 100, 100}, users);
        assertArrayEquals(new int[]{20, 20, 20}, cold);
    }

    private void checkRequests(String csv) {
        String[] rows = csv.split("\n");
        int index = 1;
        for (int load : LOADS) {
            for (int day = 1; day <= DAYS; day++) {
                List<List<int[]>> schedules = new ArrayList<>();
                for (int user = 0; user <= 300; user++) schedules.add(new ArrayList<>());
                for (int seq = 1; seq <= load; seq++) {
                    checkRequest(rows[index++], load, day, seq, schedules);
                }
            }
        }
        assertEquals(index, rows.length);
    }

    private void checkRequest(String row, int load, int day, int seq, List<List<int[]>> schedules) {
        String[] fields = row.split(",");
        assertEquals(load, Integer.parseInt(fields[0]));
        assertEquals(day, Integer.parseInt(fields[1]));
        assertEquals(seq, Integer.parseInt(fields[2]));
        int user = Integer.parseInt(fields[3]);
        int start = Integer.parseInt(fields[4]);
        int end = Integer.parseInt(fields[5]);
        assertTrue(user >= 1 && user <= 300);
        assertTrue(start >= OPEN && end <= CLOSE && start % 30 == 0 && end % 30 == 0);
        assertTrue(end - start >= 60 && end - start <= 240);
        List<int[]> previous = schedules.get(user);
        assertTrue(previous.size() < 3);
        for (int[] interval : previous) assertTrue(end <= interval[0] || start >= interval[1]);
        previous.add(new int[]{start, end});
    }

    @Test
    void checkSharedLayout() throws IOException {
        List<String> layout = Files.readAllLines(OriginalScoreTest.BASELINE.resolve("positions.csv"));
        int[] counts = new int[3];

        for (int index = 0; index < 60; index++) {
            String[] fields = layout.get(index + 1).split(",");
            int col = index % 10 + 1;
            assertEquals(index / 10 + 1, Integer.parseInt(fields[1]));
            assertEquals(col, Integer.parseInt(fields[2]));
            assertEquals(col <= 2 ? "WINDOW" : col >= 9 ? "POWER" : "NORMAL", fields[3]);
            counts[TYPES.indexOf(fields[3])]++;
        }

        assertEquals(61, layout.size());
        assertArrayEquals(new int[]{36, 12, 12}, counts);
    }
}
