package com.asp.scholar.claim;

import org.springframework.http.HttpStatus;

/** 领域错误：对外统一 {code,message}，HTTP 状态按契约映射。 */
public class DomainException extends RuntimeException {

    private final int code;
    private final HttpStatus status;

    public DomainException(int code, HttpStatus status, String message) {
        super(message);
        this.code = code;
        this.status = status;
    }

    public int code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }

    public static DomainException badRequest(String m) {
        return new DomainException(40001, HttpStatus.BAD_REQUEST, m);
    }

    public static DomainException selfReview() {
        return new DomainException(40301, HttpStatus.FORBIDDEN, "申请人不得自审");
    }

    public static DomainException conflict(String m) {
        return new DomainException(40901, HttpStatus.CONFLICT, m);
    }

    public static DomainException tooLarge(String m) {
        return new DomainException(41301, HttpStatus.PAYLOAD_TOO_LARGE, m);
    }

    public static DomainException unsupportedType(String m) {
        return new DomainException(41501, HttpStatus.UNSUPPORTED_MEDIA_TYPE, m);
    }
}
