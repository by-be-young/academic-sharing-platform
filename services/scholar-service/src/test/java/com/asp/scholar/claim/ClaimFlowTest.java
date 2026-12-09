package com.asp.scholar.claim;

import com.asp.scholar.TestSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClaimFlowTest {

    private static final String ACC = "1001";
    private static final String REV = "9001";
    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    @TempDir
    Path dir;

    private TestSupport.Services svc;

    @BeforeEach
    void setUp() {
        svc = TestSupport.services(TestSupport.jdbc(), dir);
    }

    private String ev(String account) {
        return svc.evidence().upload(account, "a.pdf", PDF).id();
    }

    private ClaimRequest request(String scholarId, List<String> evidenceIds, String previous) {
        return new ClaimRequest(scholarId, evidenceIds, previous, "张三", "某大学",
                "a@example.org", "本人成果", List.of("1"));
    }

    @Test
    @DisplayName("材料齐全 -> 待审核；审核通过 -> 已通过并授予资格")
    void happyPath() {
        ClaimService.Submission s = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2001", List.of(ev(ACC)), null));
        assertThat(s.created()).isTrue();
        assertThat(s.claim().status()).isEqualTo(ClaimStatus.PENDING_REVIEW);
        assertThat(s.claim().requestKind()).isEqualTo("claim");

        Claim approved = svc.claims().review(s.claim().id(), REV,
                new ClaimReview("approve", "三项核对通过", s.claim().version(), true, true, true));
        assertThat(approved.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(svc.grants().find(ACC).scholarId()).isEqualTo("2001");
    }

    @Test
    @DisplayName("材料缺失 -> 待补充条件；补件后回到待审核")
    void missingEvidenceThenSupplement() {
        ClaimService.Submission s = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2002", List.of(), null));
        assertThat(s.claim().status()).isEqualTo(ClaimStatus.PENDING_CONDITIONS);
        assertThat(s.claim().missingConditions()).containsExactly("evidence");

        Claim after = svc.claims().supplement(ACC, s.claim().id(), List.of(ev(ACC)));
        assertThat(after.status()).isEqualTo(ClaimStatus.PENDING_REVIEW);
    }

    @Test
    @DisplayName("驳回需要理由；驳回后可新建申请并关联原申请")
    void rejectThenResubmit() {
        ClaimService.Submission first = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2003", List.of(ev(ACC)), null));
        assertThatThrownBy(() -> svc.claims().review(first.claim().id(), REV,
                new ClaimReview("reject", "", first.claim().version(), true, true, true)))
                .isInstanceOf(DomainException.class);

        Claim rejected = svc.claims().review(first.claim().id(), REV,
                new ClaimReview("reject", "材料不清晰", first.claim().version(), true, true, true));
        assertThat(rejected.status()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(rejected.reviewReason()).isEqualTo("材料不清晰");

        ClaimService.Submission second = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2003", List.of(ev(ACC)), rejected.id()));
        assertThat(second.created()).isTrue();
        assertThat(second.claim().previousApplicationId()).isEqualTo(rejected.id());
    }

    @Test
    @DisplayName("previousApplicationId 指向非驳回申请 -> 400")
    void resubmitRequiresRejectedPrevious() {
        ClaimService.Submission first = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2004", List.of(ev(ACC)), null));
        Claim approved = svc.claims().review(first.claim().id(), REV,
                new ClaimReview("approve", "ok", first.claim().version(), true, true, true));
        assertThatThrownBy(() -> svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2005", List.of(ev(ACC)), approved.id())))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("未终结的重复申请合并为已有申请，不新建")
    void duplicatePendingMerged() {
        String evId = ev(ACC);
        ClaimService.Submission first = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2006", List.of(evId), null));
        ClaimService.Submission second = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2006", List.of(evId), null));
        assertThat(second.created()).isFalse();
        assertThat(second.claim().id()).isEqualTo(first.claim().id());
    }

    @Test
    @DisplayName("待补充条件超过 7 天转 expired")
    void pendingConditionsExpire() {
        ClaimService.Submission s = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                request("2007", List.of(), null));
        int expired = svc.claims().expireStale(Instant.now().plusSeconds(8 * 24 * 3600));
        assertThat(expired).isEqualTo(1);
        assertThat(svc.claims().require(s.claim().id()).status()).isEqualTo(ClaimStatus.EXPIRED);
    }

    @Test
    @DisplayName("同键重放返回原申请，不新建")
    void idempotentReplay() {
        String key = "k-1";
        ClaimService.Submission a = svc.claims().submit(ACC, key, request("2008", List.of(ev(ACC)), null));
        ClaimService.Submission b = svc.claims().submit(ACC, key, request("2008", List.of(ev(ACC)), null));
        assertThat(b.created()).isFalse();
        assertThat(b.claim().id()).isEqualTo(a.claim().id());
    }
}
