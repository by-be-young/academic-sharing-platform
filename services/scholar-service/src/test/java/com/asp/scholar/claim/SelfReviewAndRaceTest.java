package com.asp.scholar.claim;

import com.asp.scholar.evidence.EvidenceService;
import com.asp.scholar.grant.GrantRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SelfReviewAndRaceTest {

    private static final byte[] PDF = "%PDF-1.4 x".getBytes();

    private ClaimService newService(EvidenceService ev, GrantRegistry grants) {
        return new ClaimService(ev, grants);
    }

    @Test
    @DisplayName("申请人自审被拒绝")
    void selfReviewRejected() {
        EvidenceService ev = new EvidenceService();
        GrantRegistry grants = new GrantRegistry();
        ClaimService service = newService(ev, grants);
        String evId = ev.upload("acc-1", "a.pdf", PDF).id();
        ClaimService.Submission s = service.submit("acc-1", UUID.randomUUID().toString(),
                new ClaimRequest("sch-1", List.of(evId), null, "n", "i", "e@x.org", "s", List.of()));
        assertThatThrownBy(() -> service.review(s.claim().id(), "acc-1",
                new ClaimReview("approve", "ok", s.claim().version(), true, true, true)))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40301));
    }

    @Test
    @DisplayName("三项核对未全过不得批准")
    void allChecksRequired() {
        EvidenceService ev = new EvidenceService();
        ClaimService service = newService(ev, new GrantRegistry());
        String evId = ev.upload("acc-2", "a.pdf", PDF).id();
        ClaimService.Submission s = service.submit("acc-2", UUID.randomUUID().toString(),
                new ClaimRequest("sch-2", List.of(evId), null, "n", "i", "e@x.org", "s", List.of()));
        assertThatThrownBy(() -> service.review(s.claim().id(), "rev",
                new ClaimReview("approve", "ok", s.claim().version(), true, false, true)))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("并发批准同一账号的两个申请，只有一个获得资格")
    void concurrentGrantsOnlyOneWins() throws Exception {
        EvidenceService ev = new EvidenceService();
        GrantRegistry grants = new GrantRegistry();
        ClaimService service = newService(ev, grants);

        ClaimService.Submission a = service.submit("acc-3", UUID.randomUUID().toString(),
                new ClaimRequest("sch-a", List.of(ev.upload("acc-3", "a.pdf", PDF).id()), null,
                        "n", "i", "e@x.org", "s", List.of()));
        ClaimService.Submission b = service.submit("acc-3", UUID.randomUUID().toString(),
                new ClaimRequest("sch-b", List.of(ev.upload("acc-3", "b.pdf", PDF).id()), null,
                        "n", "i", "e@x.org", "s", List.of()));

        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger conflict = new AtomicInteger();
        Runnable r1 = () -> {
            try {
                start.await();
                service.review(a.claim().id(), "rev",
                        new ClaimReview("approve", "ok", a.claim().version(), true, true, true));
                success.incrementAndGet();
            } catch (Exception e) {
                conflict.incrementAndGet();
            }
        };
        Runnable r2 = () -> {
            try {
                start.await();
                service.review(b.claim().id(), "rev",
                        new ClaimReview("approve", "ok", b.claim().version(), true, true, true));
                success.incrementAndGet();
            } catch (Exception e) {
                conflict.incrementAndGet();
            }
        };
        Thread t1 = new Thread(r1);
        Thread t2 = new Thread(r2);
        t1.start();
        t2.start();
        start.countDown();
        t1.join();
        t2.join();

        assertThat(success.get()).isEqualTo(1);
        assertThat(conflict.get()).isEqualTo(1);
        assertThat(grants.has("acc-3")).isTrue();
    }
}
