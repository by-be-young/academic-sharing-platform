package com.asp.search.query;

import java.util.List;

/** 检索条件。同一字段多值为 OR，跨字段为 AND。 */
public record SearchQuery(
        String q,
        List<String> types,
        List<String> fields,
        List<String> institutionIds,
        Integer yearFrom,
        Integer yearTo,
        String sort,
        int page,
        int size,
        String cursor) {

    public SearchQuery {
        types = types == null ? List.of() : List.copyOf(types);
        fields = fields == null ? List.of() : List.copyOf(fields);
        institutionIds = institutionIds == null ? List.of() : List.copyOf(institutionIds);
        sort = sort == null ? "relevance" : sort;
    }

    public boolean hasFilter() {
        return !types.isEmpty() || !fields.isEmpty() || !institutionIds.isEmpty()
                || yearFrom != null || yearTo != null;
    }

    public boolean isEmptyQuery() {
        return (q == null || q.isBlank()) && !hasFilter();
    }
}
