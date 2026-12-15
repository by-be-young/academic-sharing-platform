package com.asp.scholar.infrastructure;

import com.asp.scholar.application.ClaimData.Actor;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.domain.ClaimProblem;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import static com.asp.scholar.domain.ClaimProblem.require;

/** 每次受保护操作按认证契约回查当前权限与会话。 */
public final class AuthIdentity implements Identity {
    private final RestClient client;

    public AuthIdentity(RestClient client) {
        this.client = client;
    }

    @Override
    public Actor authenticate(String authorization) {
        require(authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                && authorization.length() > 7, 40101, "需要有效身份");
        try {
            JsonNode response = client.get().uri("/api/v1/auth/me").header("Authorization", authorization)
                    .retrieve().body(JsonNode.class);
            require(response != null && response.path("code").isIntegralNumber() && response.path("code").asInt() == 0,
                    50301, "认证服务响应无效");
            JsonNode data = response.path("data");
            JsonNode permissions = data.path("permissions");
            require(data.path("accountId").isTextual() && permissions.isArray(), 50301, "认证服务响应无效");
            long id = Long.parseLong(data.path("accountId").textValue());
            require(id > 0, 50301, "认证服务响应无效");
            boolean review = false;
            for (JsonNode permission : permissions) {
                require(permission.isTextual(), 50301, "认证服务响应无效");
                review |= "claim:review".equals(permission.textValue());
            }
            return new Actor(id, review);
        } catch (RestClientResponseException failure) {
            int code = switch (failure.getStatusCode().value()) {
                case 401 -> 40101;
                case 403 -> 40301;
                case 429 -> 42901;
                default -> 50301;
            };
            throw new ClaimProblem(code, "身份校验未通过");
        } catch (RestClientException | NumberFormatException failure) {
            throw new ClaimProblem(50301, "认证服务不可用");
        }
    }
}
