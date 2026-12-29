package com.asp.search.infrastructure.search;

/**
 * 相关性打分配置（SPEC-SRCH-002 §2.2 B / §2.5）：权重 w1/w2/w3、时间衰减常数 τ、
 * 引用量归一化分母 maxCitation 与配置 version 均由 application.yml 的 asp.search.rank 段
 * 在启动时加载，不在打分代码中硬编码。
 */
record RankingConfig(double w1, double w2, double w3, double tauDays, double maxCitation, String version) {
    RankingConfig {
        if (!(w1 >= 0) || !(w2 >= 0) || !(w3 >= 0) || !(tauDays > 0) || !(maxCitation >= 0)
                || Double.isInfinite(w1 + w2 + w3 + tauDays + maxCitation)) {
            throw new IllegalArgumentException("相关性打分配置非法：w1/w2/w3/maxCitation 须非负，τ 须为正");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("相关性打分配置缺少 version");
        }
    }

    /** log1p(maxCitation)：引用量对数归一化分母，maxCitation=0 时返回 0（分量记 0）。 */
    double logMaxCitation() {
        return Math.log1p(maxCitation);
    }
}