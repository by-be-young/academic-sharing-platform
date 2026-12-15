package com.asp.stats.domain;

/** 统计事实源不可用，由接口层映射为 503。 */
public class StatsUnavailable extends RuntimeException {
    public StatsUnavailable(String message, Throwable cause) {
        super(message, cause);
    }
}