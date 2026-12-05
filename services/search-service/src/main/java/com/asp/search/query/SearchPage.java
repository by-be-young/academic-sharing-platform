package com.asp.search.query;

import com.asp.search.model.OutputDoc;

import java.util.List;
import java.util.Map;

public record SearchPage(
        List<OutputDoc> items,
        long total,
        int page,
        int size,
        String nextCursor,
        String effectiveSort,
        Map<String, List<FacetValue>> facets) {
}
