package com.asp.stats.domain;

import java.time.Instant;

/** 一次读取固定发布状态与原始水位，刷新失败时仍可引用上一份事实。 */
public record Publication(String state, String key, String metricVersion, Instant generatedAt,
                          StatsDataset facts) {
    public static Publication missing(String state) {
        return new Publication(state, "", "", Instant.EPOCH,
                new StatsDataset(java.util.List.of(), java.util.List.of(), java.util.Map.of(),
                        java.util.Set.of(), Instant.EPOCH, false, false));
    }
}
