package com.asp.admin.domain;

/** 管理域错误只携带可公开的固定说明，避免把依赖响应或凭据带入日志。 */
public final class AdminProblem extends RuntimeException {
    public final int code;
    public AdminProblem(int code, String message) { super(message); this.code = code; }
    public int status() { return code / 100; }
    public static void require(boolean condition, int code, String message) {
        if (!condition) throw new AdminProblem(code, message);
    }
}
