package com.asp.stats.domain;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** 按目标年的实际步长回测候选模型，保留每个目标的完整评估。 */
public final class ForecastEvaluator {
    public static final String VERSION = "rolling_annual_models-v2";
    private static final int DEFAULT_TRAINING = 5;
    private static final int TWO_STEP_TRAINING = 4;
    private static final int MIN_VALIDATION_PERIODS = 3;

    public Evaluation evaluate(List<Period> history, int currentYear) {
        if (history.isEmpty()) {
            return new Evaluation(List.of());
        }
        int lastYear = history.getLast().year();
        double[] values = history.stream().mapToDouble(Period::value).toArray();
        return new Evaluation(List.of(
                evaluateTarget(history, values, currentYear, currentYear - lastYear),
                evaluateTarget(history, values, currentYear + 1, currentYear + 1 - lastYear)));
    }

    /** 每折的训练截止点随目标移动，相同目标的所有方法共用相同训练前缀。 */
    private Horizon evaluateTarget(List<Period> history, double[] values, int year, int steps) {
        // 两步回测留出中间一年，8 期历史仍能验证最后 3 个目标年。
        int training = steps == 2 ? TWO_STEP_TRAINING : DEFAULT_TRAINING;
        int firstTarget = training - 1 + steps;
        int folds = values.length - firstTarget;
        if (folds < MIN_VALIDATION_PERIODS) {
            return new Horizon(year, steps, Kind.INSUFFICIENT_DATA, null, null, null, null,
                    List.of(), List.of(), List.of());
        }

        List<Period> validation = List.copyOf(history.subList(firstTarget, history.size()));
        double baselineError = 0;
        for (int target = firstTarget; target < values.length; target++) {
            baselineError += Math.abs(values[target - steps] - values[target]);
        }
        double baselineMae = baselineError / folds;
        // 只容纳计数浮点运算的舍入误差，保持数学上的等误差边界。
        double roundingTolerance = 8 * Math.ulp(Arrays.stream(values).max().orElseThrow());

        List<Score> scores = new ArrayList<>();
        for (Model model : Model.values()) {
            double error = 0;
            for (int target = firstTarget; target < values.length; target++) {
                error += Math.abs(predict(model, values, target - steps + 1, steps) - values[target]);
            }
            double mae = error / folds;
            scores.add(new Score(model.id, Math.abs(mae - baselineMae) <= roundingTolerance ? baselineMae : mae));
        }
        Score best = scores.stream().min(Comparator.comparingDouble(Score::mae)).orElseThrow();
        boolean passed = best.mae() <= baselineMae;
        Model selected = Arrays.stream(Model.values()).filter(model -> model.id.equals(best.method()))
                .findFirst().orElseThrow();
        double value = passed ? predict(selected, values, values.length, steps) : values[values.length - 1];
        return new Horizon(year, steps, passed ? Kind.MODEL : Kind.BASELINE, value,
                passed ? selected.id : "last_observation", best, baselineMae,
                List.copyOf(history.subList(0, training)), validation, List.copyOf(scores));
    }

    private double predict(Model model, double[] values, int end, int steps) {
        return switch (model) {
            case MOVING_AVERAGE -> movingAverage(values, end, steps, 1, 1, 1);
            case WEIGHTED_MOVING_AVERAGE -> movingAverage(values, end, steps, 1, 2, 3);
            case LINEAR_TREND -> linearTrend(values, end, steps);
            case MEAN_INCREMENT -> {
                double mean = (values[end - 1] - values[0]) / (end - 1);
                yield Math.max(0, values[end - 1] + steps * mean);
            }
            case MEDIAN_INCREMENT -> Math.max(0, values[end - 1] + steps * medianIncrement(values, end));
            case EXPONENTIAL_SMOOTHING -> {
                double level = values[0];
                for (int i = 1; i < end; i++) {
                    level = (level + values[i]) / 2;
                }
                yield level;
            }
        };
    }

    /** 只对本折训练区间的相邻年差值排序，保持原始时间序列有序。 */
    private double medianIncrement(double[] values, int end) {
        double[] changes = new double[end - 1];
        for (int i = 1; i < end; i++) {
            changes[i - 1] = values[i] - values[i - 1];
        }
        Arrays.sort(changes);
        int middle = changes.length / 2;
        return changes.length % 2 == 0 ? (changes[middle - 1] + changes[middle]) / 2 : changes[middle];
    }

    private double movingAverage(double[] values, int end, int steps, int oldestWeight,
                                 int middleWeight, int newestWeight) {
        double oldest = values[end - 3];
        double middle = values[end - 2];
        double newest = values[end - 1];
        int weightSum = oldestWeight + middleWeight + newestWeight;
        for (int step = 0; step < steps; step++) {
            double next = (oldestWeight * oldest + middleWeight * middle + newestWeight * newest) / weightSum;
            oldest = middle;
            middle = newest;
            newest = next;
        }
        return newest;
    }

    private double linearTrend(double[] values, int end, int steps) {
        // 输入在首末观测之间逐自然年连续，使用索引可避免大年份带来的相减误差。
        double middle = (end - 1) / 2.0;
        double sum = 0;
        double covariance = 0;
        double variance = 0;
        for (int i = 0; i < end; i++) {
            double offset = i - middle;
            sum += values[i];
            covariance += offset * values[i];
            variance += offset * offset;
        }
        return Math.max(0, sum / end + (end - 1 + steps - middle) * covariance / variance);
    }

    private enum Model {
        MOVING_AVERAGE("moving_average_3"),
        WEIGHTED_MOVING_AVERAGE("weighted_moving_average_3"),
        LINEAR_TREND("linear_trend"),
        EXPONENTIAL_SMOOTHING("exponential_smoothing"),
        MEAN_INCREMENT("mean_increment"),
        MEDIAN_INCREMENT("median_increment");

        private final String id;

        Model(String id) {
            this.id = id;
        }
    }

    public enum Kind { MODEL, BASELINE, INSUFFICIENT_DATA }
    public record Period(int year, double value) {}
    public record Score(String method, double mae) {}
    public record Horizon(int year, int steps, Kind kind, Double value, String method, Score best,
                          Double baselineMae, List<Period> initialTraining, List<Period> validation,
                          List<Score> scores) {}
    public record Evaluation(List<Horizon> horizons) {}
}
