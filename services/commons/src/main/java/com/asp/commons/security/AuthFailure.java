package com.asp.commons.security;

/** 可公开的认证失败状态，消息只包含固定原因。 */
public class AuthFailure extends RuntimeException {
    private final int status;
    private final long retryAfter;
    public AuthFailure(int status, String message) { this(status, message, 0); }
    public AuthFailure(int status, String message, long retryAfter) {
        super(message);
        this.status = status;
        this.retryAfter = retryAfter;
    }
    public int status() { return status; }
    public long retryAfter() { return retryAfter; }
}
