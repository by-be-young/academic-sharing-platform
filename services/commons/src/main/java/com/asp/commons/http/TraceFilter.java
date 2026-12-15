package com.asp.commons.http;

import com.asp.commons.web.HttpBaseline;
import jakarta.servlet.http.HttpServletRequest;

/**
 * 追踪标识的统一入口。
 *
 * <p>实际建立追踪的过滤器只有 {@link HttpBaseline} 一处；本类只保留读取方法，
 * 供各服务沿用既有调用点，避免装配两套 TraceFilter 造成响应头与日志重复。
 */
public final class TraceFilter {
    public static final String HEADER = HttpBaseline.TRACE_HEADER;

    private TraceFilter() {
    }

    public static String traceId(HttpServletRequest request) {
        return HttpBaseline.traceId(request);
    }
}