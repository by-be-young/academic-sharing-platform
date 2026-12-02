package com.asp.commons.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/** 本地验签后向认证域查询实时会话、令牌版本和权限，网关不连接数据库。 */
public final class RemoteIdentityVerifier implements IdentityVerifier {
    private final JwtTokens tokens;
    private final String serviceToken;
    private final URI endpoint;
    private final ObjectMapper json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public RemoteIdentityVerifier(JwtTokens tokens, String serviceToken, String authUrl, ObjectMapper json) {
        if (serviceToken.length() < 32) throw new IllegalArgumentException("ASP_SERVICE_TOKEN requires at least 32 characters");
        this.tokens = tokens; this.serviceToken = serviceToken; this.json = json;
        endpoint = URI.create(authUrl).resolve("/internal/auth/verify");
    }
    @Override
    public Identity verify(String accessToken) {
        tokens.verify(accessToken);
        HttpRequest request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(3))
            .header("Authorization", "Bearer " + accessToken).header("X-ASP-Service-Token", serviceToken)
            .POST(HttpRequest.BodyPublishers.noBody()).build();
        try {
            HttpResponse<String> reply = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (reply.statusCode() == 401 || reply.statusCode() == 403) throw new AuthFailure(reply.statusCode(), "Session unavailable");
            if (reply.statusCode() != 200) throw new AuthFailure(503, "Authentication service unavailable");
            return json.readValue(reply.body(), Identity.class);
        } catch (IOException e) {
            throw new AuthFailure(503, "Authentication service unavailable");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AuthFailure(503, "Authentication service unavailable");
        }
    }
}
