package com.asp.commons.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.web.servlet.error.ErrorController;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;

/** 建立请求追踪，并统一框架错误响应。 */
@Configuration(proxyBeanMethods = false)
@Import(HttpBaseline.ApiErrors.class)
public class HttpBaseline {
    public static final String TRACE_HEADER = "X-Trace-Id";
    private static final String TRACE_ATTRIBUTE = HttpBaseline.class.getName() + ".trace";
    private static final Pattern TRACE_FORMAT = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,63}");

    public static String traceId(HttpServletRequest request) {
        return (String) request.getAttribute(TRACE_ATTRIBUTE);
    }

    /** 供 MVC 切片测试装配的过滤器实例；生产环境仍由容器注册同一实现。 */
    public static jakarta.servlet.Filter filter() {
        return new TraceFilter();
    }

    @Bean
    TraceFilter traceFilter() {
        return new TraceFilter();
    }

    @Order(Ordered.HIGHEST_PRECEDENCE)
    static class TraceFilter extends OncePerRequestFilter {
        private static final Logger LOG = LoggerFactory.getLogger(TraceFilter.class);

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                        FilterChain chain) throws ServletException, IOException {
            String trace = request.getHeader(TRACE_HEADER);
            if (trace == null || !TRACE_FORMAT.matcher(trace).matches()) {
                trace = UUID.randomUUID().toString();
            }
            request.setAttribute(TRACE_ATTRIBUTE, trace);
            response.setHeader(TRACE_HEADER, trace);
            try (var context = MDC.putCloseable("traceId", trace)) {
                chain.doFilter(request, response);
            } finally {
                // 查询串、头和请求体均不记录。
                LOG.info("http traceId={} status={}", trace, response.getStatus());
            }
        }
    }

    /** 仅向调用方暴露 HTTP 状态描述。 */
    @RestController
    static class ApiErrors implements ErrorController {
        @RequestMapping("/error")
        ResponseEntity<ApiResponse.Error> handle(HttpServletRequest request) {
            Object rawStatus = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
            int status = rawStatus instanceof Integer value ? value : 404;
            HttpStatus known = HttpStatus.resolve(status);
            String message = known == null ? "Request failed" : known.getReasonPhrase();
            return ResponseEntity.status(status).contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(ApiResponse.error(status, message, traceId(request)));
        }
    }
}
