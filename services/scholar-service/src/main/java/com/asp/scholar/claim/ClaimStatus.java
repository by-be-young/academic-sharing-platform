package com.asp.scholar.claim;

import com.fasterxml.jackson.annotation.JsonValue;

/** 认领申请状态机（SPEC-PORT-001 §2.2 A）。 */
public enum ClaimStatus {
    SUBMITTED,
    VERIFYING,
    PENDING_CONDITIONS,
    PENDING_REVIEW,
    APPROVED,
    REJECTED,
    EXPIRED;

    public boolean isTerminal() {
        return this == APPROVED || this == REJECTED || this == EXPIRED;
    }

    /** 契约对外用小写样式（submitted / pending_review 等）。 */
    @JsonValue
    public String wireName() {
        return name().toLowerCase();
    }
}
