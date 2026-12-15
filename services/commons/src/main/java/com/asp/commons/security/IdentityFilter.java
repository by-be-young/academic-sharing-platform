package com.asp.commons.security;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.filter.OncePerRequestFilter;

/** 对客户端身份头一律清除，只把重新校验的身份放入请求属性。 */
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public final class IdentityFilter extends OncePerRequestFilter {
    public static final String IDENTITY = Identity.class.getName();
    private final IdentityVerifier verifier;
    private final ObjectMapper json;
    public IdentityFilter(IdentityVerifier verifier, ObjectMapper json) {
        this.verifier = verifier; this.json = json;
    }

    /** 当前请求已校验的身份；公开读取在未带凭据时为 null。 */
    public static Identity identity(HttpServletRequest request) {
        return request.getAttribute(IDENTITY) instanceof Identity identity ? identity : null;
    }
    private static boolean untrusted(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith("x-asp-") || lower.startsWith("x-user") || lower.startsWith("x-account")
            || lower.startsWith("x-role") || lower.startsWith("x-permission")
            || lower.equals("x-scholar-id") || lower.equals("x-authenticated-user")
            || lower.equals("x-forwarded-for") || lower.equals("x-real-ip");
    }
    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpServletRequest clean = new HttpServletRequestWrapper(request) {
            @Override public String getHeader(String name) { return untrusted(name) ? null : super.getHeader(name); }
            @Override public Enumeration<String> getHeaders(String name) {
                return untrusted(name) ? Collections.emptyEnumeration() : super.getHeaders(name);
            }
            @Override public Enumeration<String> getHeaderNames() {
                return Collections.enumeration(Collections.list(super.getHeaderNames()).stream()
                    .filter(name -> !untrusted(name)).toList());
            }
        };
        try {
            String bearer = clean.getHeader("Authorization");
            // 容器解码和规范化后的路径用于鉴权，防止编码路径绕过权限前缀。
            String path = clean.getServletPath().isEmpty() ? clean.getRequestURI() : clean.getServletPath();
            if (AccessPolicy.protectedRoute(clean.getMethod(), path) || bearer != null) {
                Identity identity = verifier.verify(JwtTokens.bearer(bearer));
                AccessPolicy.authorize(identity, path);
                clean.setAttribute(IDENTITY, identity);
            }
            chain.doFilter(clean, response);
        } catch (AuthFailure e) {
            response.setStatus(e.status());
            response.setContentType("application/json");
            response.setHeader("Cache-Control", "no-store");
            if (e.status() == 401) response.setHeader("WWW-Authenticate", "Bearer");
            json.writeValue(response.getOutputStream(),
                ApiResponse.error(e.status(), e.getMessage(), HttpBaseline.traceId(clean)));
        }
    }
}
