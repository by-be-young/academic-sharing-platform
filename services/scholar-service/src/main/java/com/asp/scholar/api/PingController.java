package com.asp.scholar.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 服务连通性探针。文本请求沿用冻结契约，JSON 请求使用统一响应。 */
@RestController
public class PingController {
    @GetMapping("/api/v1/ping")
    ResponseEntity<?> ping(@RequestHeader(value = "Accept", defaultValue = "*/*") String accept,
                           HttpServletRequest request) {
        boolean wantsJson = MediaType.parseMediaTypes(accept).stream().anyMatch(type ->
            type.equalsTypeAndSubtype(MediaType.APPLICATION_JSON) && type.getQualityValue() > 0);
        return wantsJson
            ? ResponseEntity.ok().varyBy("Accept").contentType(MediaType.APPLICATION_JSON)
                .body(ApiResponse.success(Map.of("status", "pong"), HttpBaseline.traceId(request)))
            : ResponseEntity.ok().varyBy("Accept").contentType(MediaType.TEXT_PLAIN).body("pong");
    }
}
