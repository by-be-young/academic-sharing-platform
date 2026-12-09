package com.asp.scholar.web;

import com.asp.scholar.claim.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger LOGGER = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<Map<String, Object>> handle(DomainException e) {
        return ApiSupport.error(e, ApiSupport.newTraceId());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleOther(Exception e) {
        LOGGER.error("Unhandled scholar-service exception type={}", e.getClass().getName());
        return ResponseEntity.status(500)
                .body(ApiSupport.envelope(50001, "服务内部错误", null, ApiSupport.newTraceId()));
    }
}
