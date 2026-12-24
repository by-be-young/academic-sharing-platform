package com.asp.stats.domain;

import java.util.List;

/** 对自然年计数执行固定的前三期均值回测，保留训练与验证期以便审计。 */
public final class ForecastEvaluator {
    public static final int MIN_TRAINING_PERIODS = 5;
    public static final int VALIDATION_PERIODS = 3;
    private static final int WINDOW = 3;

    public Evaluation evaluate(List<Period> history) {
        if (history.size() < MIN_TRAINING_PERIODS + VALIDATION_PERIODS) {
            return new Evaluation(State.INSUFFICIENT_DATA, List.copyOf(history), List.of(),
                    null, null, List.of());
        }

        int validationStart = history.size() - VALIDATION_PERIODS;
        List<Period> training = List.copyOf(history.subList(0, validationStart));
        List<Period> validation = List.copyOf(history.subList(validationStart, history.size()));
        double scaledForecastError = 0;
        double baselineError = 0;
        for (int i = validationStart; i < history.size(); i++) {
            double actual = history.get(i).value();
            // 年度值是整数计数：先累计三倍绝对误差，再统一除以 3，避免均值的
            // 浮点舍入把数学上相等的 MAE 判成“高于基线”。验证期不读取未来值。
            double previousSum = history.get(i - 3).value() + history.get(i - 2).value()
                    + history.get(i - 1).value();
            scaledForecastError += Math.abs(previousSum - WINDOW * actual);
            baselineError += Math.abs(history.get(i - 1).value() - actual);
        }

        double mae = scaledForecastError / (WINDOW * VALIDATION_PERIODS);
        double baselineMae = baselineError / VALIDATION_PERIODS;
        if (scaledForecastError > WINDOW * baselineError) {
            return new Evaluation(State.UNAVAILABLE, training, validation, mae, baselineMae, List.of());
        }

        Period last = history.getLast();
        Period prediction = new Period(last.year() + 1, meanLastThree(history, history.size()));
        return new Evaluation(State.READY, training, validation, mae, baselineMae, List.of(prediction));
    }

    private static double meanLastThree(List<Period> history, int endExclusive) {
        return (history.get(endExclusive - WINDOW).value()
                + history.get(endExclusive - WINDOW + 1).value()
                + history.get(endExclusive - 1).value()) / (double) WINDOW;
    }

    public enum State { READY, INSUFFICIENT_DATA, UNAVAILABLE }
    public record Period(int year, double value) {}
    public record Evaluation(State state, List<Period> training, List<Period> validation,
                             Double mae, Double baselineMae, List<Period> forecast) {}
}
