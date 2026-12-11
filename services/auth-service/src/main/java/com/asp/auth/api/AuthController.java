package com.asp.auth.api;

import com.asp.auth.application.Authentication;
import com.asp.auth.application.Authentication.Issued;
import com.asp.commons.http.ApiError;
import com.asp.commons.http.TraceFilter;
import com.asp.commons.security.AuthorityClient;
import com.asp.commons.security.Caller;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** 四项公开认证操作和网关、业务服务共用的内部会话查询。 */
@RestController
public class AuthController {
    private static final String REFRESH = "refresh_token";
    private static final String CSRF = "X-CSRF-Token";
    private final Authentication authentication;
    private final Set<String> origins;
    private final String serviceKey;

    public AuthController(Authentication authentication,
            @Value("${ASP_AUTH_ALLOWED_ORIGINS:http://127.0.0.1:5173,http://localhost:5173}") String origins,
            @Value("${ASP_AUTH_SERVICE_KEY:}") String serviceKey) {
        this.authentication = authentication;
        this.origins = Arrays.stream(origins.split(",")).map(String::strip).filter(value -> !value.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.serviceKey = serviceKey;
    }

    @PostMapping("/api/v1/auth/login")
    public ResponseEntity<Result<Authentication.SessionBody>> login(@RequestBody Login input, HttpServletRequest request) {
        String source = request.getRemoteAddr();
        String forwarded = request.getHeader(AuthorityClient.SOURCE_HEADER);
        if (forwarded != null && AuthorityClient.matchesSecret(serviceKey, request.getHeader(AuthorityClient.SERVICE_HEADER))) {
            source = forwarded;
        }
        return session(authentication.login(input.username(), input.password(), source, TraceFilter.traceId(request)), request);
    }

    @PostMapping("/api/v1/auth/refresh")
    public ResponseEntity<Result<Authentication.SessionBody>> refresh(
            @CookieValue(name = REFRESH, required = false) String token,
            @RequestHeader(name = CSRF, required = false) String csrf, HttpServletRequest request) {
        requireOrigin(request, csrf);
        return session(authentication.refresh(token, csrf), request);
    }

    @PostMapping("/api/v1/auth/logout")
    public ResponseEntity<Result<Revocation>> logout(@CookieValue(name = REFRESH, required = false) String token,
            @RequestHeader(name = CSRF, required = false) String csrf, HttpServletRequest request) {
        requireOrigin(request, csrf);
        authentication.logout(token, csrf, TraceFilter.traceId(request));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header(HttpHeaders.SET_COOKIE, cookie("", 0))
                .body(result(new Revocation(true), request));
    }

    @GetMapping("/api/v1/auth/me")
    public ResponseEntity<Result<Caller.Identity>> me(HttpServletRequest request) {
        Caller caller = authentication.caller(request.getHeader(HttpHeaders.AUTHORIZATION));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result(caller.identity(), request));
    }

    @GetMapping(AuthorityClient.INTERNAL_PATH)
    public ResponseEntity<Caller> activeSession(HttpServletRequest request) {
        if (!AuthorityClient.matchesSecret(serviceKey, request.getHeader(AuthorityClient.SERVICE_HEADER))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(authentication.caller(request.getHeader(HttpHeaders.AUTHORIZATION)));
    }

    @ExceptionHandler(Authentication.Throttled.class)
    ResponseEntity<ApiError> throttled(Authentication.Throttled error, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.RETRY_AFTER, Long.toString(error.retryAfter()))
                .body(ApiError.fromStatus(HttpStatus.TOO_MANY_REQUESTS, TraceFilter.traceId(request)));
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ApiError> unavailable(HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).cacheControl(CacheControl.noStore())
                .body(ApiError.fromStatus(HttpStatus.SERVICE_UNAVAILABLE, TraceFilter.traceId(request)));
    }

    private void requireOrigin(HttpServletRequest request, String csrf) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (csrf == null || csrf.isBlank() || origin == null || !origins.contains(origin)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static ResponseEntity<Result<Authentication.SessionBody>> session(Issued issued, HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(issued.refreshToken(), issued.cookieAge()))
                .body(result(issued.body(), request));
    }

    private static String cookie(String value, long seconds) {
        return ResponseCookie.from(REFRESH, value).httpOnly(true).secure(true).sameSite("Strict")
                .path("/api/v1/auth").maxAge(Duration.ofSeconds(seconds)).build().toString();
    }

    private static <T> Result<T> result(T data, HttpServletRequest request) {
        return new Result<>(0, "ok", data, TraceFilter.traceId(request));
    }

    public record Login(String username, String password) {}
    public record Result<T>(int code, String message, T data, String traceId) {}
    public record Revocation(boolean revoked) {}
}
