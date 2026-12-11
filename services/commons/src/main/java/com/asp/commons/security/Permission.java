package com.asp.commons.security;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Arrays;

/** 冻结契约规定的四种管理权限。 */
public enum Permission {
    COLLECTION("collection:manage"), CLAIM("claim:review"),
    GOVERNANCE("data:govern"), CONFIGURE("permission:configure");

    private final String code;

    Permission(String code) { this.code = code; }

    @JsonValue
    public String code() { return code; }

    @JsonCreator
    public static Permission fromCode(String code) {
        return Arrays.stream(values()).filter(permission -> permission.code.equals(code)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown permission code"));
    }
}
