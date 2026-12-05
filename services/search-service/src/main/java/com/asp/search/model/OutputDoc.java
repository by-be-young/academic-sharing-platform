package com.asp.search.model;

import java.util.Set;

/** 检索侧成果文档（投影后的可检索形态）。 */
public record OutputDoc(
        String id,
        String type,
        String title,
        Set<String> fields,
        Set<String> institutionIds,
        Integer year,
        Integer citationCount,
        long version) {
}
