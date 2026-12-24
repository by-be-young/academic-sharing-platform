package com.asp.scholar.api;

import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.scholar.application.ScholarWriteService;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 门户维护写接口；登录身份由统一过滤器重新校验，客户端头不构成身份。 */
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
                                                              @RequestHeader("Idempotency-Key") String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        fields(body, "version", "name", "orcid", "researchFields");
        long version = requiredLong(body, "version");
        List<String> fields = body.has("researchFields") ? strings(body.get("researchFields")) : null;
        var command = new PortalCommand(version, text(body, "name"), text(body, "orcid"), fields,
                body.has("name"), body.has("orcid"), body.has("researchFields"));
        return ok(service.updatePortal(id, account(request), command, key, trace(request)), request);
    }

    @PutMapping("/visibility")
    ResponseEntity<ApiResponse.Success<Receipt>> visibility(@PathVariable String id,
                                                            @RequestBody JsonNode body,
                                                            @RequestHeader("Idempotency-Key") String key,
                                                            HttpServletRequest request) {
        requireKey(key);
        fields(body, "version", "portalInformation", "claimEvidence");
        var command = new VisibilityCommand(requiredLong(body, "version"), text(body, "portalInformation"),
                text(body, "claimEvidence"));
        return ok(service.setVisibility(id, account(request), command, key, trace(request)), request);
    }

    @PostMapping("/outputs")
    ResponseEntity<ApiResponse.Success<Receipt>> createOutput(@PathVariable String id,
                                                              @RequestBody JsonNode body,
                                                              @RequestHeader("Idempotency-Key") String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        fields(body, "type", "title", "abstract", "keywords", "relatedDate", "typeDetails", "sourceReferences");
        var command = new OutputCreate(text(body, "type"), text(body, "title"), text(body, "abstract"),
                body.has("keywords") ? strings(body.get("keywords")) : null, date(body.get("relatedDate")),
                body.get("typeDetails"), strings(body.get("sourceReferences")));
        var receipt = service.createOutput(id, account(request), command, key, trace(request));
        return ResponseEntity.created(URI.create("/api/v1/outputs/" + receipt.id()))
                .header("X-Trace-Id", trace(request))
                .body(ApiResponse.success(receipt, trace(request)));
    }

    @PatchMapping("/outputs/{outputId}")
    ResponseEntity<ApiResponse.Success<Receipt>> updateOutput(@PathVariable String id,
                                                              @PathVariable String outputId,
                                                              @RequestBody JsonNode body,
                                                              @RequestHeader("Idempotency-Key") String key,
                                                              HttpServletRequest request) {
        requireKey(key);
        fields(body, "version", "title", "abstract", "keywords", "relatedDate", "typeDetails", "sourceReferences");
        var command = new OutputUpdate(requiredLong(body, "version"), text(body, "title"),
                body.has("relatedDate") ? date(body.get("relatedDate")) : null, text(body, "abstract"),
                body.has("keywords") ? strings(body.get("keywords")) : null,
                body.has("typeDetails") ? body.get("typeDetails") : null,
                body.has("sourceReferences") ? strings(body.get("sourceReferences")) : null, body.has("abstract"));
        return ok(service.updateOutput(id, outputId, account(request), command, key, trace(request)), request);
    }

    @DeleteMapping("/outputs/{outputId}")
    ResponseEntity<ApiResponse.Success<Receipt>> unlink(@PathVariable String id, @PathVariable String outputId,
                                                        @RequestParam long version,
                                                        @RequestHeader("Idempotency-Key") String key,
                                                        HttpServletRequest request) {
        requireKey(key);
        return ok(service.unlinkOutput(id, outputId, account(request), version, key, trace(request)), request);
    }

    private static void fields(JsonNode body, String... allowed) {
        if (body == null || !body.isObject()) throw new ApiException(400, "请求体必须为对象");
        var names = java.util.Set.of(allowed);
        body.fieldNames().forEachRemaining(field -> {
            if (!names.contains(field)) throw new ApiException(400, "未知字段：" + field);
        });
        for (String field : allowed) {
            if (body.has(field) && body.get(field).isNull()
                    && !field.equals("orcid") && !field.equals("abstract")) {
                throw new ApiException(400, field + " 不能为 null");
            }
        }
    }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) {
            throw new ApiException(400, "缺少 Idempotency-Key");
        }
    }

    private static long requiredLong(JsonNode body, String field) {
        if (body == null || !body.has(field) || (!body.get(field).isIntegralNumber() || !body.get(field).canConvertToLong())) {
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
        return body.get(field).textValue();
    }

    private static List<String> strings(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isArray()) {
            throw new ApiException(400, "字段必须为数组");
        }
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
        if (!node.isObject() || !node.has("value") || !node.hasNonNull("precision")) {
            throw new ApiException(400, "日期必须包含 value 与 precision");
        }
        return new DateInput(text(node, "value"), text(node, "precision"));
    }

    private String account(HttpServletRequest request) {
        return Long.toString(identity.authenticate(request.getHeader("Authorization")).id());
    }

    private static String trace(HttpServletRequest request) {
        return TraceFilter.traceId(request);
    }

    private static ResponseEntity<ApiResponse.Success<Receipt>> ok(Receipt receipt, HttpServletRequest request) {
        return ResponseEntity.ok().header("X-Trace-Id", trace(request))
                .body(ApiResponse.success(receipt, trace(request)));
    }
}
