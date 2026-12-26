package com.studyspace.experiment;

import org.junit.jupiter.api.Test;
import com.studyspace.vo.RecommendedSeatVO;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OriginalScoreTest {
    static final Path BASELINE = Path.of("experiment/baseline");

    private List<RecommendedSeatVO> rank(List<String> layout, int history) {
        List<RecommendedSeatVO> results = new ArrayList<>();
        SeatReplay.Method original = new SeatReplay.Method("D", -1);
        for (String line : layout.subList(1, layout.size())) {
            String[] fields = line.split(",");
            int type = ExperimentDataTest.TYPES.indexOf(fields[3]);
            SeatReplay.Seat seat = new SeatReplay.Seat(fields[0], type, Double.parseDouble(fields[4]));
            int count = fields[3].equals("WINDOW") ? history : 0;
            results.add(SeatReplay.score(original, seat, count, history, 60));
        }
        results.sort((a, b) -> Double.compare(b.getScore(), a.getScore()));
        return results;
    }

    @Test
    void reproduceBothOriginalLists() throws Exception {
        List<String> layout = Files.readAllLines(BASELINE.resolve("positions.csv"));
        List<String> expected = Files.readAllLines(BASELINE.resolve("original.csv"));
        List<String> actual = new ArrayList<>();

        for (int history = 0; history <= 1; history++) {
            List<RecommendedSeatVO> ranking = rank(layout, history);
            for (int rank = 1; rank <= 5; rank++) {
                RecommendedSeatVO seat = ranking.get(rank - 1);
                actual.add(history + "," + rank + "," + seat.getSeatNo() + "," + seat.getScore());
            }
        }

        assertEquals(61, layout.size());
        assertEquals(expected.subList(1, expected.size()), actual);
    }
}
