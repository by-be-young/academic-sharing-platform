package com.asp.scholar.api;

import com.asp.commons.web.ApiResponse;
import com.asp.commons.http.TraceFilter;
import com.asp.scholar.domain.ClaimProblem;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

import java.util.List;

/** 统一错误信封，避免框架把原始内容、材料或标识写入错误日志。 */
@RestControllerAdvice(assignableTypes = {ClaimController.class, ClaimAppealController.class})
final class ClaimErrors {
    @ExceptionHandler(ClaimProblem.class)
    ResponseEntity<ApiResponse.Error> business(ClaimProblem failure, HttpServletRequest request) {
        return response(failure.code(), failure.getMessage(), request);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    ResponseEntity<ApiResponse.Error> tooLarge(HttpServletRequest request) {
        return response(41301, "材料单件不得超过 5000000 字节", request);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MultipartException.class})
    ResponseEntity<ApiResponse.Error> invalid(HttpServletRequest request) {
        return response(40001, "请求格式不正确", request);
    }

    private static ResponseEntity<ApiResponse.Error> response(int code, String message, HttpServletRequest request) {
        var builder = ResponseEntity.status(code / 100).cacheControl(CacheControl.noStore());
        if (code == 40906) {
            builder.header(HttpHeaders.RETRY_AFTER, "1");
        }
        return builder.body(new ApiResponse.Error(code, message, List.of(), TraceFilter.traceId(request)));
    }
}
