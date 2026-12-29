package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.application.SearchScholars.*;
import com.asp.search.domain.OutputSearch.Author;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 从已发布的公开档案读别名取卡片。仅有认领状态的作者投影没有姓名，不会命中。 */
@Component
class ElasticsearchScholarIndex implements Index {
    private final RestClient client;

    ElasticsearchScholarIndex(RestClient elasticsearchClient) {
        client = elasticsearchClient;
    }

    private static String escapeWildcard(String value) {
        return value.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?");
    }

    /** 同维度 terms 取并集，维度之间取交集。认领状态不参与打分和排序。 */
    public Page search(Query query) {
        var filters = new ArrayList<Object>();
        if (!query.fields().isEmpty()) filters.add(Map.of("terms", Map.of("field_codes", query.fields())));
        if (!query.institutions().isEmpty()) filters.add(Map.of("terms", Map.of("institution_id", query.institutions())));
        if (query.claimState() != null) filters.add(Map.of("term", Map.of("claim_status", query.claimState())));
        if (!query.includeMock()) {
            filters.add(Map.of("bool", Map.of("must_not", List.of(Map.of("term", Map.of("is_mock", true))))));
        }
        var match = Map.of("bool", Map.of(
                "should", List.of(
                        Map.of("wildcard", Map.of("name.raw",
                                Map.of("value", "*" + escapeWildcard(query.name()) + "*", "case_insensitive", true, "boost", 5))),
                        Map.of("match", Map.of("name", Map.of("query", query.name(), "operator", "and")))),
                "minimum_should_match", 1));
        var sort = query.sort().equals("name") ? Map.of("name.raw", "asc") : Map.of("_score", "desc");
        var aggregations = new java.util.HashMap<String, Object>();
        for (String facet : query.facets()) {
            var field = facet.equals("field") ? "field_codes" : "institution_id";
            aggregations.put(facet, Map.of("terms", Map.of("field", field, "size", 100)));
        }
        var body = Map.of("query", Map.of("bool", Map.of("must", match, "filter", filters)),
                "from", (query.page() - 1) * query.size(), "size", query.size(), "track_total_hits", true,
                "sort", List.of(sort, Map.of("scholar_id", "asc")), "aggs", aggregations,
                "_source", List.of("scholar_id", "name", "institution_name", "claim_status"));
        try {
            var result = client.post().uri("/asp_scholars/_search?allow_partial_search_results=false")
                    .body(body).retrieve().body(JsonNode.class);
            if (result == null || result.path("timed_out").asBoolean()) throw new Unavailable("学者检索未完成");
            var hits = result.required("hits");
            var items = new ArrayList<Author>();
            for (var hit : hits.required("hits")) {
                var source = hit.required("_source");
                var names = new ArrayList<String>();
                var institutions = source.path("institution_name");
                if (institutions.isTextual()) names.add(institutions.asText());
                else institutions.forEach(name -> names.add(name.asText()));
                String state = source.required("claim_status").asText();
                if (!List.of("claimed", "unclaimed").contains(state)) throw new Unavailable("学者状态未发布");
                items.add(new Author(source.required("scholar_id").asText(), source.required("name").asText(), names, state));
            }
            var facets = new ArrayList<Facet>();
            for (String name : query.facets()) {
                var buckets = new ArrayList<Bucket>();
                for (var row : result.required("aggregations").required(name).required("buckets")) {
                    buckets.add(new Bucket(row.required("key").asText(), row.required("doc_count").asLong()));
                }
                facets.add(new Facet(name, buckets));
            }
            return new Page(items, hits.required("total").required("value").asLong(), query.page(), query.size(), null, facets);
        } catch (RestClientException | IllegalArgumentException failure) {
            throw new Unavailable("学者索引不可用", failure);
        }
    }
}
