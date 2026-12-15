package com.asp.output.infrastructure;

import com.asp.commons.web.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/** 按认证契约回查当前账号；缺省凭据按匿名纠错处理，无效凭据直接拒绝。 */
@Component
public class OutputIdentity {
    private final RestClient client;

    public OutputIdentity(@Value("${asp.auth.url:http://127.0.0.1:8081}") String authUrl) {
        this.client = RestClient.builder().baseUrl(authUrl).build();
    }

    public Optional<String> account(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            return Optional.empty();
        }
        if (!authorization.regionMatches(true, 0, "Bearer ", 0, 7) || authorization.length() <= 7) {
            throw new ApiException(401, "需要有效身份");
        }
        try {
            JsonNode response = client.get().uri("/api/v1/auth/me").header("Authorization", authorization)
                    .retrieve().body(JsonNode.class);
            if (response == null || response.path("code").asInt(-1) != 0
                    || !response.path("data").path("accountId").isTextual()) {
                throw new ApiException(503, "认证服务响应无效");
            }
            String accountId = response.path("data").path("accountId").textValue();
            if (!accountId.matches("[1-9][0-9]{0,19}")) {
                throw new ApiException(503, "认证服务响应无效");
            }
            return Optional.of(accountId);
        } catch (RestClientResponseException failure) {
            int status = switch (failure.getStatusCode().value()) {
                case 401, 403 -> 401;
                case 429 -> 429;
                default -> 503;
            };
            throw new ApiException(status, "身份校验未通过");
        } catch (RestClientException failure) {
            throw new ApiException(503, "认证服务不可用");
        }
    }
}