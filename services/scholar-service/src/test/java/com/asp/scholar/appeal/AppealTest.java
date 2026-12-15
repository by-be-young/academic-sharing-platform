package com.asp.scholar.appeal;

import com.asp.scholar.TestSupport;
import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimRequest;
import com.asp.scholar.claim.ClaimReview;
import com.asp.scholar.claim.ClaimStatus;
import com.asp.scholar.claim.DomainException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppealTest {

    private static final String ACC = "1201";
    private static final String REV = "9201";
    private static final byte[] PDF = "%PDF-1.4 a".getBytes();

    @TempDir
    Path dir;

    private TestSupport.Services svc;

    @BeforeEach
    void setUp() {
        svc = TestSupport.services(TestSupport.jdbc(), dir);
    }

    private Claim rejectedClaim(String account, String scholar) {
        String evId = svc.evidence().upload(account, "a.pdf", PDF).id();
        Claim claim = svc.claims().submit(account, UUID.randomUUID().toString(),
                new ClaimRequest(scholar, List.of(evId), null, "n", "i", "e@x.org", "s", List.of())).claim();
        return svc.claims().review(claim.id(), REV,
                new ClaimReview("reject", "材料不清晰", claim.version(), true, true, true));
    }

    @Test
    @DisplayName("已驳回申请可申诉，通过后授予资格")
    void appealApprovedGrants() {
        Claim rejected = rejectedClaim(ACC, "2201");
        String evId = svc.evidence().upload(ACC, "b.pdf", PDF).id();
        ClaimAppealView view = svc.appeals().request(ACC, rejected.id(),
                new ClaimAppealRequest(rejected.version(), "补充机构证明", List.of(evId)));
        assertThat(view.status()).isEqualTo("pending_review");
        assertThat(view.claimId()).isEqualTo(rejected.id());

        ClaimAppealView reviewed = svc.appeals().review(view.id(), "9202",
                new ClaimReview("approve", "材料核验通过", view.version(), true, true, true));
        assertThat(reviewed.status()).isEqualTo("approved");
        assertThat(svc.grants().has(ACC)).isTrue();
    }

    @Test
    @DisplayName("同一申请只能申诉一次")
    void onlyOneAppealPerClaim() {
        Claim rejected = rejectedClaim(ACC, "2202");
        String ev1 = svc.evidence().upload(ACC, "b.pdf", PDF).id();
        svc.appeals().request(ACC, rejected.id(),
                new ClaimAppealRequest(rejected.version(), "理由一", List.of(ev1)));
        String ev2 = svc.evidence().upload(ACC, "c.pdf", PDF).id();
        assertThatThrownBy(() -> svc.appeals().request(ACC, rejected.id(),
                new ClaimAppealRequest(rejected.version(), "理由二", List.of(ev2))))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40901));
    }

    @Test
    @DisplayName("未驳回/未超期的申请不能申诉")
    void cannotAppealPendingClaim() {
        String evId = svc.evidence().upload(ACC, "a.pdf", PDF).id();
        Claim pending = svc.claims().submit(ACC, UUID.randomUUID().toString(),
                new ClaimRequest("2203", List.of(evId), null, "n", "i", "e@x.org", "s", List.of())).claim();
        assertThatThrownBy(() -> svc.appeals().request(ACC, pending.id(),
                new ClaimAppealRequest(pending.version(), "不服", List.of(evId))))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("申诉人不得自审")
    void selfReviewRejected() {
        Claim rejected = rejectedClaim(ACC, "2204");
        String evId = svc.evidence().upload(ACC, "b.pdf", PDF).id();
        ClaimAppealView view = svc.appeals().request(ACC, rejected.id(),
                new ClaimAppealRequest(rejected.version(), "不服", List.of(evId)));
        assertThatThrownBy(() -> svc.appeals().review(view.id(), ACC,
                new ClaimReview("approve", "ok", view.version(), true, true, true)))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40301));
    }

    @Test
    @DisplayName("申诉审核队列按状态过滤")
    void listForReview() {
        Claim rejected = rejectedClaim(ACC, "2205");
        String evId = svc.evidence().upload(ACC, "b.pdf", PDF).id();
        svc.appeals().request(ACC, rejected.id(),
                new ClaimAppealRequest(rejected.version(), "不服", List.of(evId)));
        assertThat(svc.appeals().listForReview(ClaimStatus.PENDING_REVIEW, 1, 10)).hasSize(1);
        assertThat(svc.appeals().countForReview(ClaimStatus.PENDING_REVIEW)).isEqualTo(1);
        assertThat(svc.appeals().mine(ACC)).hasSize(1);
    }
}
