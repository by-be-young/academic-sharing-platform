package com.asp.output.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * 成果读快照：聚合一次详情所需的全部事实，供用例组装详情、相关成果与来源完整度。
 * registeredSourceCount 只统计已在数据源登记且准入通过的来源。
 */
public record OutputSnapshot(
    long id,
    OutputType type,
    String title,
    OutputDetail.RelatedDate relatedDate,
    Integer citationCount,
    boolean publicVisible,
    String abstractText,
    List<OutputDetail.Source> sources,
    int registeredSourceCount,
    OutputDetail.TypeDetails typeDetails,
    List<OutputDetail.Author> authorships,
    List<OutputDetail.ScholarCard> authors,
    List<OutputDetail.Institution> institutions,
    List<String> fields,
    List<String> keywords,
    Instant updatedAt
) {

    /** 该成果署名关联的学者标识，用于对象权限判定。 */
    public Set<String> authorScholarIds() {
        return authorships.stream()
            .map(OutputDetail.Author::scholarId)
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    public OutputDetail.Summary summary() {
        return new OutputDetail.Summary(String.valueOf(id), type.code(), title, authors, relatedDate,
            citationCount);
    }
}
