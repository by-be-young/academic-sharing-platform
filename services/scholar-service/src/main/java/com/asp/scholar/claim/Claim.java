package com.asp.scholar.claim;

import java.time.Instant;
import java.util.List;

/** 认领申请快照（对应契约 Claim）。 */
public record Claim(
        String id,
        String scholarId,
        String applicantAccountId,
        ClaimStatus status,
        String queueState,
        List<String> missingConditions,
        String reviewReason,
        long version,
        Instant submittedAt,
        Instant reviewedAt,
        String previousApplicationId) {

    public Claim withStatus(ClaimStatus next, String reason) {
        return new Claim(id, scholarId, applicantAccountId, next, queueState, missingConditions,
                reason == null ? reviewReason : reason, version + 1, submittedAt, reviewedAt,
                previousApplicationId);
    }
}
