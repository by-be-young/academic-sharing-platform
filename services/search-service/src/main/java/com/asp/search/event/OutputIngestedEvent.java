package com.asp.search.event;

import java.util.Set;

/**
 * output.ingested / output.corrected 事件的可检索载荷。
 * eventId 用于幂等；version 用于旧版本不覆盖新版本。
 */
public record OutputIngestedEvent(
        String eventId,
        String outputId,
        long version,
        String type,
        String title,
        Set<String> fields,
        Set<String> institutionIds,
        Integer year,
        Integer citationCount) {
}
