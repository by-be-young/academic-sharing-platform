package com.asp.search.infrastructure.search;

import com.asp.search.domain.OutputSearch.Bucket;
import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.Facet;
import com.asp.search.domain.OutputSearch.Sort;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 校验分面缓存按 refresh 代次隔离，且查询条件顺序不影响缓存键。 */
class FacetCacheTest {
    @Test
    void cachesWithinGenerationAndMissesAfterIndexOrRefreshChanges() {
        var cache = new FacetCache(null, new ObjectMapper(), "asp:search:", 300, 60_000_000_000L);
        var criteria = new Criteria("数据治理", List.of("paper"), List.of("0812"), List.of("11"),
                2020, 2025, Sort.citations);
        var facets = List.of(Facet.type, Facet.year);
        Map<Facet, List<Bucket>> values = Map.of(
                Facet.type, List.of(new Bucket("paper", 12)),
                Facet.year, List.of(new Bucket("2024", 8)));
        assertNull(cache.get("asp_outputs_v5:7", criteria, facets));
        cache.put("asp_outputs_v5:7", criteria, facets, values);
        assertEquals(values, cache.get("asp_outputs_v5:7", criteria, facets));
        assertNull(cache.get("asp_outputs_v5:8", criteria, facets));
        assertNull(cache.get("asp_outputs_v6:7", criteria, facets));
    }

    @Test
    void buildsStableKeyRegardlessOfListOrder() {
        var left = new Criteria("q", List.of("paper", "patent"), List.of("B", "A"), List.of("12", "11"),
                2020, 2025, Sort.relevance);
        var right = new Criteria("q", List.of("patent", "paper"), List.of("A", "B"), List.of("11", "12"),
                2020, 2025, Sort.relevance);
        assertEquals(FacetCache.key("g", left, List.of(Facet.year, Facet.type)),
                FacetCache.key("g", right, List.of(Facet.type, Facet.year)));
    }

    @Test
    void separatesCacheKeysBySearchScopeAndSyntheticToggle() {
        var all = new Criteria("q", List.of(), List.of(), List.of(), null, null,
                Sort.relevance, com.asp.search.domain.OutputSearch.SearchIn.all, true);
        var realOnly = new Criteria("q", List.of(), List.of(), List.of(), null, null,
                Sort.relevance, com.asp.search.domain.OutputSearch.SearchIn.all, false);
        var titleOnly = new Criteria("q", List.of(), List.of(), List.of(), null, null,
                Sort.relevance, com.asp.search.domain.OutputSearch.SearchIn.title, true);
        assertNotEquals(FacetCache.key("g", all, List.of(Facet.field)),
                FacetCache.key("g", realOnly, List.of(Facet.field)));
        assertNotEquals(FacetCache.key("g", all, List.of(Facet.field)),
                FacetCache.key("g", titleOnly, List.of(Facet.field)));
    }
}