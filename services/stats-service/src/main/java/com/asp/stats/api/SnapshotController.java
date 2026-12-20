package com.asp.stats.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.ApiException;
import com.asp.stats.application.SnapshotQueries;
import com.asp.stats.domain.StatsView.Scope;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 基础统计发布卷读接口；统一返回 code/message/data/traceId 信封，不做跨服务写操作。 */
@RestController
@RequestMapping("/api/v1/stats")
public class SnapshotController {
    private final SnapshotQueries stats;

    public SnapshotController(SnapshotQueries stats) {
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

    @GetMapping("/trends")
    ApiResponse.Success<?> trends(@RequestParam(required = false) Integer yearFrom,
                                  @RequestParam(required = false) Integer yearTo,
                                  @RequestParam String field,
                                  @RequestParam(required = false) String institutionId,
                                  HttpServletRequest request) {
        return ok(stats.trends(new Scope(yearFrom, yearTo, field, institutionId)), request);
    }

    private static ApiResponse.Success<?> ok(Object data, HttpServletRequest request) {
        return ApiResponse.success(data, TraceFilter.traceId(request));
    }
}
