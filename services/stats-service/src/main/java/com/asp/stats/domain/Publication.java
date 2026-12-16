package com.asp.stats.domain;

import java.time.Instant;

/** 一次读取固定发布状态与同一代数据，刷新失败时保留原生成时间。 */
public record Publication(String state, String id, String version, Instant generatedAt, StatsDataset data) {
    public Publication withState(String next) {
        return new Publication(next, id, version, generatedAt, data);
    }

    @FunctionalInterface
    public interface Reader {
        Publication current();
    }
}
