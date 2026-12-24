package com.asp.stats.domain;

import java.time.Instant;

/** 保存预测质量门槛的可复核证据，独立于面向页面的精简响应。 */
@FunctionalInterface
public interface ForecastAudit {
    void save(Run run);

    record Run(String snapshotId, String metricVersion, String methodVersion,
               StatsView.Scope scope, Instant dataAsOf, Instant evaluatedAt,
               ForecastEvaluator.Evaluation evaluation) {}
}
