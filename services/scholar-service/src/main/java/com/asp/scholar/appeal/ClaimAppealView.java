package com.asp.scholar.appeal;

import com.asp.scholar.claim.Claim;

import java.time.Instant;
import java.util.List;

/** 契约 ClaimAppeal 的对外投影：申诉以 clm_claim_request(request_kind='appeal') 存储。 */
public record ClaimAppealView(
        String id,
        String claimId,
        String status,
        String reason,
        List<String> evidenceIds,
        long version,
        Instant submittedAt,
        String reviewReason) {

    public static ClaimAppealView of(Claim appeal, String reason, List<String> evidenceIds) {
        return new ClaimAppealView(appeal.id(), appeal.parentClaimId(), appeal.status().wireName(),
                reason, evidenceIds, appeal.version(), appeal.submittedAt(), appeal.reviewReason());
    }
}
