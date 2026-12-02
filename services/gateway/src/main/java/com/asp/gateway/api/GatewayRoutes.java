package com.asp.gateway.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

/** 六份分域契约的转发边界。认领管理路由归 scholar-service。 */
@ConfigurationProperties("asp.routes")
public record GatewayRoutes(URI auth, URI scholar, URI search, URI output, URI admin, URI stats) {
    private static final PathPatternParser PATHS = new PathPatternParser();
    private static final List<Route> ROUTES = List.of(
            route(Domain.AUTH, "/api/v1/auth/**"),
            route(Domain.SCHOLAR, "/api/v1/ping", "/api/v1/scholars/**", "/api/v1/claims/**",
                    "/api/v1/claim-evidence/**", "/api/v1/claim-appeals/**", "/api/v1/admin/claims/**",
                    "/api/v1/admin/claim-appeals/**"),
            route(Domain.SEARCH, "/api/v1/search/**"),
            route(Domain.OUTPUT, "/api/v1/outputs/**"),
            route(Domain.ADMIN, "/api/v1/admin/collection/**", "/api/v1/admin/governance/**",
                    "/api/v1/admin/audit", "/api/v1/admin/accounts/**"),
            route(Domain.STATS, "/api/v1/stats/**"));

    public GatewayRoutes {
        auth = origin(auth);
        scholar = origin(scholar);
        search = origin(search);
        output = origin(output);
        admin = origin(admin);
        stats = origin(stats);
    }

    URI target(PathContainer path) {
        for (Route route : ROUTES) {
            if (route.patterns().stream().anyMatch(pattern -> pattern.matches(path))) {
                return switch (route.domain()) {
                    case AUTH -> auth;
                    case SCHOLAR -> scholar;
                    case SEARCH -> search;
                    case OUTPUT -> output;
                    case ADMIN -> admin;
                    case STATS -> stats;
                };
            }
        }
        return null;
    }

    private static URI origin(URI uri) {
        if (uri == null || !("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
                || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || !(uri.getRawPath().isEmpty() || "/".equals(uri.getRawPath()))) {
            throw new IllegalArgumentException("Gateway route URLs require an HTTP(S) origin");
        }
        return URI.create(uri.getScheme() + "://" + uri.getRawAuthority());
    }

    private static Route route(Domain domain, String... patterns) {
        return new Route(domain, Arrays.stream(patterns).map(PATHS::parse).toList());
    }

    private enum Domain { AUTH, SCHOLAR, SEARCH, OUTPUT, ADMIN, STATS }

    private record Route(Domain domain, List<PathPattern> patterns) {
    }
}
