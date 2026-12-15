package com.asp.stats.domain;

/** 统计事实读取端口；实现可替换为 MySQL 或测试内存数据。 */
public interface StatsFactStore {
    StatsDataset load();
}