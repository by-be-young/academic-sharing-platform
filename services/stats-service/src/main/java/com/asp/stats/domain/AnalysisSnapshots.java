package com.asp.stats.domain;

import java.util.Optional;

/** 分析快照范围登记：标识沿用统计发布快照，只保存元信息，事实始终读取不可变发布卷。 */
public interface AnalysisSnapshots {
    void save(StatsView.Meta meta);
    Optional<StatsView.Meta> find(String snapshotId);
}