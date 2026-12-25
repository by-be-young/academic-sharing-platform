package com.asp.scholar.api;

import static com.asp.scholar.domain.ScholarPortal.*;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.scholar.application.ClaimPorts.Identity;
import com.asp.scholar.application.ReadScholarPortal;
import com.asp.scholar.domain.ClaimProblem;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** 门户读接口，业务层按当前身份与对象授予状态校验访问。 */
@RestController
@RequestMapping("/api/v1/scholars/{id}")
public class ScholarReadController {
    private final ReadScholarPortal read;
    private final Identity identity;

    public ScholarReadController(ReadScholarPortal read, Identity identity) {
        this.read = read;
        this.identity = identity;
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

    @GetMapping("/coauthors")
    ResponseEntity<Success> coauthors(@PathVariable String id,
            @RequestParam(required = false) String snapshotId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            HttpServletRequest request) {
        var result = read.coauthors(id, account(request), snapshotId, page, size);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Snapshot-Id", result.snapshotId())
                .header("X-Page", Integer.toString(result.page()))
                .header("X-Page-Size", Integer.toString(result.size()))
                .header("X-Total-Count", Long.toString(result.total()))
                .body(new Success(0, "ok", result.items(), TraceFilter.traceId(request)));
    }

    @GetMapping("/completeness")
    ResponseEntity<Success> completeness(@PathVariable String id, HttpServletRequest request) {
        return success(read.completeness(id, account(request)), request);
    }

    /** 仅接受约定的内部网关凭证，浏览器自带身份头不能形成业务身份。 */
    /** 当前请求的账号：无凭据为匿名，有凭据时按认证契约回查，不读取客户端身份头。 */
    private String account(HttpServletRequest request) {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null) {
            return null;
        }
        try {
            return Long.toString(identity.authenticate(authorization).id());
        } catch (ClaimProblem failure) {
            throw new Unauthenticated();
        }
    }

    private static ResponseEntity<Success> success(Object data, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Success(0, "ok", data, TraceFilter.traceId(request)));
    }

    @ExceptionHandler({Missing.class, Forbidden.class, Unauthenticated.class, Unavailable.class, Invalid.class})
    ResponseEntity<ApiResponse.Error> failure(RuntimeException reason, HttpServletRequest request) {
        HttpStatus status = switch (reason) {
            case Missing ignored -> HttpStatus.NOT_FOUND;
            case Forbidden ignored -> HttpStatus.FORBIDDEN;
            case Unauthenticated ignored -> HttpStatus.UNAUTHORIZED;
            case Invalid ignored -> HttpStatus.BAD_REQUEST;
            default -> HttpStatus.SERVICE_UNAVAILABLE;
        };
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore())
                .body(ApiResponse.fromStatus(status, TraceFilter.traceId(request)));
    }

    record Success(int code, String message, Object data, String traceId) {}
}
