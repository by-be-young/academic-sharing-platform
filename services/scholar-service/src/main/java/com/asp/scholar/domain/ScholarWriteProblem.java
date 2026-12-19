package com.asp.scholar.domain;

/** 门户维护的业务失败；错误码沿用共享幂等与冲突口径。 */
public final class ScholarWriteProblem extends RuntimeException {
    private final int code;

    public ScholarWriteProblem(int code, String message) {
        super(message);
        this.code = code;
    }

    public int code() {
        return code;
    }
}
