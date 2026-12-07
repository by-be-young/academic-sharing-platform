package com.asp.search.web;

import com.asp.search.index.IndexAliasRegistry;
import com.asp.search.index.OutputIndex;
import com.asp.search.model.OutputSummary;
import com.asp.search.query.OutputSearchEngine;
import com.asp.search.query.SearchPage;
import com.asp.search.query.SearchQuery;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** 契约 search.openapi.yaml：/api/v1/search/outputs、/api/v1/search/scholars。 */
@RestController
@RequestMapping("/api/v1/search")
public class SearchController {

    private final OutputSearchEngine engine;

    public SearchController(OutputIndex index, IndexAliasRegistry aliases) {
        this.engine = new OutputSearchEngine(index, aliases);
    }

    @GetMapping("/outputs")
    public ResponseEntity<Map<String, Object>> searchOutputs(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> type,
            @RequestParam(required = false) List<String> field,
            @RequestParam(required = false) List<String> institutionId,
            @RequestParam(required = false) Integer yearFrom,
            @RequestParam(required = false) Integer yearTo,
            @RequestParam(required = false, defaultValue = "relevance") String sort,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size,
            @RequestParam(required = false) String cursor,
            @RequestParam(required = false) List<String> facets) {

        String traceId = "trace-" + UUID.randomUUID();
        try {
            SearchPage result = engine.search(new SearchQuery(q, type, field, institutionId,
                    yearFrom, yearTo, sort, page, size, cursor), facets == null ? Set.of() : Set.copyOf(facets));
            List<OutputSummary> items = result.items().stream().map(doc -> doc.toSummary()).toList();
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("items", items);
            data.put("total", result.total());
            data.put("page", result.page());
            data.put("size", result.size());
            data.put("nextCursor", result.nextCursor());
            data.put("effectiveSort", result.effectiveSort());
            data.put("facets", result.facets());
            return ResponseEntity.ok(envelope(0, "ok", data, traceId));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(envelope(40001, "参数不合法: " + e.getMessage(), null, traceId));
        }
    }

    @GetMapping("/scholars")
    public ResponseEntity<Map<String, Object>> searchScholars(
            @RequestParam(required = false) String q,
            @RequestParam(required = false, defaultValue = "1") int page,
            @RequestParam(required = false, defaultValue = "20") int size) {
        String traceId = "trace-" + UUID.randomUUID();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("items", List.of());
        data.put("total", 0);
        data.put("page", page);
        data.put("size", Math.min(size, 100));
        data.put("nextCursor", null);
        data.put("effectiveSort", "relevance");
        data.put("facets", Map.of());
        return ResponseEntity.ok(envelope(0, "ok", data, traceId));
    }

    private static Map<String, Object> envelope(int code, String message, Object data, String traceId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("data", data);
        body.put("traceId", traceId);
        return body;
    }
}
