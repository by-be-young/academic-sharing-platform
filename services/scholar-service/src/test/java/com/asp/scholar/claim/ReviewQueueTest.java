package com.asp.scholar.claim;

import com.asp.scholar.TestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ReviewQueueTest {

    private static final byte[] PDF = "%PDF-1.4 q".getBytes();

    @TempDir
    Path dir;

    private ClaimRequest req(String scholarId, List<String> evidence) {
        return new ClaimRequest(scholarId, evidence, null, "n", "i", "e@x.org", "s", List.of());
    }

    @Test
    @DisplayName("按状态过滤审核队列，并分页")
    void filterAndPaginate() {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        for (int i = 0; i < 3; i++) {
            svc.claims().submit("acc-" + i, UUID.randomUUID().toString(),
                    req("sch-" + i, List.of(svc.evidence().upload("acc-" + i, "a.pdf", PDF).id())));
        }
        svc.claims().submit("acc-x", UUID.randomUUID().toString(), req("sch-x", List.of()));

        List<Claim> pending = svc.claims().listForReview(ClaimStatus.PENDING_REVIEW, 1, 10);
        assertThat(pending).hasSize(3);
        assertThat(pending).allMatch(c -> c.status() == ClaimStatus.PENDING_REVIEW);

        assertThat(svc.claims().listForReview(ClaimStatus.PENDING_CONDITIONS, 1, 10)).hasSize(1);
        assertThat(svc.claims().countForReview(ClaimStatus.PENDING_CONDITIONS)).isEqualTo(1);

        assertThat(svc.claims().listForReview(ClaimStatus.PENDING_REVIEW, 1, 2)).hasSize(2);
        assertThat(svc.claims().listForReview(ClaimStatus.PENDING_REVIEW, 2, 2)).hasSize(1);
        assertThat(svc.claims().listForReview(null, 1, 100)).hasSize(4);
    }
}
