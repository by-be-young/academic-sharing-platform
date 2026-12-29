package com.asp.gateway.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import com.asp.commons.security.Identity;
import com.asp.commons.security.IdentityFilter;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 按固定路由转发 API，只传递允许的业务头，客户端身份头不进入下游。 */
@RestController
public class ApiGateway {
    private static final List<String> REQUEST_HEADERS = List.of(
        "Accept", "Content-Type", "Authorization", "Cookie", "Idempotency-Key",
        "If-Match", "If-None-Match", "Origin", "Range", "X-CSRF-Token");
    private static final Set<String> RESPONSE_HEADERS = Set.of(
        "content-type", "content-disposition", "cache-control", "set-cookie", "location",
        "etag", "retry-after", "www-authenticate", "vary", "content-range", "accept-ranges",
        "x-snapshot-id", "x-page", "x-page-size", "x-total-count");

    private final HttpClient client = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_1_1)
        .connectTimeout(Duration.ofSeconds(2)).build();
    private final ObjectMapper json;
    private final Map<String, String> routes;
    private final String serviceToken;

    public ApiGateway(ObjectMapper json,
                      @Value("${asp.routes.auth}") String auth,
                      @Value("${asp.routes.scholar}") String scholar,
                      @Value("${asp.routes.search}") String search,
                      @Value("${asp.routes.output}") String output,
                      @Value("${asp.routes.admin}") String admin,
                      @Value("${asp.routes.stats}") String stats,
                      @Value("${ASP_SERVICE_TOKEN}") String serviceToken) {
        this.json = json;
        this.serviceToken = serviceToken;
        routes = Map.ofEntries(
            Map.entry("ping", scholar), Map.entry("scholars", scholar),
            Map.entry("claims", scholar), Map.entry("claim-appeals", scholar),
            Map.entry("claim-evidence", scholar), Map.entry("admin/claims", scholar),
            Map.entry("admin/claim-appeals", scholar), Map.entry("admin", admin),
            Map.entry("auth", auth), Map.entry("search", search),
            Map.entry("outputs", output), Map.entry("stats", stats));
    }

    /**
     * 部署入口 Nginx 用 $remote_addr 覆盖 X-Real-IP，网关据此向认证服务传递真实客户端地址，
     * 避免所有公网请求共用 Nginx 容器地址而被同一来源限流连坐；非 IP 字面量或缺失时回退对端地址。
     */
    static String clientAddress(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Real-IP");
        if (forwarded != null) {
            forwarded = forwarded.trim();
            if (forwarded.length() >= 2 && forwarded.length() <= 45
                && forwarded.matches("[0-9A-Fa-f:.]+")
                && (forwarded.contains(".") || forwarded.contains(":"))) {
                return forwarded;
            }
        }
        return request.getRemoteAddr();
    }

    @RequestMapping("/api/v1/**")
    void proxy(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getRequestURI();
        String suffix = path.startsWith("/api/v1/") ? path.substring("/api/v1/".length()) : "";
        String base = routes.entrySet().stream()
            .filter(entry -> suffix.equals(entry.getKey()) || suffix.startsWith(entry.getKey() + "/"))
            .max(Map.Entry.comparingByKey(java.util.Comparator.comparingInt(String::length)))
            .map(Map.Entry::getValue).orElse(null);
        if (base == null) {
            fail(request, response, 404, "Route not found");
            return;
        }
        String query = request.getQueryString();
        HttpRequest.Builder outbound = HttpRequest.newBuilder(
            URI.create(base + path + (query == null ? "" : "?" + query)))
            .timeout(Duration.ofSeconds(10))
            .header(HttpBaseline.TRACE_HEADER, HttpBaseline.traceId(request));
        for (String header : REQUEST_HEADERS) {
            request.getHeaders(header).asIterator().forEachRemaining(value -> outbound.header(header, value));
        }
        outbound.header("X-ASP-Service-Token", serviceToken);
        outbound.header("X-ASP-Client-IP", clientAddress(request));
        Identity identity = (Identity) request.getAttribute(IdentityFilter.IDENTITY);
        if (identity != null) {
            outbound.header("X-ASP-Account-Id", identity.accountId());
            outbound.header("X-ASP-Permissions", String.join(",", identity.permissions()));
        }
        InputStream body = request.getInputStream();
        HttpRequest.BodyPublisher publisher = request.getContentLengthLong() > 0
            || request.getHeader("Transfer-Encoding") != null
            ? HttpRequest.BodyPublishers.ofInputStream(() -> body)
            : HttpRequest.BodyPublishers.noBody();
        outbound.method(request.getMethod(), publisher);

        HttpResponse<InputStream> upstream;
        try {
            upstream = client.send(outbound.build(), HttpResponse.BodyHandlers.ofInputStream());
        } catch (HttpTimeoutException e) {
            fail(request, response, 504, "Upstream timeout");
            return;
        } catch (IOException e) {
            fail(request, response, 502, "Upstream unavailable");
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            fail(request, response, 503, "Gateway unavailable");
            return;
        }
        response.setStatus(upstream.statusCode());
        upstream.headers().map().forEach((name, values) -> {
            if (RESPONSE_HEADERS.contains(name)) {
                values.forEach(value -> response.addHeader(name, value));
            }
        });
        try (InputStream reply = upstream.body()) {
            reply.transferTo(response.getOutputStream());
        }
    }

    private void fail(HttpServletRequest request, HttpServletResponse response,
                      int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        json.writeValue(response.getOutputStream(), ApiResponse.error(status, message, HttpBaseline.traceId(request)));
    }
}
