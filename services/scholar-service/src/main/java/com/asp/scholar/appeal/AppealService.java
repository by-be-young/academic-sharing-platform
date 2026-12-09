package com.asp.scholar.appeal;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimReview;
import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.claim.ClaimStatus;
import com.asp.scholar.claim.DomainException;
import com.asp.scholar.evidence.Evidence;
import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.repo.ClaimRepository;

import java.util.List;

/**
 * 申诉门面：申诉是 clm_claim_request 中 request_kind='appeal' 的记录，
 * 通过 parent_claim_id 关联原申请（SPEC-PORT-001 §2.2 H）。
 */
public class AppealService {

    private final ClaimService claims;
    private final ClaimRepository repository;
    private final EvidenceService evidence;

    public AppealService(ClaimService claims, ClaimRepository repository, EvidenceService evidence) {
        this.claims = claims;
        this.repository = repository;
        this.evidence = evidence;
    }

    public ClaimAppealView request(String accountId, String claimId, ClaimAppealRequest req) {
        Claim parent = claims.require(claimId);
        if (req.version() != parent.version()) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
        Claim appeal = claims.submitAppeal(accountId, claimId, req.reason(), req.evidenceIds());
        return ClaimAppealView.of(appeal, req.reason(), req.evidenceIds());
    }

    public ClaimAppealView review(String appealId, String reviewerAccountId, ClaimReview review) {
        Claim appeal = claims.review(appealId, reviewerAccountId, review);
        return ClaimAppealView.of(appeal, repository.appealReason(appeal.id()), evidenceIdsOf(appeal));
    }

    public List<ClaimAppealView> mine(String accountId) {
        return claims.appealsOf(accountId).stream()
                .map(a -> ClaimAppealView.of(a, repository.appealReason(a.id()), evidenceIdsOf(a)))
                .toList();
    }

    public List<ClaimAppealView> listForReview(ClaimStatus status, int page, int size) {
        return claims.listAppealsForReview(status, page, size).stream()
                .map(a -> ClaimAppealView.of(a, repository.appealReason(a.id()), evidenceIdsOf(a)))
                .toList();
    }

    public long countForReview(ClaimStatus status) {
        return claims.countAppealsForReview(status);
    }

    private List<String> evidenceIdsOf(Claim appeal) {
        String claimId = appeal.parentClaimId() == null ? appeal.id() : appeal.parentClaimId();
        return evidence.ofClaim(claimId).stream().map(Evidence::id).toList();
    }
}
