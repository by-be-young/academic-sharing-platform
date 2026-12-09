package com.asp.scholar.appeal;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

/** 契约 ClaimAppeal 的对外投影（不含账号）。 */
public record ClaimAppealView(
        String id,
        String claimId,
        AppealStatus status,
        String reason,
        List<String> evidenceIds,
        long version,
        Instant submittedAt,
        @JsonProperty("reviewReason") String reviewReason) {

    public static ClaimAppealView of(ClaimAppeal a) {
        return new ClaimAppealView(a.id(), a.claimId(), a.status(), a.reason(), a.evidenceIds(),
                a.version(), a.submittedAt(), a.reviewReason());
    }
}
