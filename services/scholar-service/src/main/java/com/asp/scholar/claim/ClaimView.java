package com.asp.scholar.claim;

import java.time.Instant;
import java.util.List;

/** 契约 Claim 的对外投影：不含申请人账号等内部字段。 */
public record ClaimView(
        String id,
        String scholarId,
        ClaimStatus status,
        String queueState,
        List<String> missingConditions,
        String reviewReason,
        long version,
        Instant submittedAt,
        Instant reviewedAt,
        String previousApplicationId) {

    public static ClaimView of(Claim c) {
        return new ClaimView(c.id(), c.scholarId(), c.status(), c.queueState(),
                c.missingConditions(), c.reviewReason(), c.version(), c.submittedAt(),
                c.reviewedAt(), c.previousApplicationId());
    }
}
