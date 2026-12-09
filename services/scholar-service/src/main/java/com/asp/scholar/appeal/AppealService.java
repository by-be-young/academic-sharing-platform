package com.asp.scholar.appeal;

import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimReview;
import com.asp.scholar.claim.ClaimService;
import com.asp.scholar.claim.ClaimStatus;
import com.asp.scholar.claim.DomainException;
import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import com.asp.scholar.repo.AppealRepository;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 申诉（SPEC-PORT-001 §2.2 H）：仅对已驳回或已超期的申请，且每个申请只能申诉一次。
 * 通过申诉时按认领规则授予资格（同样受“一账号一资格”约束）。
 */
public class AppealService {

    private final AppealRepository repository;
    private final ClaimService claims;
    private final EvidenceService evidence;
    private final GrantRegistry grants;

    public AppealService(AppealRepository repository, ClaimService claims,
                         EvidenceService evidence, GrantRegistry grants) {
        this.repository = repository;
        this.claims = claims;
        this.evidence = evidence;
        this.grants = grants;
    }

    public ClaimAppeal request(String accountId, String claimId, ClaimAppealRequest req) {
        Claim claim = claims.require(claimId);
        if (!claim.applicantAccountId().equals(accountId)) {
            throw DomainException.selfReview();
        }
        if (claim.status() != ClaimStatus.REJECTED && claim.status() != ClaimStatus.EXPIRED) {
            throw DomainException.badRequest("只有已驳回或已超期的申请可以申诉，当前: " + claim.status().wireName());
        }
        if (req.version() != claim.version()) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
        if (req.reason() == null || req.reason().isBlank()) {
            throw DomainException.badRequest("申诉必须给出理由");
        }
        if (req.evidenceIds() == null || req.evidenceIds().isEmpty()) {
            throw DomainException.badRequest("申诉至少需要一份材料");
        }
        evidence.bindAll(claimId, req.evidenceIds());

        ClaimAppeal appeal = new ClaimAppeal("appeal-" + UUID.randomUUID(), claimId, accountId,
                AppealStatus.SUBMITTED, req.reason(), List.copyOf(req.evidenceIds()), null, 1,
                Instant.now(), null);
        try {
            repository.insert(appeal);
        } catch (DuplicateKeyException e) {
            throw DomainException.conflict("该申请已提交过申诉，不能重复申诉");
        }
        return appeal;
    }

    public ClaimAppeal review(String appealId, String reviewerAccountId, ClaimReview review) {
        ClaimAppeal appeal = require(appealId);
        if (appeal.applicantAccountId().equals(reviewerAccountId)) {
            throw DomainException.selfReview();
        }
        if (appeal.status() != AppealStatus.SUBMITTED) {
            throw DomainException.conflict("仅待审核申诉可处理，当前: " + appeal.status().wireName());
        }
        if (review.version() != appeal.version()) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
        Claim claim = claims.require(appeal.claimId());
        ClaimAppeal updated;
        if (review.approve()) {
            if (!review.allChecked()) {
                throw DomainException.badRequest("批准前须完成清晰/有效/一致三项核对");
            }
            grants.grant(appeal.applicantAccountId(), claim.scholarId());
            updated = new ClaimAppeal(appeal.id(), appeal.claimId(), appeal.applicantAccountId(),
                    AppealStatus.APPROVED, appeal.reason(), appeal.evidenceIds(), review.reason(),
                    appeal.version() + 1, appeal.submittedAt(), Instant.now());
        } else {
            if (review.reason() == null || review.reason().isBlank()) {
                throw DomainException.badRequest("驳回申诉必须给出理由");
            }
            updated = new ClaimAppeal(appeal.id(), appeal.claimId(), appeal.applicantAccountId(),
                    AppealStatus.REJECTED, appeal.reason(), appeal.evidenceIds(), review.reason(),
                    appeal.version() + 1, appeal.submittedAt(), Instant.now());
        }
        if (repository.update(updated) != 1) {
            if (review.approve()) {
                grants.revoke(appeal.applicantAccountId());
            }
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
        return updated;
    }

    public ClaimAppeal require(String id) {
        return repository.findById(id).orElseThrow(() -> DomainException.badRequest("申诉不存在: " + id));
    }

    public List<ClaimAppeal> mine(String accountId) {
        return repository.findByApplicant(accountId);
    }

    public List<ClaimAppeal> listForReview(AppealStatus status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return repository.listForReview(status, (safePage - 1) * safeSize, safeSize);
    }

    public long countForReview(AppealStatus status) {
        return repository.countForReview(status);
    }
}
