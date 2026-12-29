package com.asp.search.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.search.application.SearchOutputs;
import com.asp.search.application.SearchScholars;
import com.asp.search.application.SearchSuggestions;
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

    private final SearchScholars directory;
    private final SearchSuggestions suggestions;

    OutputSearchController(SearchOutputs search, SearchScholars directory, SearchSuggestions suggestions) {
        this.directory = directory;
        this.search = search;
        this.suggestions = suggestions;
    }

    @GetMapping("/api/v1/search/outputs")
    ResponseEntity<Success> outputs(@RequestParam MultiValueMap<String, String> parameters, HttpServletRequest http) {
        var traceId = TraceFilter.traceId(http);
        boolean anonymous = http.getHeader("Authorization") == null && http.getHeader("Cookie") == null;
        var page = search.execute(parse(parameters, traceId), anonymous);
        var response = ResponseEntity.ok();
        if (page.tag() != null) {
            // Spring MVC 按 If-None-Match 处理条件 GET，客户端必须重新验证，禁止共享缓存。
            response.eTag(page.tag()).header("Cache-Control", "private, no-cache")
                    .varyBy("Authorization", "Cookie", "Accept-Encoding");
        } else {
            response.header("Cache-Control", "no-store");
        }
        return response.body(new Success(0, "ok", page.result(), traceId));
    }

    /** 学者姓名必填，分面和排序使用学者契约的独立枚举。 */
    @GetMapping("/api/v1/search/scholars")
    Envelope scholars(@RequestParam MultiValueMap<String, String> parameters, HttpServletRequest http) {
        if (parameters.containsKey("cursor")) throw new InvalidQuery("cursor", "page_only");
        var query = new SearchScholars.Query(
                parameters.getFirst("q") == null ? "" : parameters.getFirst("q"),
                values(parameters, "institutionId", value -> value.matches("[A-Za-z0-9_-]{1,64}")),
                values(parameters, "field", value -> !value.isBlank()),
                parameters.getFirst("sort") == null ? "relevance" : parameters.getFirst("sort"),
                values(parameters, "facets", Set.of("field", "institutionId")::contains),
                integer(parameters, "page", 1), integer(parameters, "size", 20),
                bool(parameters, "includeMock", true), parameters.getFirst("claimState"));
        return new Envelope(0, "ok", directory.execute(query), TraceFilter.traceId(http));
    }

    @GetMapping("/api/v1/search/suggest")
    Envelope suggest(@RequestParam MultiValueMap<String, String> parameters, HttpServletRequest http) {
        return new Envelope(0, "ok", suggestions.execute(parseSuggest(parameters)), TraceFilter.traceId(http));
    }

    @ExceptionHandler(InvalidQuery.class)
    ResponseEntity<ApiResponse.Error> invalid(InvalidQuery failure, HttpServletRequest http) {
        return ResponseEntity.badRequest().body(new ApiResponse.Error(40001, failure.getMessage(),
                List.of(new ApiResponse.Detail(failure.field(), failure.reason())), TraceFilter.traceId(http)));
    }

    @ExceptionHandler(SearchSuggestions.InvalidQuery.class)
    ResponseEntity<ApiResponse.Error> invalidSuggestion(SearchSuggestions.InvalidQuery failure,
                                                         HttpServletRequest http) {
        return ResponseEntity.badRequest().body(new ApiResponse.Error(40001, failure.getMessage(),
                List.of(new ApiResponse.Detail(failure.field(), failure.reason())), TraceFilter.traceId(http)));
    }

    @ExceptionHandler(SearchOutputs.Unavailable.class)
    ResponseEntity<ApiResponse.Error> unavailable(SearchOutputs.Unavailable failure, HttpServletRequest http) {
        String traceId = TraceFilter.traceId(http);
        LOG.warn("traceId={} 检索依赖失败", traceId, failure);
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
        var searchIn = SearchIn.all;
        String requestedSearchIn = parameters.getFirst("searchIn");
        if (requestedSearchIn != null) {
            try {
                searchIn = SearchIn.valueOf(requestedSearchIn);
            } catch (IllegalArgumentException invalid) {
                LOG.info("traceId={} 非法检索范围已回退为 all", traceId);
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
        // 线性页码在索引 max_result_window（2,000,000 条）内均可直接访问；深分页游标仍作为可选入口保留。
        if ((long) (page - 1) * size + size > 2_000_000) {
            throw new InvalidQuery("page", "page_out_of_window");
        }
        var includeMock = bool(parameters, "includeMock", true);
        return new Request(new Criteria(q, types, fields, institutions, from, to, sort, searchIn, includeMock),
                facetNames.stream().map(Facet::valueOf).toList(), cursor == null ? page : null, size, cursor);
    }

    static SearchSuggestions.Query parseSuggest(MultiValueMap<String, String> parameters) {
        var prefixes = parameters.getOrDefault("prefix", List.of());
        if (prefixes.size() != 1 || prefixes.getFirst().isBlank()) {
            throw new SearchSuggestions.InvalidQuery("prefix", "required");
        }
        int limit = integer(parameters, "limit", 10);
        if (limit < 1) {
            throw new SearchSuggestions.InvalidQuery("limit", "positive_integer_required");
        }
        return new SearchSuggestions.Query(prefixes.getFirst(), Math.min(limit, 20),
                bool(parameters, "includeMock", true));
    }

    /** 解析布尔开关；缺省使用回退值，非法值返回 400 避免静默改变结果范围。 */
    private static boolean bool(MultiValueMap<String, String> parameters, String field, boolean fallback) {
        String value = parameters.getFirst(field);
        if (value == null || value.isBlank()) return fallback;
        if ("true".equalsIgnoreCase(value) || "1".equals(value)) return true;
        if ("false".equalsIgnoreCase(value) || "0".equals(value)) return false;
        throw new InvalidQuery(field, "boolean_required");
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
