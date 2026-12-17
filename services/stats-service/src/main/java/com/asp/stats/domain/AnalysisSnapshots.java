package com.asp.stats.domain;

import java.util.Optional;

/** C2-02 分析输入的不可变快照端口，可由统计发布层提供实现。 */
public interface AnalysisSnapshots {
    Snapshot save(Snapshot snapshot);
    Optional<Snapshot> find(String snapshotId);

    record Snapshot(StatsView.Meta meta, StatsDataset facts) {}
}
