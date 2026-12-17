package com.asp.stats.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.ApiException;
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
    ApiResponse.Success<?> network(@PathVariable String scholarId,
                                   @RequestParam(required = false) Integer yearFrom,
                                   @RequestParam(required = false) Integer yearTo,
                                   @RequestParam String field,
                                   @RequestParam(required = false) String institutionId,
                                   @RequestParam(required = false) String snapshotId,
                                   HttpServletRequest request) {
        requireId(scholarId);
        requireId(institutionId);
        requireId(snapshotId);
        return ok(stats.network(new Scope(yearFrom, yearTo, field, institutionId), scholarId, snapshotId), request);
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
    ApiResponse.Success<?> path(@PathVariable String scholarId,
                                @RequestParam String targetScholarId,
                                @RequestParam(required = false) String field,
                                @RequestParam(required = false) String institutionId,
                                @RequestParam(required = false) String snapshotId,
                                HttpServletRequest request) {
        requireId(scholarId);
        requireId(targetScholarId);
        requireId(institutionId);
        requireId(snapshotId);
        return ok(stats.path(new Scope(null, null, field, institutionId), scholarId, targetScholarId, snapshotId),
                request);
    }

    @GetMapping("/network/{scholarId}/centrality")
    ApiResponse.Success<?> centrality(@PathVariable String scholarId,
                                      @RequestParam(required = false) String field,
                                      @RequestParam(required = false) String institutionId,
                                      @RequestParam(required = false) String snapshotId,
                                      HttpServletRequest request) {
        requireId(scholarId);
        requireId(institutionId);
        requireId(snapshotId);
        return ok(stats.centrality(new Scope(null, null, field, institutionId), scholarId, snapshotId), request);
    }

    @GetMapping("/fields/{fieldCode}/forecast")
    ApiResponse.Success<?> forecast(@PathVariable String fieldCode,
                                    @RequestParam(required = false) Integer yearFrom,
                                    @RequestParam(required = false) Integer yearTo,
                                    @RequestParam(required = false) String snapshotId,
                                    HttpServletRequest request) {
        requireId(fieldCode);
        requireId(snapshotId);
        if ((yearFrom != null && (yearFrom < 1 || yearFrom > 9999))
                || (yearTo != null && (yearTo < 1 || yearTo > 9999))) {
            throw new ApiException(400, "预测年份必须在 1 至 9999 之间");
        }
        return ok(stats.forecast(fieldCode, yearFrom, yearTo, snapshotId), request);
    }

    /** 公共 Id 是最多64字符的字符串，不能在HTTP绑定时强制转成数据库数值。 */
    private static void requireId(String id) {
        if (id != null && !id.matches("[A-Za-z0-9_-]{1,64}")) {
            throw new ApiException(400, "标识符格式不符合契约");
        }
    }

    private static ApiResponse.Success<?> ok(Object data, HttpServletRequest request) {
        return ApiResponse.success(data, TraceFilter.traceId(request));
    }
}
