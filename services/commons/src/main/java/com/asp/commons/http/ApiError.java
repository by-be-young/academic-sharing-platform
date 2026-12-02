package com.asp.commons.http;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import java.util.List;

/** 对应 common.openapi.yaml 的 Error 信封。 */
public record ApiError(int code, String message, List<Detail> details, String traceId) {
    public record Detail(String field, String reason) {
    }

    public static ApiError fromStatus(HttpStatusCode status, String traceId) {
        int code = switch (status.value()) {
            case 400, 401, 403, 404, 409, 413, 415, 422, 429, 500, 502, 503 -> status.value() * 100 + 1;
            default -> status.is4xxClientError() ? 40001 : 50001;
        };
        HttpStatus known = HttpStatus.resolve(status.value());
        String message = known == null ? "Request failed" : known.getReasonPhrase();
        return new ApiError(code, message, List.of(), traceId);
    }
}
