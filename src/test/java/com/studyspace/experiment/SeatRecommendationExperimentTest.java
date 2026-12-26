package com.studyspace.experiment;

import com.studyspace.experiment.SeatReplay.Method;
import com.studyspace.experiment.SeatReplay.Request;
import com.studyspace.experiment.SeatReplay.Result;
import com.studyspace.service.SeatScoreCalculator;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static com.studyspace.experiment.ExperimentDataTest.*;
import static org.junit.jupiter.api.Assertions.*;

class SeatRecommendationExperimentTest {
    private static final Path RAW = Path.of("experiment/raw");
    private static final Path SUMMARY = Path.of("experiment/summary");
    private static final String METRICS = "successPct,preferencePct,allPreferencePct,fragmentsPerDay,utilizationPct";
    private static final List<Method> WEIGHTS = List.of(new Method("A", 0.6), new Method("A", 0.5), new Method("A", 0.7));

    record Metrics(double success, double preference, double allPreference, double fragments, double utilization) {}
    record Average(int load, Method method, Metrics metrics, Metrics sampleStdDev) {}

    @Test
    void tuneThenEvaluate() throws IOException {
        Files.createDirectories(RAW);
        Files.createDirectories(SUMMARY);
        List<Result> tuning = replay("tuning", TUNING, WEIGHTS);
        assertEquals(45, tuning.size());
        List<Average> averages = summarize(tuning, WEIGHTS);
        List<Average> overall = acrossLoads(averages);
        Method chosen = selectWeight(overall);
        save("tuning", tuning, averages);
        saveAverages("weights", overall);
        System.out.println("Selected preference weight = " + chosen.weight());

        // 只允许调权集决定权重。线上默认值同步后才能读取评价请求。
        assertEquals(chosen.weight(), SeatScoreCalculator.DEFAULT_PREFERENCE_WEIGHT);
        List<Method> groups = List.of(chosen, new Method("B", 1), new Method("C", 0), new Method("D", -1));
        List<Result> evaluation = replay("evaluation", EVALUATION, groups);

        assertEquals(60, evaluation.size());
        save("evaluation", evaluation, summarize(evaluation, groups));
    }

    private List<Result> replay(String stage, int[] seeds, List<Method> methods) throws IOException {
        List<Result> results = new ArrayList<>();
        for (int load : LOADS) {
            for (int seed : seeds) {
                SeatReplay sample = new SeatReplay(stage, seed, load);
                for (Method method : methods) {
                    Result result = sample.run(method);
                    verifyCounts(result);
                    results.add(result);
                }
            }
        }
        return results;
    }

    private void verifyCounts(Result result) {
        assertEquals(result.load() * DAYS, result.requests());
        assertEquals(352800, result.capacityMinutes());
        assertTrue(result.hits() <= result.candidates() && result.candidates() <= result.requests());
        assertTrue(result.bookedMinutes() <= result.capacityMinutes());
        assertTrue(result.bookedMinutes() >= result.candidates() * 60);
        assertTrue(result.bookedMinutes() <= result.candidates() * 240);
        Metrics metrics = metrics(result);
        if (result.candidates() > 0) {
            assertEquals(metrics.allPreference(), metrics.success() * metrics.preference() / 100, 1e-9);
        }
    }

    private double percent(int numerator, int denominator) {
        if (denominator == 0) return Double.NaN;
        return 100.0 * numerator / denominator;
    }

    private Metrics metrics(Result result) {
        return new Metrics(percent(result.candidates(), result.requests()), percent(result.hits(), result.candidates()),
                percent(result.hits(), result.requests()), (double) result.fragments() / DAYS,
                percent(result.bookedMinutes(), result.capacityMinutes()));
    }

    private List<Average> summarize(List<Result> results, List<Method> methods) {
        List<Average> averages = new ArrayList<>();
        for (int load : LOADS) {
            for (Method method : methods) {
                List<Metrics> batch = new ArrayList<>();
                for (Result result : results) {
                    if (result.load() == load && result.method().equals(method)) batch.add(metrics(result));
                }
                assertEquals(5, batch.size());
                Metrics average = mean(batch);
                averages.add(new Average(load, method, average, sampleStdDev(batch, average)));
            }
        }
        return averages;
    }

