package com.asp.stats.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForecastEvaluatorTest {
    private final ForecastEvaluator evaluator = new ForecastEvaluator();

    @Test
    void eightYearsSupportBothHorizonsWithThreeValidationYears() {
        var history = periods(1, 2, 3, 4, 5, 6, 7, 8);
        var results = evaluator.evaluate(history, 2018).horizons();
        assertEquals(ForecastEvaluator.Kind.MODEL, results.getFirst().kind());
        assertEquals(ForecastEvaluator.Kind.MODEL, results.getLast().kind());
        assertEquals(4, results.getLast().initialTraining().size());
        assertEquals(history.subList(5, 8), results.getLast().validation());
        assertTrue(evaluator.evaluate(history.subList(0, 7), 2017).horizons().stream()
                .allMatch(target -> target.kind() == ForecastEvaluator.Kind.INSUFFICIENT_DATA));
    }

    @Test
    void fitsLinearTrendWithoutUsingIntermediateFutureObservations() {
        var history = periods(10, 20, 30, 40, 50, 60, 70, 80, 90, 100);
        var targets = evaluator.evaluate(history, 2020).horizons();
        for (var target : targets) {
            assertEquals(ForecastEvaluator.Kind.MODEL, target.kind());
            assertEquals("linear_trend", target.method());
            assertEquals(0.0, target.best().mae());
            assertEquals(10.0 * target.steps(), target.baselineMae());
            assertEquals(100.0 + 10 * target.steps(), target.value());
            assertEquals(history.subList(0, target.steps() == 2 ? 4 : 5), target.initialTraining());
            assertEquals(history.subList(5, 10), target.validation());
            assertEquals(6, target.scores().size());
        }
    }

    @Test
    void usesLatestObservationForEachFallbackAndKeepsCandidateErrors() {
        var history = periods(4, 4, 4, 7, 10, 9, 10, 10);
        var targets = evaluator.evaluate(history, 2018).horizons();
        for (var target : targets) {
            assertEquals(ForecastEvaluator.Kind.BASELINE, target.kind());
            assertEquals("last_observation", target.method());
            assertEquals(10.0, target.value());
            assertTrue(target.scores().stream().allMatch(score -> score.mae() > target.baselineMae()));
        }
        assertEquals(2.0 / 3, targets.getFirst().baselineMae());
        assertEquals(1.0, targets.getLast().baselineMae());
    }

    @Test
    void acceptsEqualErrorAndUsesDeterministicTieBreak() {
        var targets = evaluator.evaluate(periods(2, 2, 2, 2, 2, 2, 2, 2, 2), 2019).horizons();
        for (var target : targets) {
            assertEquals(ForecastEvaluator.Kind.MODEL, target.kind());
            assertEquals("moving_average_3", target.method());
            assertEquals(0.0, target.best().mae());
            assertEquals(target.best().mae(), target.baselineMae());
        }
    }

    @Test
    void usesActualStepsWhenHistoricalFilterEndsBeforeLastYear() {
        var targets = evaluator.evaluate(periods(1, 2, 3, 4, 5, 6, 7, 8, 9, 10), 2022).horizons();
        assertEquals(3, targets.getFirst().steps());
        assertEquals(13.0, targets.getFirst().value());
        assertEquals(3.0, targets.getFirst().baselineMae());
        assertEquals(4, targets.getLast().steps());
        assertEquals(ForecastEvaluator.Kind.INSUFFICIENT_DATA, targets.getLast().kind());
    }

    @Test
    void weightedAverageAndSmoothingCanWinAtDifferentHorizons() {
        var targets = evaluator.evaluate(periods(12, 5, 8, 12, 5, 9, 8, 9), 2018).horizons();
        var oneStep = targets.getFirst();
        assertEquals("weighted_moving_average_3", oneStep.method());
        assertEquals(5.0 / 6, oneStep.best().mae(), 1e-12);
        assertEquals(26.0 / 3, oneStep.value());
        var twoSteps = targets.getLast();
        assertEquals("exponential_smoothing", twoSteps.method());
        assertEquals(73.0 / 96, twoSteps.best().mae(), 1e-12);
        assertEquals(8.5703125, twoSteps.value());
    }

    @Test
    void comparesMeanAndMedianIncrementsUsingOnlyEachTrainingPrefix() {
        var targets = evaluator.evaluate(periods(4, 8, 8, 2, 3, 2, 6, 11), 2018).horizons();
        assertEquals("mean_increment", targets.getFirst().method());
        assertEquals(12.0, targets.getFirst().value());
        assertEquals("median_increment", targets.getLast().method());
        assertEquals(13.0, targets.getLast().value());
        assertEquals(11.0 / 3, targets.getLast().best().mae(), 1e-12);
    }

    @Test
    void clipsNegativeLinearProjections() {
        var targets = evaluator.evaluate(periods(90, 80, 70, 60, 50, 40, 30, 20, 10), 2019).horizons();
        assertEquals("linear_trend", targets.getLast().method());
        assertEquals(0.0, targets.getLast().value());
    }

    private static List<ForecastEvaluator.Period> periods(long... values) {
        var periods = new ArrayList<ForecastEvaluator.Period>();
        for (int i = 0; i < values.length; i++) {
            periods.add(new ForecastEvaluator.Period(2010 + i, values[i]));
        }
        return List.copyOf(periods);
    }
}
