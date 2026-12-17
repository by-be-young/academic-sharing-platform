package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiResponse;
import com.asp.scholar.application.ClaimData.Actor;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ScholarWriteService;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 门户维护写接口；每次请求按认证契约回查账号，客户端身份头不构成身份。 */
@RestController
@RequestMapping("/api/v1/scholars/{id}")
public class ScholarWriteController {
    private final ScholarWriteService service;
    private final Identity identity;

    public ScholarWriteController(ScholarWriteService service, Identity identity) {
        this.service = service;
        this.identity = identity;
    }

    @PatchMapping
    ResponseEntity<ApiResponse.Success<Receipt>> updatePortal(@PathVariable String id,
                                                              @RequestBody JsonNode body,
                                                              @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        long version = requiredLong(body, "version");
        List<String> fields = optionalStrings(body, "researchFields");
        var command = new PortalCommand(version, text(body, "name"), text(body, "orcid"), fields,
                body.has("name"), body.has("orcid"), body.has("researchFields"));
        return ok(service.updatePortal(id, account(request), command, key, trace(request)), request);
    }

    @PutMapping("/visibility")
    ResponseEntity<ApiResponse.Success<Receipt>> visibility(@PathVariable String id,
                                                            @RequestBody JsonNode body,
                                                            @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                            HttpServletRequest request) {
        requireKey(key);
        var command = new VisibilityCommand(requiredLong(body, "version"), text(body, "portalInformation"),
                text(body, "claimEvidence"));
        return ok(service.setVisibility(id, account(request), command, key, trace(request)), request);
    }

    @PostMapping("/outputs")
    ResponseEntity<ApiResponse.Success<Receipt>> createOutput(@PathVariable String id,
                                                              @RequestBody JsonNode body,
                                                              @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        var command = new OutputCreate(text(body, "type"), text(body, "title"), text(body, "abstract"),
                optionalStrings(body, "keywords"), date(body.get("relatedDate")),
                body.get("typeDetails"), optionalStrings(body, "sourceReferences"));
        var receipt = service.createOutput(id, account(request), command, key, trace(request));
        return ResponseEntity.created(URI.create("/api/v1/outputs/" + receipt.id()))
                .header("X-Trace-Id", trace(request))
                .body(ApiResponse.success(receipt, trace(request)));
    }

    @PatchMapping("/outputs/{outputId}")
    ResponseEntity<ApiResponse.Success<Receipt>> updateOutput(@PathVariable String id,
                                                              @PathVariable String outputId,
                                                              @RequestBody JsonNode body,
                                                              @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        if (body.has("relatedDate") && body.get("relatedDate").isNull()) {
            throw new ApiException(400, "relatedDate 不能为空");
        }
        if (body.has("typeDetails") && body.get("typeDetails").isNull()) {
            throw new ApiException(400, "typeDetails 不能为空");
        }
        var command = new OutputUpdate(requiredLong(body, "version"), text(body, "title"),
                body.has("relatedDate") ? date(body.get("relatedDate")) : null, text(body, "abstract"),
                body.has("abstract"), optionalStrings(body, "keywords"),
                body.has("typeDetails") ? body.get("typeDetails") : null,
                optionalStrings(body, "sourceReferences"));
        return ok(service.updateOutput(id, outputId, account(request), command, key, trace(request)), request);
    }

    @DeleteMapping("/outputs/{outputId}")
    ResponseEntity<ApiResponse.Success<Receipt>> unlink(@PathVariable String id, @PathVariable String outputId,
                                                        @RequestParam long version,
                                                        @RequestHeader(value = "Idempotency-Key", required = false) String key,
                                                        HttpServletRequest request) {
        requireKey(key);
        return ok(service.unlinkOutput(id, outputId, account(request), version, key, trace(request)), request);
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new ApiException(400, "缺少 Idempotency-Key");
        }
    }

    private static long requiredLong(JsonNode body, String field) {
        if (body == null || !body.has(field) || !body.get(field).isIntegralNumber()) {
            throw new ApiException(400, field + " 必填且必须为整数");
        }
        return body.get(field).asLong();
    }

    private static String text(JsonNode body, String field) {
        if (body == null || !body.has(field) || body.get(field).isNull()) {
            return null;
        }
        if (!body.get(field).isTextual()) {
            throw new ApiException(400, field + " 必须为字符串");
        }
        return body.get(field).asText();
    }

    /** 可选数组字段：缺省返回 null（不修改），显式 null 或非数组按契约拒绝。 */
    private static List<String> optionalStrings(JsonNode body, String field) {
        if (body == null || !body.has(field)) {
            return null;
        }
        JsonNode node = body.get(field);
        if (node == null || node.isNull() || !node.isArray()) {
            throw new ApiException(400, field + " 必须为数组");
        }
        return strings(node);
    }

    private static List<String> strings(JsonNode node) {
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (!item.isTextual()) {
                throw new ApiException(400, "数组元素必须为字符串");
            }
            values.add(item.asText());
        });
        return List.copyOf(values);
    }

    private static DateInput date(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isObject()) {
            throw new ApiException(400, "relatedDate 必须为对象");
        }
        if (!node.has("value") || !node.has("precision")) {
            throw new ApiException(400, "relatedDate 必须包含 value 与 precision");
        }
        return new DateInput(text(node, "value"), text(node, "precision"));
    }

    /** 认证服务每次回查当前账号与权限；失败按 HTTP 状态返回合同错误信封。 */
    private String account(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || authorization.isBlank()) {
            throw new ApiException(401, "需要登录");
        }
        try {
            Actor actor = identity.authenticate(authorization);
            return Long.toString(actor.id());
        } catch (ClaimProblem failure) {
            int status = failure.code() / 100;
            if (status != 401 && status != 403 && status != 429) {
                status = 503;
            }
            throw new ApiException(status, "身份校验未通过");
        }
    }

    private static String trace(HttpServletRequest request) {
        return TraceFilter.traceId(request);
    }

    private static ResponseEntity<ApiResponse.Success<Receipt>> ok(Receipt receipt, HttpServletRequest request) {
        return ResponseEntity.ok().header("X-Trace-Id", trace(request))
                .body(ApiResponse.success(receipt, trace(request)));
    }
}
