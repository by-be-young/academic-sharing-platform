package com.asp.scholar.claim;

import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewQueueTest {

    private static final byte[] PDF = "%PDF-1.4 q".getBytes();

    private ClaimService service(EvidenceService ev) {
        return new ClaimService(ev, new GrantRegistry());
    }

    private ClaimRequest req(String scholarId, List<String> evidence) {
        return new ClaimRequest(scholarId, evidence, null, "n", "i", "e@x.org", "s", List.of());
    }

    @Test
    @DisplayName("按状态过滤审核队列，并分页")
    void filterAndPaginate() {
        EvidenceService ev = new EvidenceService();
        ClaimService svc = service(ev);
        for (int i = 0; i < 3; i++) {
            svc.submit("acc-" + i, UUID.randomUUID().toString(),
                    req("sch-" + i, List.of(ev.upload("acc-" + i, "a.pdf", PDF).id())));
        }
        svc.submit("acc-x", UUID.randomUUID().toString(), req("sch-x", List.of()));

        List<Claim> pending = svc.listForReview(ClaimStatus.PENDING_REVIEW, 1, 10);
        assertThat(pending).hasSize(3);
        assertThat(pending).allMatch(c -> c.status() == ClaimStatus.PENDING_REVIEW);

        List<Claim> conditions = svc.listForReview(ClaimStatus.PENDING_CONDITIONS, 1, 10);
        assertThat(conditions).hasSize(1);
        assertThat(svc.countForReview(ClaimStatus.PENDING_CONDITIONS)).isEqualTo(1);

        List<Claim> firstPage = svc.listForReview(ClaimStatus.PENDING_REVIEW, 1, 2);
        List<Claim> secondPage = svc.listForReview(ClaimStatus.PENDING_REVIEW, 2, 2);
        assertThat(firstPage).hasSize(2);
        assertThat(secondPage).hasSize(1);
        assertThat(svc.listForReview(null, 1, 100)).hasSize(4);
    }
}
