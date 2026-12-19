package com.asp.scholar.api;

import com.asp.commons.http.TraceFilter;
import com.asp.commons.web.ApiResponse;
import com.asp.scholar.domain.ScholarWriteProblem;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** 门户维护业务冲突按共享错误码返回；处理中的幂等请求附带 Retry-After。 */
@RestControllerAdvice(assignableTypes = ScholarWriteController.class)
final class ScholarWriteErrors {
    @ExceptionHandler(ScholarWriteProblem.class)
    ResponseEntity<ApiResponse.Error> business(ScholarWriteProblem failure, HttpServletRequest request) {
        var builder = ResponseEntity.status(failure.code() / 100).cacheControl(CacheControl.noStore());
        if (failure.code() == 40906) {
            builder.header(HttpHeaders.RETRY_AFTER, "1");
        }
        return builder.body(new ApiResponse.Error(failure.code(), failure.getMessage(), List.of(),
                TraceFilter.traceId(request)));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiResponse.Error> invalid(HttpServletRequest request) {
        return ResponseEntity.badRequest().cacheControl(CacheControl.noStore())
                .body(new ApiResponse.Error(40001, "请求格式或参数不正确", List.of(),
                        TraceFilter.traceId(request)));
    }
}
