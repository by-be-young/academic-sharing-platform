package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.application.SearchSuggestions;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 从公开成果和学者读别名生成联想，不读取业务库或私有档案。 */
@Component
class ElasticsearchSuggestionIndex implements SearchSuggestions.Index {
    private final RestClient client;

    ElasticsearchSuggestionIndex(RestClient elasticsearchClient) {
        client = elasticsearchClient;
    }

    @Override
    public List<SearchSuggestions.Suggestion> search(SearchSuggestions.Query query) {
        try {
            var suggestions = new LinkedHashMap<String, SearchSuggestions.Suggestion>();
            for (JsonNode hit : searchOutputs(query)) {
                JsonNode source = hit.path("_source");
                String id = source.path("output_id").asText("");
                String text = source.path("title").asText("");
                if (!id.isBlank() && !text.isBlank()) {
                    suggestions.putIfAbsent("output:" + id,
                            new SearchSuggestions.Suggestion(text, "output", id));
                }
            }
            for (JsonNode hit : searchScholars(query)) {
                JsonNode source = hit.path("_source");
                String id = source.path("scholar_id").asText("");
                String text = source.path("name").asText("");
                if (!id.isBlank() && !text.isBlank()) {
                    suggestions.putIfAbsent("scholar:" + id,
                            new SearchSuggestions.Suggestion(text, "scholar", id));
                }
            }
            return suggestions.values().stream().limit(query.limit()).toList();
        } catch (RestClientException | IllegalArgumentException failure) {
            throw new Unavailable("联想索引不可用", failure);
        }
    }

    private JsonNode searchOutputs(SearchSuggestions.Query query) {
        var should = List.of(
                Map.of("match_phrase_prefix", Map.of("title", Map.of("query", query.prefix()))),
                Map.of("match_phrase_prefix", Map.of("author_names_text", Map.of("query", query.prefix()))),
                Map.of("prefix", Map.of("title.raw", Map.of("value", query.prefix(), "case_insensitive", true))));
        var filter = new java.util.ArrayList<Object>(List.of(Map.of("term", Map.of("is_deleted", false))));
        if (!query.includeMock()) filter.add(Map.of("term", Map.of("is_mock", false)));
        var body = Map.of("query", Map.of("bool", Map.of("should", should,
                        "minimum_should_match", 1, "filter", filter,
                        "must_not", List.of(Map.of("exists", Map.of("field", "merged_into"))))),
                "size", query.limit(), "track_total_hits", false,
                "sort", List.of(Map.of("_score", "desc"), Map.of("output_id", "asc")),
                "_source", List.of("output_id", "title"));
        return search("/asp_outputs/_search?allow_partial_search_results=false", body);
    }

    private JsonNode searchScholars(SearchSuggestions.Query query) {
        var should = List.of(
                Map.of("match_phrase_prefix", Map.of("name", Map.of("query", query.prefix()))),
                Map.of("match_phrase_prefix", Map.of("name_pinyin", Map.of("query", query.prefix()))),
                Map.of("prefix", Map.of("name.raw", Map.of("value", query.prefix(), "case_insensitive", true))));
        var bool = new LinkedHashMap<String, Object>();
        bool.put("should", should);
        bool.put("minimum_should_match", 1);
        if (!query.includeMock()) {
            bool.put("must_not", List.of(Map.of("term", Map.of("is_mock", true))));
        }
        var body = Map.of("query", Map.of("bool", bool),
                "size", query.limit(), "track_total_hits", false,
                "sort", List.of(Map.of("_score", "desc"), Map.of("scholar_id", "asc")),
                "_source", List.of("scholar_id", "name"));
        return search("/asp_scholars/_search?allow_partial_search_results=false", body);
    }

    private JsonNode search(String path, Map<String, Object> body) {
        var response = client.post().uri(path).body(body).retrieve().body(JsonNode.class);
        if (response == null || response.path("timed_out").asBoolean()
                || response.path("_shards").path("failed").asInt() > 0) {
            throw new Unavailable("联想索引查询未完成");
        }
        JsonNode hits = response.path("hits").path("hits");
        if (!hits.isArray()) {
            throw new Unavailable("联想索引响应不完整");
        }
        return hits;
    }
}
