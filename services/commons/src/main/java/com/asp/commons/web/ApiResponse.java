package com.asp.commons.web;

import java.util.List;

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
}
