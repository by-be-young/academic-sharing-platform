package com.asp.commons.security;

import java.util.Arrays;

/** 冻结安全规范的四类权限码。 */
public enum Permission {
    COLLECTION_MANAGE("collection:manage"), CLAIM_REVIEW("claim:review"),
    DATA_GOVERN("data:govern"), PERMISSION_CONFIGURE("permission:configure");

    private final String code;
    Permission(String code) { this.code = code; }
    public String code() { return code; }
    public static Permission fromCode(String code) {
        return Arrays.stream(values()).filter(value -> value.code.equals(code)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown permission"));
    }
}
