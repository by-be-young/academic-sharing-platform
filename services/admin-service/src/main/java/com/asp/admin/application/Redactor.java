package com.asp.admin.application;

import java.util.*;

/** 审计仅保留结构化业务字段，所有自由文本均替换，避免嵌套快照和理由泄露隐私。 */
public final class Redactor {
    private Redactor() { }
    private static final Set<String> SAFE = Set.of("id", "version", "status", "kind", "objectId", "action",
            "resultStatus", "processed", "total", "fetched", "failed", "attempt", "indexState", "statsState", "deleted", "mergedInto", "difference", "granted", "permission");
    public static Object mask(Object value) {
        if (value == null) return null;
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> safe = new LinkedHashMap<>();
            map.forEach((k, v) -> safe.put(k.toString(), "permission".equals(k) && Arrays.stream(com.asp.admin.domain.Models.Permission.values())
                    .anyMatch(p -> p.code.equals(v)) ? v : SAFE.contains(k.toString()) ? scalar(v) : "[REDACTED]"));
            return safe;
        }
        if (value instanceof Collection<?> list) return list.stream().map(Redactor::mask).toList();
        return "[REDACTED]";
    }
    private static Object scalar(Object value) {
        if (value == null || value instanceof Number || value instanceof Boolean) return value;
        if (value instanceof String s && s.matches("[A-Za-z0-9_-]{1,64}")) return s;
        return "[REDACTED]";
    }
}