    private List<Average> acrossLoads(List<Average> averages) {
        List<Average> overall = new ArrayList<>();
        for (Method method : WEIGHTS) {
            List<Metrics> loads = new ArrayList<>();
            for (Average average : averages) {
                if (average.method().equals(method)) loads.add(average.metrics());
            }
            assertEquals(3, loads.size());
            overall.add(new Average(0, method, mean(loads), null));
        }
        return overall;
    }

    private Metrics mean(List<Metrics> batch) {
        double success = 0;
        double preference = 0;
        double allPreference = 0;
        double fragments = 0;
        double utilization = 0;
        for (Metrics value : batch) {
            success += value.success();
            preference += value.preference();
            allPreference += value.allPreference();
            fragments += value.fragments();
            utilization += value.utilization();
        }
        int size = batch.size();
        return new Metrics(success / size, preference / size, allPreference / size, fragments / size, utilization / size);
    }

    private Metrics sampleStdDev(List<Metrics> batch, Metrics average) {
        double success = 0;
        double preference = 0;
        double allPreference = 0;
        double fragments = 0;
        double utilization = 0;
        for (Metrics value : batch) {
            success += square(value.success() - average.success());
            preference += square(value.preference() - average.preference());
            allPreference += square(value.allPreference() - average.allPreference());
            fragments += square(value.fragments() - average.fragments());
            utilization += square(value.utilization() - average.utilization());
        }
        // 每个种子的七天结果算一个样本，五次评价的样本方差分母为 4。
        int divisor = batch.size() - 1;
        return new Metrics(Math.sqrt(success / divisor), Math.sqrt(preference / divisor),
                Math.sqrt(allPreference / divisor), Math.sqrt(fragments / divisor), Math.sqrt(utilization / divisor));
    }

    private double square(double difference) {
        return difference * difference;
    }

    private Method selectWeight(List<Average> overall) {
        double bestUse = 0;
        for (Average item : overall) bestUse = Math.max(bestUse, item.metrics().utilization());
        double bestPreference = 0;
        for (Average item : overall) {
            if (item.metrics().utilization() < bestUse - 1) continue;
            bestPreference = Math.max(bestPreference, item.metrics().allPreference());
        }
        Average best = null;
        for (Average item : overall) {
            Metrics value = item.metrics();
            if (value.utilization() < bestUse - 1 || value.allPreference() < bestPreference - 1) continue;
            // WEIGHTS 按 0.6、0.5、0.7 排列，同碎片数时保留先出现的权重。
            if (best == null || value.fragments() < best.metrics().fragments()) best = item;
        }
        return best.method();
    }

    private void save(String stage, List<Result> results, List<Average> averages) throws IOException {
        StringBuilder csv = new StringBuilder("load,seed,group,preferenceWeight,timeWeight,requests,candidates,hits,"
                + "fragments,bookedMinutes,capacityMinutes," + METRICS + "\n");
        for (Result r : results) {
            csv.append(r.load()).append(',').append(r.seed()).append(',').append(methodColumns(r.method()))
                    .append(r.requests()).append(',').append(r.candidates()).append(',').append(r.hits()).append(',')
                    .append(r.fragments()).append(',').append(r.bookedMinutes()).append(',').append(r.capacityMinutes())
                    .append(',').append(metricColumns(metrics(r))).append('\n');
        }
        Files.writeString(RAW.resolve(stage + ".csv"), csv);
        saveAverages(stage, averages);
    }

