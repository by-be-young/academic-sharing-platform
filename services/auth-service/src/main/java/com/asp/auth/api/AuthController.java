package com.asp.auth.api;

import com.asp.auth.application.AuthService;
import com.asp.commons.security.AuthFailure;
import com.asp.commons.security.Identity;
import com.asp.commons.security.JwtTokens;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/** 认证契约五操作：注册、登录、刷新、退出与当前身份，刷新凭据仅通过安全 Cookie 传输。 */
@RestController
public class AuthController {
    private final AuthService auth;
    private final byte[] serviceToken;
    public record Login(String username, String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    public record Register(String username, String password) {
        @Override public String toString() { return "Register[redacted]"; }
    }
    public record SessionResponse(String accessToken, int expiresIn, String csrfToken, Identity identity) {
        @Override public String toString() { return "SessionResponse[redacted]"; }
    }
    public AuthController(AuthService auth, @Value("${ASP_SERVICE_TOKEN}") String serviceToken) {
        this.auth = auth; this.serviceToken = serviceToken.getBytes(StandardCharsets.UTF_8);
    }

    @PostMapping("/api/v1/auth/register")
    ResponseEntity<?> register(@RequestBody Register body, HttpServletRequest request) {
        return session(auth.register(body.username(), body.password(), source(request), HttpBaseline.traceId(request)),
            request, HttpStatus.CREATED);
    }
    @PostMapping("/api/v1/auth/login")
    ResponseEntity<?> login(@RequestBody Login body, HttpServletRequest request) {
        return session(auth.login(body.username(), body.password(), source(request), HttpBaseline.traceId(request)),
            request, HttpStatus.OK);
    }
    @PostMapping("/api/v1/auth/refresh")
    ResponseEntity<?> refresh(@CookieValue(value = "refresh_token", required = false) String refresh,
                              @RequestHeader(value = "X-CSRF-Token", required = false) String csrf,
                              @RequestHeader(value = "Origin", required = false) String origin,
                              HttpServletRequest request) {
        return session(auth.refresh(refresh, csrf, origin), request);
    }
    @PostMapping("/api/v1/auth/logout")
    ResponseEntity<?> logout(@CookieValue(value = "refresh_token", required = false) String refresh,
                             @RequestHeader(value = "X-CSRF-Token", required = false) String csrf,
                             @RequestHeader(value = "Origin", required = false) String origin,
                             HttpServletRequest request) {
        auth.logout(refresh, csrf, origin, HttpBaseline.traceId(request));
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshCookie("", 0), csrfCookie("", 0))
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .body(ApiResponse.success(Map.of("revoked", true), HttpBaseline.traceId(request)));
    }
    @GetMapping("/api/v1/auth/me")
    ResponseEntity<?> me(@RequestHeader(value = "Authorization", required = false) String bearer,
                         HttpServletRequest request) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
            .body(ApiResponse.success(auth.identity(JwtTokens.bearer(bearer)), HttpBaseline.traceId(request)));
    }
    @PostMapping("/internal/auth/verify")
    Identity verify(@RequestHeader(value = "X-ASP-Service-Token", required = false) String caller,
                    @RequestHeader(value = "Authorization", required = false) String bearer) {
        if (!service(caller)) throw new AuthFailure(403, "Service authentication required");
        return auth.identity(JwtTokens.bearer(bearer));
    }
    private String source(HttpServletRequest request) {
        String source = request.getRemoteAddr();
        if (service(request.getHeader("X-ASP-Service-Token"))) {
            String forwarded = request.getHeader("X-ASP-Client-IP");
            if (forwarded != null && forwarded.length() <= 64) source = forwarded;
        }
        return source;
    }
    private boolean service(String value) {
        return value != null && MessageDigest.isEqual(serviceToken, value.getBytes(StandardCharsets.UTF_8));
    }
    private ResponseEntity<?> session(AuthService.Result result, HttpServletRequest request, HttpStatus status) {
        return ResponseEntity.status(status)
            .header(HttpHeaders.SET_COOKIE, refreshCookie(result.refreshToken(), 604800),
                csrfCookie(result.csrfToken(), 604800))
            .header(HttpHeaders.CACHE_CONTROL, "no-store").body(ApiResponse.success(
                new SessionResponse(result.accessToken(), 900, result.csrfToken(), result.identity()),
                HttpBaseline.traceId(request)));
    }
    private ResponseEntity<?> session(AuthService.Result result, HttpServletRequest request) {
        return session(result, request, HttpStatus.OK);
    }
    /** 刷新凭据 Cookie：HttpOnly 且只在认证路径发送，脚本不可读。 */
    private static String refreshCookie(String value, long seconds) {
        return ResponseCookie.from("refresh_token", value).httpOnly(true).secure(true).sameSite("Strict")
            .path("/api/v1/auth").maxAge(Duration.ofSeconds(seconds)).build().toString();
    }
    /**
     * 双提交 CSRF Cookie：与刷新 Cookie 同值轮换，允许前端读取后填入 X-CSRF-Token，
     * 使页面重载后仍能用 Cookie 中的刷新凭据换取新会话；该值本身不能通过任何鉴权。
     */
    private static String csrfCookie(String value, long seconds) {
        return ResponseCookie.from("csrf_token", value).httpOnly(false).secure(true).sameSite("Strict")
            .path("/").maxAge(Duration.ofSeconds(seconds)).build().toString();
    }
}
