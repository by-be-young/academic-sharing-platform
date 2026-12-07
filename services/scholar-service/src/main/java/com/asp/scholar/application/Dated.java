package com.asp.scholar.application;

import java.time.Instant;

/** 带数据时间的板块读数；asOf 为空表示来源未提供更新时间，由调用方按读取时刻兜底。 */
public record Dated<T>(T value, Instant asOf) {
}
