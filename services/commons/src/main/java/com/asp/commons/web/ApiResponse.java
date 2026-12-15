package com.asp.commons.web;

import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** 与 OpenAPI 一致的成功和错误信封。 */
public final class ApiResponse {
    private ApiResponse() {}

    public record Success<T>(int code, String message, T data, String traceId) {}
    public record Error(int code, String message, List<Detail> details, String traceId) {}
    public record Detail(String field, String reason) {}

    public static <T> Success<T> success(T data, String traceId) {
        return new Success<>(0, "ok", data, traceId);
    }

    public static Error error(int status, String message, String traceId) {
        return new Error(status * 100 + 1, message, List.of(), traceId);
    }

    /** 框架错误统一按「状态码 × 100 + 1」编码，未知 4xx/5xx 落到 40001/50001。 */
    public static Error fromStatus(HttpStatusCode status, String traceId) {
        int code = switch (status.value()) {
            case 400, 401, 403, 404, 409, 413, 415, 422, 429, 500, 502, 503 -> status.value() * 100 + 1;
            default -> status.is4xxClientError() ? 40001 : 50001;
        };
        HttpStatus known = HttpStatus.resolve(status.value());
        String message = known == null ? "Request failed" : known.getReasonPhrase();
        return new Error(code, message, List.of(), traceId);
    }
}
