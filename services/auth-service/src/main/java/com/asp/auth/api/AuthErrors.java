package com.asp.auth.api;

import com.asp.commons.security.AuthFailure;
import com.asp.commons.web.ApiResponse;
import com.asp.commons.web.HttpBaseline;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 公开固定错误原因，依赖错误不输出驱动异常或请求凭据。 */
@RestControllerAdvice
public class AuthErrors {
    @ExceptionHandler(AuthFailure.class)
    ResponseEntity<?> auth(AuthFailure error, HttpServletRequest request) {
        var builder = ResponseEntity.status(error.status()).header("Cache-Control", "no-store");
        if (error.retryAfter() > 0) builder.header("Retry-After", Long.toString(error.retryAfter()));
        if (error.status() == 401) builder.header("WWW-Authenticate", "Bearer");
        return builder.body(ApiResponse.error(error.status(), error.getMessage(), HttpBaseline.traceId(request)));
    }
    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<?> dependency(HttpServletRequest request) {
        return ResponseEntity.status(503).header("Cache-Control", "no-store")
            .body(ApiResponse.error(503, "Authentication storage unavailable", HttpBaseline.traceId(request)));
    }
    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<?> invalid(HttpServletRequest request) {
        return ResponseEntity.badRequest().header("Cache-Control", "no-store")
            .body(ApiResponse.error(400, "Invalid request body", HttpBaseline.traceId(request)));
    }
}
