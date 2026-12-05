package com.asp.search.model;

import java.util.List;
import java.util.Set;

/**
 * 索引侧文档。字段名对齐 ES 模板（asp_outputs）：output_id / output_type /
 * publish_year / date_precision / citation_count；对外响应再由 OutputSummary 转换。
 */
public record OutputDoc(
        String outputId,
        String outputType,
        String title,
        Set<String> fieldCodes,
        Set<String> institutionIds,
        Integer publishYear,
        String datePrecision,
        Integer citationCount,
        List<AuthorCard> authors,
        long outputVersion) {

    public OutputSummary toSummary() {
        String value = publishYear == null ? null : String.valueOf(publishYear);
        return new OutputSummary(outputId, outputType, title,
                authors == null ? List.of() : authors,
                new RelatedDate(value, datePrecision == null ? "year" : datePrecision),
                citationCount);
    }
}
