package com.asp.scholar.appeal;

import com.fasterxml.jackson.annotation.JsonValue;

/** 申诉状态：submitted → approved / rejected。 */
public enum AppealStatus {
    SUBMITTED,
    APPROVED,
    REJECTED;

    @JsonValue
    public String wireName() {
        return name().toLowerCase();
    }
}
