package com.asp.stats.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiResponse;
import com.asp.stats.application.StatsService;
import com.asp.stats.domain.StatsView.Scope;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 统计读接口；统一返回 code/message/data/traceId 信封，不做跨服务写操作。 */
@RestController
@RequestMapping("/api/v1/stats")
public class StatsController {
    private final StatsService stats;

    public StatsController(StatsService stats) {
        this.stats = stats;
    }

    @GetMapping("/overview")
    ApiResponse.Success<?> overview(@RequestParam(required = false) Integer yearFrom,
                                    @RequestParam(required = false) Integer yearTo,
                                    @RequestParam String field,
                                    @RequestParam(required = false) String institutionId,
                                    HttpServletRequest request) {
        return ok(stats.overview(new Scope(yearFrom, yearTo, field, institutionId)), request);
    }

    @GetMapping("/rankings")
    ApiResponse.Success<?> rankings(@RequestParam(required = false) Integer yearFrom,
                                    @RequestParam(required = false) Integer yearTo,
                                    @RequestParam String field,
                                    @RequestParam(required = false) String institutionId,
                                    @RequestParam(required = false) String type,
                                    @RequestParam(defaultValue = "1") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String snapshotId,
                                    HttpServletRequest request) {
        return ok(stats.rankings(new Scope(yearFrom, yearTo, field, institutionId), type, page, size,
                snapshotId), request);
    }

    @GetMapping("/network/{scholarId}")
    ApiResponse.Success<?> network(@PathVariable long scholarId,
                                   @RequestParam(required = false) Integer yearFrom,
                                   @RequestParam(required = false) Integer yearTo,
                                   @RequestParam(required = false) String field,
                                   @RequestParam(required = false) String institutionId,
                                   HttpServletRequest request) {
        return ok(stats.network(new Scope(yearFrom, yearTo, field, institutionId), scholarId), request);
    }

    @GetMapping("/trends")
    ApiResponse.Success<?> trends(@RequestParam(required = false) Integer yearFrom,
                                  @RequestParam(required = false) Integer yearTo,
                                  @RequestParam String field,
                                  @RequestParam(required = false) String institutionId,
                                  HttpServletRequest request) {
        return ok(stats.trends(new Scope(yearFrom, yearTo, field, institutionId)), request);
    }

    @GetMapping("/network/{scholarId}/path")
    ApiResponse.Success<?> path(@PathVariable long scholarId,
                                @RequestParam long targetScholarId,
                                @RequestParam(required = false) String field,
                                @RequestParam(required = false) String institutionId,
                                HttpServletRequest request) {
        return ok(stats.path(new Scope(null, null, field, institutionId), scholarId, targetScholarId),
                request);
    }

    @GetMapping("/network/{scholarId}/centrality")
    ApiResponse.Success<?> centrality(@PathVariable long scholarId,
                                      @RequestParam(required = false) String field,
                                      @RequestParam(required = false) String institutionId,
                                      HttpServletRequest request) {
        return ok(stats.centrality(new Scope(null, null, field, institutionId), scholarId), request);
    }

    @GetMapping("/fields/{fieldCode}/forecast")
    ApiResponse.Success<?> forecast(@PathVariable String fieldCode,
                                    @RequestParam(required = false) Integer yearFrom,
                                    @RequestParam(required = false) Integer yearTo,
                                    HttpServletRequest request) {
        return ok(stats.forecast(fieldCode, yearFrom, yearTo), request);
    }

    private static ApiResponse.Success<?> ok(Object data, HttpServletRequest request) {
        return ApiResponse.success(data, TraceFilter.traceId(request));
    }
}