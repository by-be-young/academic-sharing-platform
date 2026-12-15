package com.asp.admin.api;

import com.asp.admin.domain.AdminProblem;
import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import java.util.List;

/** 保留契约错误码与追踪号；不回显异常原文、请求正文或认证响应。 */
@RestControllerAdvice(basePackageClasses = AdminController.class)
public final class AdminErrors {
    @ExceptionHandler(AdminProblem.class)
    public ResponseEntity<ApiResponse.Error> problem(AdminProblem error, HttpServletRequest request) {
        return ResponseEntity.status(error.status()).body(new ApiResponse.Error(error.code, error.getMessage(), List.of(), TraceFilter.traceId(request)));
    }
    @ExceptionHandler({MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiResponse.Error> invalid(Exception error, HttpServletRequest request) {
        return problem(new AdminProblem(40001, "请求参数无效"), request);
    }
}
