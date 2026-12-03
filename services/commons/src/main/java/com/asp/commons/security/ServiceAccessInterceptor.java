package com.asp.commons.security;

import com.asp.commons.http.TraceFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.function.Predicate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;

/** 在业务方法进入前重新核验令牌、有效会话与权限，并保留本次请求的可信身份。 */
public final class ServiceAccessInterceptor implements HandlerInterceptor {
    private static final String CALLER = ServiceAccessInterceptor.class.getName() + ".caller";
    private final AuthorityClient authority;

    ServiceAccessInterceptor(AuthorityClient authority) {
        this.authority = authority;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (handler instanceof HandlerMethod method) {
            RequiresAccess access = method.getMethodAnnotation(RequiresAccess.class);
            if (access != null) {
                Caller caller = authority.resolve(request.getHeader(HttpHeaders.AUTHORIZATION),
                        TraceFilter.traceId(request));
                if (!caller.permissions().containsAll(List.of(access.value()))) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN);
                }
                request.setAttribute(CALLER, caller);
            }
        }
        return true;
    }

    /** 业务端提供对象归属与可见性规则，在读取或变更对象前执行判定。 */
    public static Caller requireObject(HttpServletRequest request, Predicate<Caller> allowed) {
        if (!(request.getAttribute(CALLER) instanceof Caller caller)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (!allowed.test(caller)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return caller;
    }
}
