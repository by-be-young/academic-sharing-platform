package com.asp.stats.domain;

import java.util.List;

/** 对自然年计数执行固定的前三期均值回测，保留训练与验证期以便审计。 */
public final class ForecastEvaluator {
    public static final int MIN_TRAINING_PERIODS = 5;
    public static final int VALIDATION_PERIODS = 3;
    private static final int WINDOW = 3;

    public Evaluation evaluate(List<Period> history, int currentYear) {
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

        // 筛选截止年可能早于去年。只滚动三个值，不把中间推算当作历史或验证样本。
        int end = history.size();
        double a = history.get(end - 3).value();
        double b = history.get(end - 2).value();
        double c = history.getLast().value();
        for (int year = history.getLast().year() + 1; year <= currentYear; year++) {
            double next = (a + b + c) / WINDOW;
            a = b;
            b = c;
            c = next;
        }
        return new Evaluation(State.READY, training, validation, mae, baselineMae,
                List.of(new Period(currentYear, c), new Period(currentYear + 1, (a + b + c) / WINDOW)));
    }

    public enum State { READY, INSUFFICIENT_DATA, UNAVAILABLE }
    public record Period(int year, double value) {}
    public record Evaluation(State state, List<Period> training, List<Period> validation,
                             Double mae, Double baselineMae, List<Period> forecast) {}
}
