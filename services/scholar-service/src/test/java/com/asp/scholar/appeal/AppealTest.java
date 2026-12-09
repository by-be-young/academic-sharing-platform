package com.asp.scholar.appeal;

import com.asp.scholar.TestSupport;
import com.asp.scholar.claim.Claim;
import com.asp.scholar.claim.ClaimRequest;
import com.asp.scholar.claim.ClaimReview;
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
        return svc.claims().review(claim.id(), "rev-1",
                new ClaimReview("reject", "材料不清晰", claim.version(), true, true, true));
    }

    @Test
    @DisplayName("已驳回申请可申诉，通过后授予资格")
    void appealApprovedGrants() {
        Claim rejected = rejectedClaim("acc-1", "sch-1");
        String evId = svc.evidence().upload("acc-1", "b.pdf", PDF).id();
        ClaimAppeal appeal = svc.appeals().request("acc-1", rejected.id(),
                new ClaimAppealRequest(rejected.version(), "补充机构证明", List.of(evId)));
        assertThat(appeal.status()).isEqualTo(AppealStatus.SUBMITTED);

        ClaimAppeal reviewed = svc.appeals().review(appeal.id(), "rev-2",
                new ClaimReview("approve", "材料核验通过", appeal.version(), true, true, true));
        assertThat(reviewed.status()).isEqualTo(AppealStatus.APPROVED);
        assertThat(svc.grants().has("acc-1")).isTrue();
    }

    @Test
    @DisplayName("同一申请只能申诉一次")
    void onlyOneAppealPerClaim() {
        Claim rejected = rejectedClaim("acc-2", "sch-2");
        String ev1 = svc.evidence().upload("acc-2", "b.pdf", PDF).id();
        svc.appeals().request("acc-2", rejected.id(),
                new ClaimAppealRequest(rejected.version(), "理由一", List.of(ev1)));
        String ev2 = svc.evidence().upload("acc-2", "c.pdf", PDF).id();
        assertThatThrownBy(() -> svc.appeals().request("acc-2", rejected.id(),
                new ClaimAppealRequest(rejected.version(), "理由二", List.of(ev2))))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40901));
    }

    @Test
    @DisplayName("未驳回/未超期的申请不能申诉")
    void cannotAppealPendingClaim() {
        String evId = svc.evidence().upload("acc-3", "a.pdf", PDF).id();
        Claim pending = svc.claims().submit("acc-3", UUID.randomUUID().toString(),
                new ClaimRequest("sch-3", List.of(evId), null, "n", "i", "e@x.org", "s", List.of())).claim();
        assertThatThrownBy(() -> svc.appeals().request("acc-3", pending.id(),
                new ClaimAppealRequest(pending.version(), "不服", List.of(evId))))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("申诉人不得自审")
    void selfReviewRejected() {
        Claim rejected = rejectedClaim("acc-4", "sch-4");
        String evId = svc.evidence().upload("acc-4", "b.pdf", PDF).id();
        ClaimAppeal appeal = svc.appeals().request("acc-4", rejected.id(),
                new ClaimAppealRequest(rejected.version(), "不服", List.of(evId)));
        assertThatThrownBy(() -> svc.appeals().review(appeal.id(), "acc-4",
                new ClaimReview("approve", "ok", appeal.version(), true, true, true)))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40301));
    }

    @Test
    @DisplayName("审核队列按状态过滤")
    void listForReview() {
        Claim rejected = rejectedClaim("acc-5", "sch-5");
        String evId = svc.evidence().upload("acc-5", "b.pdf", PDF).id();
        svc.appeals().request("acc-5", rejected.id(),
                new ClaimAppealRequest(rejected.version(), "不服", List.of(evId)));
        assertThat(svc.appeals().listForReview(AppealStatus.SUBMITTED, 1, 10)).hasSize(1);
        assertThat(svc.appeals().countForReview(AppealStatus.SUBMITTED)).isEqualTo(1);
        assertThat(svc.appeals().mine("acc-5")).hasSize(1);
    }
}
