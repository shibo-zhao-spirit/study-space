package com.studyspace.experiment;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OriginalScoreTest {
    static final Path BASELINE = Path.of("experiment/baseline");

    static double originalScore(int count, int total, double position) {
        double preference = total == 0 ? 30.0 : 60.0 * count / total;
        // 原版先四舍五入，再按总分排序。
        return Math.round((preference + position) * 10.0) / 10.0;
    }

    @Test
    void reproduceBothOriginalLists() throws Exception {
        List<String> layout = Files.readAllLines(BASELINE.resolve("positions.csv"));
        List<String> expected = Files.readAllLines(BASELINE.resolve("original.csv"));
        List<String> actual = new ArrayList<>();

        for (int history = 0; history <= 1; history++) {
            List<String> ranking = new ArrayList<>();
            for (String line : layout.subList(1, layout.size())) {
                String[] seat = line.split(",");
                int count = seat[3].equals("WINDOW") ? history : 0;
                double score = originalScore(count, history, Double.parseDouble(seat[4]));
                ranking.add(seat[0] + "," + score);
            }
            ranking.sort((a, b) -> Double.compare(Double.parseDouble(b.split(",")[1]), Double.parseDouble(a.split(",")[1])));
            for (int rank = 1; rank <= 5; rank++) {
                actual.add(history + "," + rank + "," + ranking.get(rank - 1));
            }
        }

        assertEquals(61, layout.size());
        assertEquals(expected.subList(1, expected.size()), actual);
    }
}
