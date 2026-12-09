package com.asp.scholar.claim;

import java.time.Instant;
import java.util.List;

/** 契约 Claim 的对外投影：不含账号与内部字段。 */
public record ClaimView(
        String id,
        String scholarId,
        String status,
        String queueState,
        List<String> missingConditions,
        String reviewReason,
        long version,
        Instant submittedAt,
        Instant reviewedAt,
        String previousApplicationId,
        String requestKind,
        String parentClaimId) {

    public static ClaimView of(Claim c) {
        return new ClaimView(c.id(), c.scholarId(), c.status().wireName(), c.queueState(),
                c.missingConditions(), c.reviewReason(), c.version(), c.submittedAt(),
                c.reviewedAt(), c.previousApplicationId(), c.requestKind(), c.parentClaimId());
    }
}
