package com.asp.search.event;

import java.util.List;
import java.util.Set;

/**
 * output.ingested / output.corrected 事件。
 *
 * <p>事件信封与载荷字段名对齐 {@code contracts/events/scholaris.asyncapi.yaml} 的
 * OutputIngestedPayload：outputId / outputVersion / scholarIds / type / sourceIds / change。
 * 其中 title、fieldCodes 等为“公开投影”内容，生产环境由投影接口补齐，本模块在本地实现中直接携带。
 */
public record OutputIngestedEvent(
        String eventId,
        String outputId,
        long outputVersion,
        String type,
        List<String> scholarIds,
        List<String> sourceIds,
        String change,
        String title,
        Set<String> fieldCodes,
        Set<String> institutionIds,
        Integer publishYear,
        String datePrecision,
        Integer citationCount) {
}
