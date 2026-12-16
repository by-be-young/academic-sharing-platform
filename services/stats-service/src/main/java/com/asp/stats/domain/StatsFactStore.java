package com.asp.stats.domain;

/** 只读统计卷，空版本键选择当前清单，非空版本键固定历史事实。 */
public interface StatsFactStore {
    Publication read(String key);
}
