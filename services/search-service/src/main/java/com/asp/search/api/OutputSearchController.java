package com.asp.search.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.search.application.SearchOutputs;
import com.asp.search.domain.OutputSearch.*;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** 按 OpenAPI 解析重复查询参数，并返回公共 HTTP 信封。 */
@RestController
class OutputSearchController {
    private static final Set<String> TYPES = Set.of("paper", "patent", "project", "award");
    private static final Logger LOG = LoggerFactory.getLogger(OutputSearchController.class);
    private final SearchOutputs search;

    OutputSearchController(SearchOutputs search) {
        this.search = search;
    }

    @GetMapping("/api/v1/search/outputs")
    Success outputs(@RequestParam MultiValueMap<String, String> parameters, HttpServletRequest http) {
        var traceId = TraceFilter.traceId(http);
        return new Success(0, "ok", search.execute(parse(parameters, traceId)), traceId);
    }

    /**
     * 学者检索按契约保留端点：本阶段检索域只覆盖成果，返回空结果并在响应中保留分页字段，
     * 不把未接入伪装成 404 或 501。
     */
    @GetMapping("/api/v1/search/scholars")
    Envelope scholars(@RequestParam MultiValueMap<String, String> parameters, HttpServletRequest http) {
        int page = Math.max(1, integer(parameters, "page", 1));
        int size = Math.min(Math.max(1, integer(parameters, "size", 20)), 100);
        var data = new java.util.LinkedHashMap<String, Object>();
        data.put("items", List.of());
        data.put("total", 0);
        data.put("page", page);
        data.put("size", size);
        data.put("nextCursor", null);
        data.put("effectiveSort", "relevance");
        data.put("facets", java.util.Map.of());
        return new Envelope(0, "ok", data, TraceFilter.traceId(http));
    }

    @ExceptionHandler(InvalidQuery.class)
    ResponseEntity<ApiResponse.Error> invalid(InvalidQuery failure, HttpServletRequest http) {
        return ResponseEntity.badRequest().body(new ApiResponse.Error(40001, failure.getMessage(),
                List.of(new ApiResponse.Detail(failure.field(), failure.reason())), TraceFilter.traceId(http)));
    }

    @ExceptionHandler(SearchOutputs.Unavailable.class)
    ResponseEntity<ApiResponse.Error> unavailable(SearchOutputs.Unavailable failure, HttpServletRequest http) {
        String traceId = TraceFilter.traceId(http);
        LOG.warn("traceId={} 成果检索依赖失败", traceId, failure);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiResponse.fromStatus(HttpStatus.SERVICE_UNAVAILABLE, traceId));
    }

    static Request parse(MultiValueMap<String, String> parameters, String traceId) {
        var q = parameters.getFirst("q");
        q = q == null ? "" : q.strip();
        var types = values(parameters, "type", TYPES::contains);
        var fields = values(parameters, "field", value -> !value.isBlank());
        var institutions = values(parameters, "institutionId", value -> value.matches("[A-Za-z0-9_-]{1,64}"));
        var from = integer(parameters, "yearFrom", null);
        var to = integer(parameters, "yearTo", null);
        if (from != null && to != null && from > to) {
            throw new InvalidQuery("yearTo", "year_to_before_year_from");
        }
        if (q.isEmpty() && types.isEmpty() && fields.isEmpty() && institutions.isEmpty() && from == null && to == null) {
            throw new InvalidQuery("q", "query_or_filter_required");
        }
        var sort = Sort.relevance;
        String requestedSort = parameters.getFirst("sort");
        if (requestedSort != null) {
            try {
                sort = Sort.valueOf(requestedSort);
            } catch (IllegalArgumentException invalid) {
                LOG.info("traceId={} 非法成果排序已回退为 relevance", traceId);
            }
        }
        var facetNames = values(parameters, "facets",
                value -> Set.of("type", "field", "institutionId", "year").contains(value));
        var page = integer(parameters, "page", 1);
        var size = integer(parameters, "size", 20);
        if (page < 1 || size < 1) {
            throw new InvalidQuery(page < 1 ? "page" : "size", "positive_integer_required");
        }
        if (size > 100) {
            LOG.info("traceId={} 成果检索 size 已截断为 100", traceId);
            size = 100;
        }
        String cursor = parameters.getFirst("cursor");
        if (cursor != null && parameters.containsKey("page")) {
            throw new InvalidQuery("cursor", "page_and_cursor_are_mutually_exclusive");
        }
        if ((long) page * size > 10_000) {
            throw new InvalidQuery("page", "use_cursor_beyond_page_window");
        }
        return new Request(new Criteria(q, types, fields, institutions, from, to, sort),
                facetNames.stream().map(Facet::valueOf).toList(), cursor == null ? page : null, size, cursor);
    }

    private static List<String> values(MultiValueMap<String, String> parameters, String field,
                                       Predicate<String> valid) {
        var values = parameters.getOrDefault(field, List.of());
        if (values.stream().anyMatch(valid.negate()) || values.stream().distinct().count() != values.size()) {
            throw new InvalidQuery(field, "invalid_or_duplicate_value");
        }
        return values.stream().sorted().toList();
    }

    private static Integer integer(MultiValueMap<String, String> parameters, String field, Integer fallback) {
        String value = parameters.getFirst(field);
        try {
            return value == null ? fallback : Integer.valueOf(value);
        } catch (NumberFormatException invalid) {
            throw new InvalidQuery(field, "integer_required");
        }
    }

    record Success(int code, String message, Result data, String traceId) {}

    record Envelope(int code, String message, Object data, String traceId) {}
}
