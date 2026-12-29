package com.asp.stats.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ForecastEvaluatorTest {
    private final ForecastEvaluator evaluator = new ForecastEvaluator();

    @Test
    void requiresFiveTrainingAndThreeValidationPeriods() {
        var result = evaluator.evaluate(periods(1, 2, 3, 4, 5, 6, 7), 2017);
        assertEquals(ForecastEvaluator.State.INSUFFICIENT_DATA, result.state());
        assertTrue(result.forecast().isEmpty());
    }

    @Test
    void recordsChronologicalSplitAndAcceptsMaeEqualToBaseline() {
        var result = evaluator.evaluate(periods(2, 2, 2, 2, 2, 2, 2, 2), 2018);
        assertEquals(ForecastEvaluator.State.READY, result.state());
        assertEquals(5, result.training().size());
        assertEquals(2010, result.training().getFirst().year());
        assertEquals(3, result.validation().size());
        assertEquals(2015, result.validation().getFirst().year());
        assertEquals(0.0, result.mae());
        assertEquals(result.mae(), result.baselineMae());
        assertEquals(new ForecastEvaluator.Period(2018, 2.0), result.forecast().getFirst());
    }

    @Test
    void suppressesForecastWhenMovingAverageIsWorseThanBaseline() {
        var result = evaluator.evaluate(periods(0, 0, 0, 0, 0, 10, 10, 10), 2018);
        assertEquals(ForecastEvaluator.State.UNAVAILABLE, result.state());
        assertTrue(result.mae() > result.baselineMae());
        assertTrue(result.forecast().isEmpty());
    }

    @Test
    void rollingValidationUsesOnlyPrecedingActualsAndKeepsFinalThreeAsHoldout() {
        var result = evaluator.evaluate(periods(1, 1, 1, 1, 1, 1, 4, 1, 4), 2019);
        assertEquals(6, result.training().size());
        assertEquals(2016, result.validation().getFirst().year());
        assertEquals(2.0, result.mae(), 1e-12);
        assertEquals(3.0, result.baselineMae(), 1e-12);
        assertEquals(ForecastEvaluator.State.READY, result.state());
        assertEquals(List.of(new ForecastEvaluator.Period(2019, 3.0),
                new ForecastEvaluator.Period(2020, 8.0 / 3)), result.forecast());
    }

    @Test
    void carriesUnroundedEstimatesAcrossEarlierFilterEnd() {
        var result = evaluator.evaluate(periods(1, 1, 1, 1, 1, 1, 4, 1, 4), 2021);
        assertEquals(2, result.forecast().size());
        assertEquals(2021, result.forecast().getFirst().year());
        assertEquals((4 + 3 + 8.0 / 3) / 3, result.forecast().getFirst().value(), 1e-12);
    }

    @Test
    void equalNonzeroMaeIsNotRejectedBecauseOfOneThirdRounding() {
        var result = evaluator.evaluate(periods(0, 0, 0, 1, 3, 2, 2, 2), 2018);
        assertEquals(ForecastEvaluator.State.READY, result.state());
        assertEquals(1.0 / 3.0, result.mae());
        assertEquals(result.baselineMae(), result.mae());
    }

    private static java.util.List<ForecastEvaluator.Period> periods(long... values) {
        var periods = new ArrayList<ForecastEvaluator.Period>();
        for (int i = 0; i < values.length; i++) {
            periods.add(new ForecastEvaluator.Period(2010 + i, values[i]));
        }
        return List.copyOf(periods);
    }
}
