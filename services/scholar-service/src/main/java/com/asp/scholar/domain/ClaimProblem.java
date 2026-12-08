package com.asp.scholar.domain;

/** 业务失败只携带约定错误码和固定提示。 */
public final class ClaimProblem extends RuntimeException {
    private final int code;

    public ClaimProblem(int code, String message) {
        super(message);
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static void require(boolean condition, int code, String message) {
        if (!condition) {
            throw new ClaimProblem(code, message);
        }
    }
}
