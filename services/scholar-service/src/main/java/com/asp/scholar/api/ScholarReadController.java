package com.asp.scholar.api;

import static com.asp.scholar.domain.ScholarPortal.*;

import com.asp.commons.http.ApiError;
import com.asp.commons.http.TraceFilter;
import com.asp.scholar.application.ReadScholarPortal;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 门户读接口，业务层按当前身份与对象授予状态校验访问。 */
@RestController
@RequestMapping("/api/v1/scholars/{id}")
public class ScholarReadController {
    private final ReadScholarPortal read;
    private final String serviceKey;

    public ScholarReadController(ReadScholarPortal read, @Value("${ASP_AUTH_SERVICE_KEY:}") String serviceKey) {
        this.read = read;
        this.serviceKey = serviceKey;
    }

    @GetMapping
    ResponseEntity<Success> portal(@PathVariable String id, HttpServletRequest request) {
        return success(read.portal(id, account(request)), request);
    }

    @GetMapping("/outputs")
    ResponseEntity<Success> outputs(@PathVariable String id, @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return success(read.outputs(id, account(request), type, page, size), request);
    }

    @GetMapping("/timeline")
    ResponseEntity<Success> timeline(@PathVariable String id, @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        return success(read.timeline(id, account(request), type, page, size), request);
    }

    @GetMapping("/completeness")
    ResponseEntity<Success> completeness(@PathVariable String id, HttpServletRequest request) {
        return success(read.completeness(id, account(request)), request);
    }

    /** 仅接受约定的内部网关凭证，浏览器自带身份头不能形成业务身份。 */
    private String account(HttpServletRequest request) {
        var provided = request.getHeader("X-User-Service-Key");
        if (serviceKey.length() < 32 || provided == null || !MessageDigest.isEqual(
                serviceKey.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            return null;
        }
        return request.getHeader("X-User-Id");
    }

    private static ResponseEntity<Success> success(Object data, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Success(0, "ok", data, TraceFilter.traceId(request)));
    }

    @ExceptionHandler({Missing.class, Forbidden.class, Unauthenticated.class, Unavailable.class, Invalid.class})
    ResponseEntity<ApiError> failure(RuntimeException reason, HttpServletRequest request) {
        HttpStatus status = switch (reason) {
            case Missing ignored -> HttpStatus.NOT_FOUND;
            case Forbidden ignored -> HttpStatus.FORBIDDEN;
            case Unauthenticated ignored -> HttpStatus.UNAUTHORIZED;
            case Invalid ignored -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(ApiError.fromStatus(status, TraceFilter.traceId(request)));
    }

    record Success(int code, String message, Object data, String traceId) {}
}