    private void saveAverages(String name, List<Average> averages) throws IOException {
        boolean evaluation = name.equals("evaluation");
        StringBuilder csv = new StringBuilder("load,group,preferenceWeight,timeWeight," + METRICS);
        if (evaluation) {
            csv.append(",successPctStdDev,preferencePctStdDev,allPreferencePctStdDev,fragmentsPerDayStdDev,utilizationPctStdDev");
        }
        csv.append('\n');
        for (Average row : averages) {
            csv.append(row.load() == 0 ? "mean" : row.load()).append(',').append(methodColumns(row.method()))
                    .append(metricColumns(row.metrics()));
            if (evaluation) csv.append(',').append(metricColumns(row.sampleStdDev()));
            csv.append('\n');
        }
        Files.writeString(SUMMARY.resolve(name + ".csv"), csv);
    }

    private String methodColumns(Method method) {
        if (method.group().equals("D")) return "D,,,";
        return String.format(Locale.ROOT, "%s,%.1f,%.1f,", method.group(), method.weight(), 1 - method.weight());
    }

    private String metricColumns(Metrics metrics) {
        return format(metrics.success()) + "," + format(metrics.preference()) + "," + format(metrics.allPreference())
                + "," + format(metrics.fragments()) + "," + format(metrics.utilization());
    }

    private String format(double value) {
        if (Double.isNaN(value)) return "暂无数据";
        return String.format(Locale.ROOT, "%.8f", value);
    }

    private Average example(int index, double utilization, double allPreference, double fragments) {
        return new Average(0, WEIGHTS.get(index), new Metrics(100, allPreference, allPreference, fragments, utilization), null);
    }

    @Test
    void applyThresholdsBeforeFragmentsAndKeepPriorityOnTies() {
        Average first = example(0, 80, 70, 15);
        Average second = example(1, 79, 69, 10);
        Average outsideUse = example(2, 78.9999, 80, 1);
        Average outsidePreference = example(2, 80, 68.9999, 1);
        Average tie = example(2, 80, 70, 15);

        Method byUse = selectWeight(List.of(first, second, outsideUse));
        Method byPreference = selectWeight(List.of(first, second, outsidePreference));
        Method byTie = selectWeight(List.of(first, tie));

        assertEquals(0.5, byUse.weight());
        assertEquals(0.5, byPreference.weight());
        assertEquals(0.6, byTie.weight());
    }

    @Test
    void fiveRunsUseSampleStandardDeviation() {
        List<Metrics> batch = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            batch.add(new Metrics(100, 2 * i, 3 * i, i, 4 * i));
        }

        Metrics deviation = sampleStdDev(batch, mean(batch));

        // 1 至 5 的离均差平方和为 10，样本标准差为 √(10/4)。
        double expected = Math.sqrt(2.5);
        assertEquals(0, deviation.success());
        assertEquals(2 * expected, deviation.preference(), 1e-10);
        assertEquals(3 * expected, deviation.allPreference(), 1e-10);
        assertEquals(expected, deviation.fragments(), 1e-10);
        assertEquals(4 * expected, deviation.utilization(), 1e-10);
    }

    @Test
    void checkDenominators() {
        Result example = new Result(100, 11, WEIGHTS.get(0), 100, 80, 60, 14, 9000, 352800);

        Metrics actual = metrics(example);

        assertEquals(80, actual.success());
        assertEquals(75, actual.preference());
        assertEquals(60, actual.allPreference());
        assertEquals(2, actual.fragments());
        assertEquals(100.0 * 9000 / 352800, actual.utilization());
        assertEquals("暂无数据", format(percent(0, 0)));
    }

    @Test
    void countOnlyFinalShortGapsIncludingEdges() {
        List<Request> day = new ArrayList<>(List.of(new Request(1, 2, 660, 720),
                new Request(1, 1, 510, 600), new Request(1, 3, 750, 810), new Request(1, 4, 1200, 1290)));

        int fragments = SeatReplay.countFragments(day);

        assertEquals(3, fragments);
        assertEquals(-1, SeatReplay.availableTimeScore(new Request(1, 5, 570, 660), day));
        assertEquals(100, SeatReplay.availableTimeScore(new Request(1, 5, 600, 660), day));
    }
}
