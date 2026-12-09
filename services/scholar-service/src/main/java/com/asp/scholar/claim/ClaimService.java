package com.asp.scholar.claim;

import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import com.asp.scholar.repo.ClaimRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 认领申请闭环（SPEC-PORT-001 §2.2），持久化实现。
 *
 * <p>状态与版本落 clm_claim_request；资格落 clm_grant（唯一约束）；
 * 幂等键落 clm_idempotency；材料元数据落 clm_claim_material。
 */
public class ClaimService {

    public static final long PENDING_CONDITIONS_DAYS = 7L;

    private final ClaimRepository repository;
    private final GrantRegistry grants;
    private final EvidenceService evidence;

    public ClaimService(ClaimRepository repository, GrantRegistry grants, EvidenceService evidence) {
        this.repository = repository;
        this.grants = grants;
        this.evidence = evidence;
    }

    public Submission submit(String accountId, String idempotencyKey, ClaimRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw DomainException.badRequest("缺少 Idempotency-Key");
        }
        var replay = repository.findIdempotent(accountId, idempotencyKey);
        if (replay.isPresent()) {
            return new Submission(replay.get(), false);
        }
        if (request == null || request.scholarId() == null || request.scholarId().isBlank()) {
            throw DomainException.badRequest("缺少 scholarId");
        }
        if (grants.has(accountId)) {
            throw DomainException.conflict("该账号已有有效门户资格");
        }
        var active = repository.findActive(accountId, request.scholarId());
        if (active.isPresent()) {
            repository.saveIdempotent(accountId, idempotencyKey, active.get().id());
            return new Submission(active.get(), false);
        }
        if (request.previousApplicationId() != null) {
            Claim previous = repository.findById(request.previousApplicationId())
                    .orElseThrow(() -> DomainException.badRequest("previousApplicationId 指向的申请不存在"));
            if (previous.status() != ClaimStatus.REJECTED) {
                throw DomainException.badRequest("previousApplicationId 必须指向已驳回申请");
            }
        }

        String id = "claim-" + UUID.randomUUID();
        evidence.bindAll(id, request.evidenceIds());

        List<String> missing = new ArrayList<>();
        if (request.evidenceIds() == null || request.evidenceIds().isEmpty()) {
            missing.add("evidence");
        }
        ClaimStatus status = missing.isEmpty() ? ClaimStatus.PENDING_REVIEW : ClaimStatus.PENDING_CONDITIONS;
        Claim claim = new Claim(id, request.scholarId(), accountId, status,
                missing.isEmpty() ? "normal" : "pending_conditions",
                List.copyOf(missing), null, 1, Instant.now(), null, request.previousApplicationId());
        repository.insert(claim);
        repository.saveIdempotent(accountId, idempotencyKey, id);
        return new Submission(claim, true);
    }

    public Claim supplement(String accountId, String claimId, List<String> evidenceIds) {
        Claim claim = require(claimId);
        if (!claim.applicantAccountId().equals(accountId)) {
            throw DomainException.selfReview();
        }
        if (claim.status() != ClaimStatus.PENDING_CONDITIONS) {
            throw DomainException.conflict("仅待补充条件的申请可补件");
        }
        evidence.bindAll(claimId, evidenceIds);
        Claim updated = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(),
                ClaimStatus.PENDING_REVIEW, "normal", List.of(), claim.reviewReason(),
                claim.version() + 1, claim.submittedAt(), null, claim.previousApplicationId());
        save(updated);
        return updated;
    }

    public Claim review(String claimId, String reviewerAccountId, ClaimReview review) {
        Claim claim = require(claimId);
        if (claim.applicantAccountId().equals(reviewerAccountId)) {
            throw DomainException.selfReview();
        }
        if (claim.status() != ClaimStatus.PENDING_REVIEW) {
            throw DomainException.conflict("仅待审核申请可处理，当前: " + claim.status().wireName());
        }
        if (review.version() != claim.version()) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
        if (review.approve()) {
            if (!review.allChecked()) {
                throw DomainException.badRequest("批准前须完成清晰/有效/一致三项核对");
            }
            grants.grant(claim.applicantAccountId(), claim.scholarId());
            Claim approved = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(),
                    ClaimStatus.APPROVED, "done", List.of(), review.reason(),
                    claim.version() + 1, claim.submittedAt(), Instant.now(), claim.previousApplicationId());
            try {
                save(approved);
            } catch (DomainException e) {
                // 版本竞争失败：回滚已授予资格，避免“有资格但申请未通过”
                grants.revoke(claim.applicantAccountId());
                throw e;
            }
            return approved;
        }
        if (review.reason() == null || review.reason().isBlank()) {
            throw DomainException.badRequest("驳回必须给出理由");
        }
        Claim rejected = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(),
                ClaimStatus.REJECTED, "done", List.of(), review.reason(),
                claim.version() + 1, claim.submittedAt(), Instant.now(), claim.previousApplicationId());
        save(rejected);
        return rejected;
    }

    public int expireStale(Instant now) {
        return repository.expireBefore(now.minusSeconds(PENDING_CONDITIONS_DAYS * 24 * 3600));
    }

    public Claim require(String claimId) {
        return repository.findById(claimId)
                .orElseThrow(() -> DomainException.badRequest("申请不存在: " + claimId));
    }

    public List<Claim> ofApplicant(String accountId) {
        return repository.findByApplicant(accountId);
    }

    public List<Claim> listForReview(ClaimStatus status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return repository.listForReview(status, (safePage - 1) * safeSize, safeSize);
    }

    public long countForReview(ClaimStatus status) {
        return repository.countForReview(status);
    }

    private void save(Claim claim) {
        if (repository.update(claim) != 1) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
    }

    public record Submission(Claim claim, boolean created) {
    }
}
