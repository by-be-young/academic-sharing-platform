package com.asp.scholar.claim;

import java.time.Instant;
import java.util.List;

/**
 * 认领申请/申诉快照（表 clm_claim_request）。
 *
 * <p>id 与合同一致用字符串对外，库内是 BIGINT；requestKind 区分 claim / appeal，
 * appeal 通过 parentClaimId 指向原申请（与 schema.sql 的 request_kind、parent_claim_id 一致）。
 */
public record Claim(
        String id,
        String scholarId,
        String applicantAccountId,
        String requestKind,
        String parentClaimId,
        ClaimStatus status,
        String queueState,
        List<String> missingConditions,
        String reviewReason,
        long version,
        Instant submittedAt,
        Instant reviewedAt,
        String previousApplicationId) {

    public boolean isAppeal() {
        return "appeal".equals(requestKind);
    }

    public Claim withStatus(ClaimStatus next, String reason) {
        return new Claim(id, scholarId, applicantAccountId, requestKind, parentClaimId, next, queueState,
                missingConditions, reason == null ? reviewReason : reason, version + 1, submittedAt,
                reviewedAt, previousApplicationId);
    }
}
