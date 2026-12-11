package com.asp.gateway.api;

import com.asp.commons.http.TraceFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.ServletRequestPathUtils;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 转发 API 请求，从可信路由配置取得上游地址。 */
@RestController
public class GatewayController {
    private static final Set<String> HOP_HEADERS = Set.of("connection", "keep-alive", "proxy-authenticate",
            "proxy-authorization", "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade",
            "http2-settings", "expect");
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    private final GatewayRoutes routes;
    private final GatewayAuthorization authorization;
    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT).version(HttpClient.Version.HTTP_1_1).build();

    public GatewayController(GatewayRoutes routes, GatewayAuthorization authorization) {
        this.routes = routes;
        this.authorization = authorization;
    }

    @RequestMapping("/api/v1/**")
    public void route(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var path = ServletRequestPathUtils.getParsedRequestPath(request).pathWithinApplication();
        URI origin = routes.target(path);
        if (origin == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String query = request.getQueryString();
        URI target = URI.create(origin + request.getRequestURI() + (query == null ? "" : "?" + query));
        var upstreamRequest = HttpRequest.newBuilder(target).timeout(REQUEST_TIMEOUT);
        copyRequestHeaders(request, upstreamRequest);
        upstreamRequest.setHeader(TraceFilter.HEADER, TraceFilter.traceId(request));
        authorization.apply(request, upstreamRequest, path);
        var upstream = exchange(upstreamRequest.method(request.getMethod(), requestBody(request)).build());
        try (InputStream upstreamBody = upstream.body()) {
            response.setStatus(upstream.statusCode());
            Set<String> omitted = excludedHeaders(upstream.headers().allValues(HttpHeaders.CONNECTION));
            upstream.headers().map().forEach((name, values) -> {
                if (!omitted.contains(name.toLowerCase(Locale.ROOT))) {
                    values.forEach(value -> response.addHeader(name, value));
                }
            });
            upstreamBody.transferTo(response.getOutputStream());
        }
    }

    private static HttpRequest.BodyPublisher requestBody(HttpServletRequest request) throws IOException {
        long length = request.getContentLengthLong();
        if (length <= 0 && request.getHeader(HttpHeaders.TRANSFER_ENCODING) == null) {
            return HttpRequest.BodyPublishers.noBody();
        }
        InputStream body = request.getInputStream();
        var stream = HttpRequest.BodyPublishers.ofInputStream(() -> body);
        return length > 0 ? HttpRequest.BodyPublishers.fromPublisher(stream, length) : stream;
    }

    private HttpResponse<InputStream> exchange(HttpRequest request) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException timeout) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, null, timeout);
        } catch (IOException unavailable) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, null, unavailable);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, null, interrupted);
        }
    }

    private static void copyRequestHeaders(HttpServletRequest request, HttpRequest.Builder upstream) {
        Set<String> omitted = excludedHeaders(Collections.list(request.getHeaders(HttpHeaders.CONNECTION)));
        omitted.addAll(Set.of("host", "content-length", "forwarded", "x-real-ip"));
        request.getHeaderNames().asIterator().forEachRemaining(name -> {
            String lower = name.toLowerCase(Locale.ROOT);
            // 外部身份头在进入业务服务前清理，后续认证环节可加入已验证身份。
            if (!omitted.contains(lower) && !lower.startsWith("x-user-") && !lower.startsWith("x-forwarded-")) {
                request.getHeaders(name).asIterator().forEachRemaining(value -> upstream.header(name, value));
            }
        });
    }

    private static Set<String> excludedHeaders(List<String> connectionValues) {
        Set<String> headers = new HashSet<>(HOP_HEADERS);
        headers.add(TraceFilter.HEADER.toLowerCase(Locale.ROOT));
        connectionValues.forEach(value -> Arrays.stream(value.split(","))
                .map(token -> token.strip().toLowerCase(Locale.ROOT))
                .forEach(headers::add));
        return headers;
    }
}
