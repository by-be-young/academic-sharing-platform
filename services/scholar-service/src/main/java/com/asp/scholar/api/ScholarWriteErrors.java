package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiResponse;
import com.asp.scholar.domain.ClaimProblem;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.ServletRequestBindingException;

import java.util.List;

/** 将门户写入域的业务错误转换为契约约定的 HTTP 响应。 */
@RestControllerAdvice(assignableTypes = ScholarWriteController.class)
final class ScholarWriteErrors {
    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiResponse.Error> api(ApiException error, HttpServletRequest request) {
        return response(error.status(), errorCode(error.status()), error.getMessage(), request);
    }

    @ExceptionHandler(ClaimProblem.class)
    ResponseEntity<ApiResponse.Error> claim(ClaimProblem error, HttpServletRequest request) {
        return response(error.code() / 100, error.code(), error.getMessage(), request);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ServletRequestBindingException.class})
    ResponseEntity<ApiResponse.Error> malformed(Exception error, HttpServletRequest request) {
        return response(400, 40001, "请求参数格式不正确", request);
    }

    private ResponseEntity<ApiResponse.Error> response(int status, int code, String message, HttpServletRequest request) {
        var builder = ResponseEntity.status(status).cacheControl(CacheControl.noStore());
        if (code == 40906) builder.header(HttpHeaders.RETRY_AFTER, "1");
        return builder.body(new ApiResponse.Error(code, message, List.of(), TraceFilter.traceId(request)));
    }

    private int errorCode(int status) {
        return status * 100 + 1;
    }
}
