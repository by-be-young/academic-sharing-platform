package com.asp.scholar.claim;

import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.Grant;
import com.asp.scholar.grant.GrantRegistry;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 认领申请闭环（SPEC-PORT-001 §2.2）。
 *
 * <p>覆盖：申请快照、补件、驳回后新建申请、三项人工核对、自审回避、
 * 资格唯一（一个账号至多一个有效资格）、待补充条件超期。
 */
public class ClaimService {

    public static final Duration PENDING_CONDITIONS_TTL = Duration.ofDays(7);

    private final EvidenceService evidence;
    private final GrantRegistry grants;
    private final Map<String, Claim> claims = new LinkedHashMap<>();
    private final Map<String, String> idempotency = new LinkedHashMap<>();

    public ClaimService(EvidenceService evidence, GrantRegistry grants) {
        this.evidence = evidence;
        this.grants = grants;
    }

    /** 提交申请：返回 (claim, created)。业务重复合并返回已有申请 created=false。 */
    public synchronized Submission submit(String accountId, String idempotencyKey, ClaimRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw DomainException.badRequest("缺少 Idempotency-Key");
        }
        String replay = idempotency.get(accountId + "|" + idempotencyKey);
        if (replay != null) {
            return new Submission(claims.get(replay), false);
        }
        if (request == null || request.scholarId() == null || request.scholarId().isBlank()) {
            throw DomainException.badRequest("缺少 scholarId");
        }
        if (grants.has(accountId)) {
            throw DomainException.conflict("该账号已有有效门户资格");
        }
        for (Claim existing : claims.values()) {
            if (existing.applicantAccountId().equals(accountId)
                    && existing.scholarId().equals(request.scholarId())
                    && !existing.status().isTerminal()) {
                idempotency.put(accountId + "|" + idempotencyKey, existing.id());
                return new Submission(existing, false);
            }
        }
        if (request.previousApplicationId() != null) {
            Claim previous = claims.get(request.previousApplicationId());
            if (previous == null || previous.status() != ClaimStatus.REJECTED) {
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
        claims.put(id, claim);
        idempotency.put(accountId + "|" + idempotencyKey, id);
        return new Submission(claim, true);
    }

    /** 补件：仅 pending_conditions 可补；补齐后回到待审核。 */
    public synchronized Claim supplement(String accountId, String claimId, List<String> evidenceIds) {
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
        claims.put(claimId, updated);
        return updated;
    }

    /** 审核：自审拒绝、版本竞争 409、非待审核 409、批准须三项核对全过。 */
    public synchronized Claim review(String claimId, String reviewerAccountId, ClaimReview review) {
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
            Grant grant = grants.grant(claim.applicantAccountId(), claim.scholarId());
            Claim approved = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(),
                    ClaimStatus.APPROVED, "done", List.of(), review.reason(),
                    claim.version() + 1, claim.submittedAt(), Instant.now(), claim.previousApplicationId());
            claims.put(claimId, approved);
            return approved;
        }
        if (review.reason() == null || review.reason().isBlank()) {
            throw DomainException.badRequest("驳回必须给出理由");
        }
        Claim rejected = new Claim(claim.id(), claim.scholarId(), claim.applicantAccountId(),
                ClaimStatus.REJECTED, "done", List.of(), review.reason(),
                claim.version() + 1, claim.submittedAt(), Instant.now(), claim.previousApplicationId());
        claims.put(claimId, rejected);
        return rejected;
    }

    /** 待补充条件超期（7 天）转 expired。 */
    public synchronized int expireStale(Instant now) {
        int expired = 0;
        for (Claim c : List.copyOf(claims.values())) {
            if (c.status() == ClaimStatus.PENDING_CONDITIONS
                    && c.submittedAt().plus(PENDING_CONDITIONS_TTL).isBefore(now)) {
                claims.put(c.id(), new Claim(c.id(), c.scholarId(), c.applicantAccountId(),
                        ClaimStatus.EXPIRED, "done", c.missingConditions(), c.reviewReason(),
                        c.version() + 1, c.submittedAt(), now, c.previousApplicationId()));
                expired++;
            }
        }
        return expired;
    }

    public synchronized Claim require(String claimId) {
        Claim c = claims.get(claimId);
        if (c == null) {
            throw DomainException.badRequest("申请不存在: " + claimId);
        }
        return c;
    }

    /** 审核队列：按状态过滤 + 页码分页（页面 08 用）。 */
    public synchronized List<Claim> listForReview(ClaimStatus status, int page, int size) {
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);
        List<Claim> filtered = claims.values().stream()
                .filter(c -> status == null || c.status() == status)
                .toList();
        int from = Math.min((safePage - 1) * safeSize, filtered.size());
        int to = Math.min(from + safeSize, filtered.size());
        return List.copyOf(filtered.subList(from, to));
    }

    public synchronized long countForReview(ClaimStatus status) {
        return claims.values().stream().filter(c -> status == null || c.status() == status).count();
    }

    public synchronized List<Claim> ofApplicant(String accountId) {
        return claims.values().stream().filter(c -> c.applicantAccountId().equals(accountId)).toList();
    }

    public record Submission(Claim claim, boolean created) {
    }
}
