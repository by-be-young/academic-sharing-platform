package com.asp.search.query;

import com.asp.search.model.OutputDoc;

import java.util.List;
import java.util.Map;

/** page 在“使用游标”时为 null，与契约 OutputSearch.page 的可空定义一致。 */
public record SearchPage(
        List<OutputDoc> items,
        long total,
        Integer page,
        int size,
        String nextCursor,
        String effectiveSort,
        Map<String, List<FacetValue>> facets) {
}
