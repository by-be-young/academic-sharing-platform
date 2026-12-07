package com.asp.admin.infrastructure;

import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestClientException;
import java.util.HashSet;
import static com.asp.admin.domain.AdminProblem.require;

/** 每次受保护请求回查 getCurrentUser，不信任外部身份头；撤权与会话撤销立即生效。 */
public final class IdentityClient {
    private final RestClient client;
    public IdentityClient(RestClient client) { this.client = client; }
    public Actor authenticate(String authorization) {
        require(authorization != null && authorization.startsWith("Bearer ") && authorization.length() > 7, 40101, "需要有效身份");
        try {
            JsonNode response = client.get().uri("/api/v1/auth/me").header("Authorization", authorization).retrieve().body(JsonNode.class);
            require(response != null && response.path("code").asInt(-1) == 0 && response.path("data").path("accountId").isTextual()
                    && response.path("data").path("permissions").isArray(), 50301, "身份响应无效");
            var permissions = new HashSet<Permission>();
            for (var p : response.path("data").path("permissions")) {
                try { permissions.add(Permission.parse(p.asText())); }
                catch (AdminProblem e) { throw new AdminProblem(50301, "身份权限响应无效"); }
            }
            return new Actor(response.path("data").path("accountId").asText(), permissions);
        } catch (RestClientResponseException e) {
            throw new AdminProblem(e.getStatusCode().value() == 401 ? 40101 : e.getStatusCode().value() == 403 ? 40301 : 50301, "身份校验未通过");
        } catch (RestClientException e) { throw new AdminProblem(50301, "认证服务不可用"); }
    }
}
