package com.asp.scholar.claim;

import com.asp.scholar.evidence.Evidence;
import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimFlowTest {

    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    private EvidenceService evidence;
    private GrantRegistry grants;
    private ClaimService service;

    @BeforeEach
    void setUp() {
        evidence = new EvidenceService();
        grants = new GrantRegistry();
        service = new ClaimService(evidence, grants);
    }

    private String ev(String account) {
        Evidence e = evidence.upload(account, "a.pdf", PDF);
        return e.id();
    }

    private ClaimRequest request(String scholarId, List<String> evidenceIds, String previous) {
        return new ClaimRequest(scholarId, evidenceIds, previous, "张三", "某大学",
                "a@example.org", "本人成果", List.of("out-1"));
    }

    @Test
    @DisplayName("材料齐全 -> 待审核；审核通过 -> 已通过并授予资格")
    void happyPath() {
        String evId = ev("acc-1");
        ClaimService.Submission s = service.submit("acc-1", UUID.randomUUID().toString(),
                request("sch-1", List.of(evId), null));
        assertThat(s.created()).isTrue();
        assertThat(s.claim().status()).isEqualTo(ClaimStatus.PENDING_REVIEW);

        Claim approved = service.review(s.claim().id(), "rev-1",
                new ClaimReview("approve", "三项核对通过", s.claim().version(), true, true, true));
        assertThat(approved.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(grants.find("acc-1").scholarId()).isEqualTo("sch-1");
    }

    @Test
    @DisplayName("材料缺失 -> 待补充条件；补件后回到待审核")
    void missingEvidenceThenSupplement() {
        ClaimService.Submission s = service.submit("acc-2", UUID.randomUUID().toString(),
                request("sch-2", List.of(), null));
        assertThat(s.claim().status()).isEqualTo(ClaimStatus.PENDING_CONDITIONS);
        assertThat(s.claim().missingConditions()).containsExactly("evidence");

        Claim after = service.supplement("acc-2", s.claim().id(), List.of(ev("acc-2")));
        assertThat(after.status()).isEqualTo(ClaimStatus.PENDING_REVIEW);
        assertThat(after.missingConditions()).isEmpty();
    }

    @Test
    @DisplayName("驳回需要理由；驳回后可新建申请并关联原申请")
    void rejectThenResubmit() {
        ClaimService.Submission first = service.submit("acc-3", UUID.randomUUID().toString(),
                request("sch-3", List.of(ev("acc-3")), null));
        assertThatThrownBy(() -> service.review(first.claim().id(), "rev-1",
                new ClaimReview("reject", "", first.claim().version(), true, true, true)))
                .isInstanceOf(DomainException.class);

        Claim rejected = service.review(first.claim().id(), "rev-1",
                new ClaimReview("reject", "材料不清晰", first.claim().version(), true, true, true));
        assertThat(rejected.status()).isEqualTo(ClaimStatus.REJECTED);

        ClaimService.Submission second = service.submit("acc-3", UUID.randomUUID().toString(),
                request("sch-3", List.of(ev("acc-3")), rejected.id()));
        assertThat(second.created()).isTrue();
        assertThat(second.claim().previousApplicationId()).isEqualTo(rejected.id());
        assertThat(second.claim().id()).isNotEqualTo(rejected.id());
    }

    @Test
    @DisplayName("previousApplicationId 指向非驳回申请 -> 400")
    void resubmitRequiresRejectedPrevious() {
        ClaimService.Submission first = service.submit("acc-4", UUID.randomUUID().toString(),
                request("sch-4", List.of(ev("acc-4")), null));
        Claim approved = service.review(first.claim().id(), "rev-1",
                new ClaimReview("approve", "ok", first.claim().version(), true, true, true));
        assertThat(approved.status()).isEqualTo(ClaimStatus.APPROVED);
        // 换一个学者提交，携带“已通过”的申请作为前序 —— 应被拒绝
        assertThatThrownBy(() -> service.submit("acc-4", UUID.randomUUID().toString(),
                request("sch-4b", List.of(ev("acc-4")), approved.id())))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("未终结的重复申请合并为已有申请，不新建")
    void duplicatePendingMerged() {
        String evId = ev("acc-7");
        ClaimService.Submission first = service.submit("acc-7", UUID.randomUUID().toString(),
                request("sch-7", List.of(evId), null));
        ClaimService.Submission second = service.submit("acc-7", UUID.randomUUID().toString(),
                request("sch-7", List.of(evId), null));
        assertThat(second.created()).isFalse();
        assertThat(second.claim().id()).isEqualTo(first.claim().id());
    }

    @Test
    @DisplayName("待补充条件超过 7 天转 expired")
    void pendingConditionsExpire() {
        ClaimService.Submission s = service.submit("acc-5", UUID.randomUUID().toString(),
                request("sch-5", List.of(), null));
        int expired = service.expireStale(Instant.now().plus(ClaimService.PENDING_CONDITIONS_TTL).plusSeconds(1));
        assertThat(expired).isEqualTo(1);
        assertThat(service.require(s.claim().id()).status()).isEqualTo(ClaimStatus.EXPIRED);
    }

    @Test
    @DisplayName("同账号同键重放返回原申请，不新建")
    void idempotentReplay() {
        String key = "k-1";
        ClaimService.Submission a = service.submit("acc-6", key, request("sch-6", List.of(ev("acc-6")), null));
        ClaimService.Submission b = service.submit("acc-6", key, request("sch-6", List.of(ev("acc-6")), null));
        assertThat(b.created()).isFalse();
        assertThat(b.claim().id()).isEqualTo(a.claim().id());
    }
}
