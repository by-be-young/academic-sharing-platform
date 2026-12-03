package com.asp.gateway.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.security.AuthorityClient;
import com.asp.commons.security.Caller;
import com.asp.commons.security.JwtTokens;
import com.asp.commons.security.Permission;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import java.net.http.HttpRequest;
import java.time.Clock;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.PathContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/** 网关集中清理客户端身份，由实时会话验证结果生成可信身份。 */
@Component
public class GatewayAuthorization {
    private static final PathPatternParser PARSER = new PathPatternParser();
    private static final PathPattern LOGIN = PARSER.parse("/api/v1/auth/login");
    private static final List<Policy> RESTRICTED = List.of(
            rule(Permission.COLLECTION, "/api/v1/admin/collection/**"),
            rule(Permission.CLAIM, "/api/v1/admin/claims/**", "/api/v1/admin/claim-appeals/**"),
            rule(Permission.GOVERNANCE, "/api/v1/admin/governance/**", "/api/v1/admin/audit"),
            rule(Permission.CONFIGURE, "/api/v1/admin/accounts/**"),
            rule(null, "/api/v1/auth/me", "/api/v1/claims/**",
                    "/api/v1/claim-evidence/**", "/api/v1/claim-appeals/**",
                    "/api/v1/scholars/{id}/completeness", "/api/v1/scholars/{id}/visibility",
                    "/api/v1/outputs/{id}/corrections"));
    private static final PathPattern SCHOLAR = PARSER.parse("/api/v1/scholars/**");
    private static final PathPattern AUTH = PARSER.parse("/api/v1/auth/**");
    private final AuthorityClient authority;
    private final String serviceKey;

    public GatewayAuthorization(GatewayRoutes routes, ObjectMapper json,
            @Value("${ASP_AUTH_JWT_PUBLIC_KEY:}") String publicKey,
            @Value("${ASP_AUTH_SERVICE_KEY:}") String serviceKey) {
        this.authority = new AuthorityClient(routes.auth(), new JwtTokens(json, Clock.systemUTC(), publicKey, ""), serviceKey);
        this.serviceKey = serviceKey;
    }

    void apply(HttpServletRequest incoming, HttpRequest.Builder upstream, PathContainer path) {
        if (LOGIN.matches(path)) {
            if (serviceKey.length() >= 32) {
                upstream.setHeader(AuthorityClient.SOURCE_HEADER, incoming.getRemoteAddr());
                upstream.setHeader(AuthorityClient.SERVICE_HEADER, serviceKey);
            }
            return;
        }
        String token = incoming.getHeader(HttpHeaders.AUTHORIZATION);
        Policy policy = RESTRICTED.stream().filter(rule -> rule.matches(path)).findFirst().orElse(null);
        String method = incoming.getMethod();
        boolean scholarWrite = SCHOLAR.matches(path) && !List.of("GET", "HEAD", "OPTIONS").contains(method);
        Caller caller;
        if (policy != null || scholarWrite) {
            caller = authority.require(token, TraceFilter.traceId(incoming), policy == null ? null : policy.permission(),
                    identity -> true);
        } else if (token != null && !AUTH.matches(path)) {
            caller = authority.resolve(token, TraceFilter.traceId(incoming));
        } else {
            return;
        }
        upstream.setHeader("X-User-Id", caller.accountId());
        upstream.setHeader("X-User-Roles", String.join(",", caller.roles()));
        upstream.setHeader("X-User-Permissions", caller.permissions().stream().map(Permission::code)
                .sorted().collect(Collectors.joining(",")));
        upstream.setHeader(AuthorityClient.SERVICE_HEADER, serviceKey);
    }

    private static Policy rule(Permission permission, String... patterns) {
        return new Policy(permission, java.util.Arrays.stream(patterns).map(PARSER::parse).toList());
    }

    private record Policy(Permission permission, List<PathPattern> paths) {
        boolean matches(PathContainer path) {
            return paths.stream().anyMatch(pattern -> pattern.matches(path));
        }
    }
}
