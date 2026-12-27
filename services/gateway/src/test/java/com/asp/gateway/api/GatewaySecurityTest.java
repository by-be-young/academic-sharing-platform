package com.asp.gateway.api;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.asp.commons.security.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 使用真实 HTTP 下游验证伪造头剥离、可信头注入及管理路径拒绝。 */
class GatewaySecurityTest {
    @Test void stripsForgedIdentityHeadersAndInjectsVerifiedIdentity() throws Exception {
        AtomicReference<String> account = new AtomicReference<>(), legacy = new AtomicReference<>(),
            secret = new AtomicReference<>(), csrf = new AtomicReference<>();
        HttpServer downstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        downstream.createContext("/", exchange -> {
            account.set(exchange.getRequestHeaders().getFirst("X-ASP-Account-Id"));
            legacy.set(exchange.getRequestHeaders().getFirst("X-User-Id"));
            secret.set(exchange.getRequestHeaders().getFirst("X-ASP-Service-Token"));
            csrf.set(exchange.getRequestHeaders().getFirst("X-CSRF-Token"));
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        downstream.start();
        try {
            String url = "http://127.0.0.1:" + downstream.getAddress().getPort();
            ObjectMapper json = new ObjectMapper();
            var identity = new Identity("actual-account", "synthetic", Set.of("claim:review"), null);
            var controller = new ApiGateway(json, url, url, url, url, url, url, "synthetic-service-secret");
            var mvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultRequest(get("/").requestAttr("com.asp.commons.web.HttpBaseline.trace", "test-trace"))
                .addFilters(new IdentityFilter(token -> identity, json)).build();
            mvc.perform(get("/api/v1/admin/claims").header("Authorization", "Bearer synthetic")
                .header("X-ASP-Account-Id", "forged-admin").header("X-User-Id", "forged")
                .header("X-ASP-Service-Token", "forged").header("X-CSRF-Token", "synthetic-csrf"))
                .andExpect(status().isOk());
            assertEquals("actual-account", account.get());
            assertNull(legacy.get());
            assertEquals("synthetic-service-secret", secret.get());
            assertEquals("synthetic-csrf", csrf.get());
            mvc.perform(get("/api/v1/admin/collection/tasks").header("Authorization", "Bearer synthetic"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value(40301));
        } finally { downstream.stop(0); }
    }

    @Test void forwardsSnapshotPaginationHeaders() throws Exception {
        HttpServer downstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        downstream.createContext("/", exchange -> {
            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.getResponseHeaders().set("X-Snapshot-Id", "pit-1");
            exchange.getResponseHeaders().set("X-Page", "2");
            exchange.getResponseHeaders().set("X-Page-Size", "10");
            exchange.getResponseHeaders().set("X-Total-Count", "3");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        downstream.start();
        try {
            String url = "http://127.0.0.1:" + downstream.getAddress().getPort();
            ObjectMapper json = new ObjectMapper();
            var controller = new ApiGateway(json, url, url, url, url, url, url, "synthetic-service-secret");
            var mvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultRequest(get("/").requestAttr("com.asp.commons.web.HttpBaseline.trace", "test-trace"))
                .addFilters(new IdentityFilter(token -> null, json)).build();
            mvc.perform(get("/api/v1/scholars/1/coauthors"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Snapshot-Id", "pit-1"))
                .andExpect(header().string("X-Page", "2"))
                .andExpect(header().string("X-Page-Size", "10"))
                .andExpect(header().string("X-Total-Count", "3"));
        } finally { downstream.stop(0); }
    }

    @Test void anonymousRegistrationReachesAuthServiceWithoutBearer() throws Exception {
        HttpServer downstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        downstream.createContext("/api/v1/auth/register", exchange -> {
            byte[] body = "{\"code\":0,\"message\":\"ok\"}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(201, body.length);
            exchange.getResponseBody().write(body); exchange.close();
        });
        downstream.start();
        try {
            String url = "http://127.0.0.1:" + downstream.getAddress().getPort();
            ObjectMapper json = new ObjectMapper();
            var controller = new ApiGateway(json, url, url, url, url, url, url, "synthetic-service-secret");
            var mvc = MockMvcBuilders.standaloneSetup(controller)
                .defaultRequest(post("/api/v1/auth/register")
                    .requestAttr("com.asp.commons.web.HttpBaseline.trace", "test-trace"))
                .addFilters(new IdentityFilter(token -> {
                    throw new AssertionError("anonymous registration must not verify a bearer token");
                }, json)).build();
            mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"newsample\",\"password\":\"synthetic-register-pass\"}"))
                .andExpect(status().isCreated());
        } finally { downstream.stop(0); }
    }

    @Test void noBearerAndUnavailableAuthFailClosed() throws Exception {
        String url = "http://127.0.0.1:1";
        ObjectMapper json = new ObjectMapper();
        var controller = new ApiGateway(json, url, url, url, url, url, url, "synthetic-service-secret");
        var mvc = MockMvcBuilders.standaloneSetup(controller)
            .defaultRequest(get("/").requestAttr("com.asp.commons.web.HttpBaseline.trace", "test-trace"))
            .addFilters(new IdentityFilter(
            token -> { throw new AuthFailure(503, "Authentication service unavailable"); }, json)).build();
        mvc.perform(get("/api/v1/auth/me").header("X-User-Id", "forged"))
            .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer synthetic"))
            .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/v1/unknown"))
            .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/ping"))
            .andExpect(status().isBadGateway());
    }
}
