package com.asp.scholar.web;

import com.asp.scholar.claim.DomainException;
import org.springframework.http.ResponseEntity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** 统一响应外层 {code,message,data,traceId} 与异常映射。 */
public final class ApiSupport {

    private ApiSupport() {
    }

    public static Map<String, Object> envelope(int code, String message, Object data, String traceId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("data", data);
        body.put("traceId", traceId);
        return body;
    }

    public static String newTraceId() {
        return "trace-" + UUID.randomUUID();
    }

    public static ResponseEntity<Map<String, Object>> error(DomainException e, String traceId) {
        return ResponseEntity.status(e.status()).body(envelope(e.code(), e.getMessage(), null, traceId));
    }
}
