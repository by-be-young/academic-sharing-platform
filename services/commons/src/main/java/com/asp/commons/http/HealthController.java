package com.asp.commons.http;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 存活检查只探测进程，就绪检查执行已注册的依赖探针。 */
@RestController
public class HealthController {
    private final Map<String, ReadinessCheck> checks;

    public HealthController(Map<String, ReadinessCheck> checks) {
        this.checks = checks;
    }

    @GetMapping("/health/live")
    public Map<String, String> live() {
        return Map.of("status", "UP");
    }

    @GetMapping("/health/ready")
    public ResponseEntity<Map<String, Object>> ready(HttpServletRequest request) {
        Map<String, String> components = new LinkedHashMap<>();
        String traceId = TraceFilter.traceId(request);
        checks.forEach((name, check) -> components.put(name, check.isReady(traceId) ? "UP" : "DOWN"));
        boolean ready = !components.containsValue("DOWN");
        return ResponseEntity.status(ready ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE)
                .cacheControl(CacheControl.noStore())
                .body(Map.of("status", ready ? "UP" : "DOWN", "components", components));
    }
}
