package com.asp.commons.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** 把业务可预期失败转成与网关一致的错误信封，traceId 取自请求。 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiResponse.Error> handle(ApiException failure, HttpServletRequest request) {
        return ResponseEntity.status(failure.status())
            .contentType(MediaType.APPLICATION_JSON)
            .body(ApiResponse.error(failure.status(), failure.getMessage(), HttpBaseline.traceId(request)));
    }
}
