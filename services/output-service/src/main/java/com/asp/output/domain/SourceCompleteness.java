package com.asp.output.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * 来源完整度：已登记来源数与缺失字段清单。
 * ruleVersion 标识判定口径版本，字段缺失按契约字段名报告，不含维护信息。
 */
public record SourceCompleteness(
    int sourceCount,
    int registeredSourceCount,
    List<String> missingFields,
    String ruleVersion
) {
}
