package com.asp.scholar.claim;

import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import com.asp.scholar.repo.ClaimRepository;
import com.asp.scholar.util.Ids;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 认领申请与申诉（表 clm_claim_request，request_kind 区分 claim / appeal）。
 *
 * <p>审核轨迹写 clm_claim_review；资格写 clm_portal_grant；
 * 与 database/schema.sql 的列名和枚举取值保持一致。
 */
public class ClaimService {

    public static final long PENDING_CONDITIONS_DAYS = 7L;
    public static final String KIND_CLAIM = "claim";
    public static final String KIND_APPEAL = "appeal";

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
            Claim previous = require(request.previousApplicationId());
            if (previous.status() != ClaimStatus.REJECTED) {
                throw DomainException.badRequest("previousApplicationId 必须指向已驳回申请");
            }
        }

        List<String> missing = new ArrayList<>();
        if (request.evidenceIds() == null || request.evidenceIds().isEmpty()) {
            missing.add("evidence");
        }
        ClaimStatus status = missing.isEmpty() ? ClaimStatus.PENDING_REVIEW : ClaimStatus.PENDING_CONDITIONS;
        Claim claim = new Claim(String.valueOf(Ids.next()), request.scholarId(), accountId, KIND_CLAIM, null,
                status, "normal", List.copyOf(missing), null, 1, Instant.now(), null,
                request.previousApplicationId());
        // 先落申请再绑定材料：clm_claim_material.claim_id 外键指向 clm_claim_request，
        // 顺序颠倒会在强制外键的 MySQL 上触发 DataIntegrityViolationException。
        repository.insert(claim);
        evidence.bindAll(claim.id(), request.evidenceIds());
        repository.saveIdempotent(accountId, idempotencyKey, claim.id());
        return new Submission(claim, true);
    }

    /** 申诉：仅对已驳回/已超期申请，且每申请一次；建 request_kind='appeal' 的新记录。 */
    public Claim submitAppeal(String accountId, String parentClaimId, String reason, List<String> evidenceIds) {
        Claim parent = require(parentClaimId);
        if (!parent.applicantAccountId().equals(accountId)) {
            throw DomainException.selfReview();
        }
        if (parent.status() != ClaimStatus.REJECTED && parent.status() != ClaimStatus.EXPIRED) {
            throw DomainException.badRequest("只有已驳回或已超期的申请可以申诉，当前: "
                    + parent.status().wireName());
        }
        if (reason == null || reason.isBlank()) {
            throw DomainException.badRequest("申诉必须给出理由");
        }
        if (evidenceIds == null || evidenceIds.isEmpty()) {
            throw DomainException.badRequest("申诉至少需要一份材料");
        }
        if (repository.findAppealOf(parentClaimId).isPresent()) {
            throw DomainException.conflict("该申请已提交过申诉，不能重复申诉");
        }
        Claim appeal = new Claim(String.valueOf(Ids.next()), parent.scholarId(), accountId, KIND_APPEAL,
                parent.id(), ClaimStatus.PENDING_REVIEW, "normal", List.of(), null, 1, Instant.now(), null,
                null);
        evidence.bindAll(parent.id(), evidenceIds);
        repository.insertAppeal(appeal, reason);
        return appeal;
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
        Claim updated = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(), claim.requestKind(),
                claim.parentClaimId(), ClaimStatus.PENDING_REVIEW, "normal", List.of(), claim.reviewReason(),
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
        boolean approve = review.approve();
        if (approve && !review.allChecked()) {
            throw DomainException.badRequest("批准前须完成清晰/有效/一致三项核对");
        }
        if (!approve && (review.reason() == null || review.reason().isBlank())) {
            throw DomainException.badRequest("驳回必须给出理由");
        }
        Instant now = Instant.now();
        repository.insertReview(claim.id(), claim.applicantAccountId(), reviewerAccountId,
                approve ? "approved" : "rejected", review.checkClear(), review.checkValid(),
                review.checkConsistent(), review.reason() == null ? "" : review.reason(), now);
        if (approve) {
            grants.grant(claim.id(), claim.applicantAccountId(), claim.scholarId());
        }
        Claim updated = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(), claim.requestKind(),
                claim.parentClaimId(), approve ? ClaimStatus.APPROVED : ClaimStatus.REJECTED, "normal",
                List.of(), review.reason(), claim.version() + 1, claim.submittedAt(), now,
                claim.previousApplicationId());
        save(updated);
        return updated;
    }

    public int expireStale(Instant now) {
        return repository.expireBefore(now.minusSeconds(PENDING_CONDITIONS_DAYS * 24 * 3600));
    }

    public Claim require(String claimId) {
        return repository.findById(claimId)
                .orElseThrow(() -> DomainException.badRequest("申请不存在: " + claimId));
    }

    public List<Claim> ofApplicant(String accountId) {
        return repository.findByApplicant(accountId, KIND_CLAIM);
    }

    public List<Claim> appealsOf(String accountId) {
        return repository.findByApplicant(accountId, KIND_APPEAL);
    }

    public List<Claim> listForReview(ClaimStatus status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return repository.listForReview(status, KIND_CLAIM, (safePage - 1) * safeSize, safeSize);
    }

    public List<Claim> listAppealsForReview(ClaimStatus status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        return repository.listForReview(status, KIND_APPEAL, (safePage - 1) * safeSize, safeSize);
    }

    public long countForReview(ClaimStatus status) {
        return repository.countForReview(status, KIND_CLAIM);
    }

    public long countAppealsForReview(ClaimStatus status) {
        return repository.countForReview(status, KIND_APPEAL);
    }

    private void save(Claim claim) {
        if (repository.update(claim) != 1) {
            throw DomainException.conflict("版本冲突，请刷新后重试");
        }
    }

    public record Submission(Claim claim, boolean created) {
    }
}
