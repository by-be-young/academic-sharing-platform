package com.asp.output.api;

import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.output.application.CorrectionService;
import com.asp.output.application.CorrectionStore;
import com.asp.output.infrastructure.OutputIdentity;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 成果纠错受理入口；登录账号仅作为提交人记录，不直接改事实。 */
@RestController
@RequestMapping("/api/v1/outputs/{id}/corrections")
public class CorrectionController {
    private final CorrectionService service;
    private final OutputIdentity identity;

    public CorrectionController(CorrectionService service, OutputIdentity identity) {
        this.service = service;
        this.identity = identity;
    }

    @PostMapping
    ResponseEntity<ApiResponse.Success<CorrectionStore.Receipt>> submit(@PathVariable String id,
                                                                        @RequestBody JsonNode body,
                                                                        @RequestHeader("Idempotency-Key") String key,
                                                                        @RequestHeader(value = "Authorization", required = false) String authorization,
                                                                        HttpServletRequest request) {
        if (key == null || key.isBlank()) {
            throw new ApiException(400, "缺少 Idempotency-Key");
        }
        String description = text(body, "description");
        List<String> sources = strings(body.get("sourceReferences"));
        var receipt = service.submit(id, identity.account(authorization).orElse(null), description, sources,
                TraceFilter.traceId(request), key);
        String trace = TraceFilter.traceId(request);
        return ResponseEntity.created(URI.create("/api/v1/outputs/" + id))
                .header("X-Trace-Id", trace)
                .body(ApiResponse.success(receipt, trace));
    }

    /** 区分 OpenAPI 约定的 40902 幂等载荷冲突与通用 40901。 */
    @ExceptionHandler(CorrectionStore.IdempotencyConflict.class)
    ResponseEntity<ApiResponse.Error> idempotencyConflict(CorrectionStore.IdempotencyConflict failure,
                                                           HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(new ApiResponse.Error(40902, failure.getMessage(), List.of(), TraceFilter.traceId(request)));
    }

    private static String text(JsonNode body, String field) {
        if (body == null || !body.has(field) || body.get(field).isNull()) {
            return null;
        }
        return body.get(field).asText();
    }

    private static List<String> strings(JsonNode node) {
        if (node == null || node.isNull()) {
            return List.of();
        }
        if (!node.isArray()) {
            throw new ApiException(400, "sourceReferences 必须为数组");
        }
        List<String> values = new ArrayList<>();
        node.forEach(item -> {
            if (!item.isTextual()) {
                throw new ApiException(400, "来源引用必须为字符串");
            }
            values.add(item.asText());
        });
        return List.copyOf(values);
    }
}
