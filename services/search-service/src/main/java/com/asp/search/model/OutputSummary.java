package com.asp.search.model;

import java.util.List;

/**
 * 契约 search.openapi.yaml#OutputSearch.items 的 OutputSummary。
 * 字段名与契约逐字一致：id / type / title / authors / relatedDate / citationCount。
 */
public record OutputSummary(
        String id,
        String type,
        String title,
        List<AuthorCard> authors,
        RelatedDate relatedDate,
        Integer citationCount) {
}
