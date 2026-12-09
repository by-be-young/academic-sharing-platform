package com.asp.scholar.appeal;

import java.time.Instant;
import java.util.List;

/** 申诉实体（契约 ClaimAppeal）。 */
public record ClaimAppeal(
        String id,
        String claimId,
        String applicantAccountId,
        AppealStatus status,
        String reason,
        List<String> evidenceIds,
        String reviewReason,
        long version,
        Instant submittedAt,
        Instant reviewedAt) {
}
