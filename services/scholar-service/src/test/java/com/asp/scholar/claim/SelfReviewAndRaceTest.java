package com.asp.scholar.claim;

import com.asp.scholar.TestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SelfReviewAndRaceTest {

    private static final byte[] PDF = "%PDF-1.4 x".getBytes();

    @TempDir
    Path dir;

    @Test
    @DisplayName("申请人自审被拒绝")
    void selfReviewRejected() {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        String evId = svc.evidence().upload("acc-1", "a.pdf", PDF).id();
        ClaimService.Submission s = svc.claims().submit("acc-1", UUID.randomUUID().toString(),
                new ClaimRequest("sch-1", List.of(evId), null, "n", "i", "e@x.org", "s", List.of()));
        assertThatThrownBy(() -> svc.claims().review(s.claim().id(), "acc-1",
                new ClaimReview("approve", "ok", s.claim().version(), true, true, true)))
                .isInstanceOf(DomainException.class)
                .satisfies(e -> assertThat(((DomainException) e).code()).isEqualTo(40301));
    }

    @Test
    @DisplayName("三项核对未全过不得批准")
    void allChecksRequired() {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        String evId = svc.evidence().upload("acc-2", "a.pdf", PDF).id();
        ClaimService.Submission s = svc.claims().submit("acc-2", UUID.randomUUID().toString(),
                new ClaimRequest("sch-2", List.of(evId), null, "n", "i", "e@x.org", "s", List.of()));
        assertThatThrownBy(() -> svc.claims().review(s.claim().id(), "rev",
                new ClaimReview("approve", "ok", s.claim().version(), true, false, true)))
                .isInstanceOf(DomainException.class);
    }

    @Test
    @DisplayName("并发批准同一账号的两个申请，只有一个获得资格（数据库唯一约束）")
    void concurrentGrantsOnlyOneWins() throws Exception {
        TestSupport.Services svc = TestSupport.services(TestSupport.jdbc(), dir);
        ClaimService.Submission a = svc.claims().submit("acc-3", UUID.randomUUID().toString(),
                new ClaimRequest("sch-a", List.of(svc.evidence().upload("acc-3", "a.pdf", PDF).id()), null,
                        "n", "i", "e@x.org", "s", List.of()));
        ClaimService.Submission b = svc.claims().submit("acc-3", UUID.randomUUID().toString(),
                new ClaimRequest("sch-b", List.of(svc.evidence().upload("acc-3", "b.pdf", PDF).id()), null,
                        "n", "i", "e@x.org", "s", List.of()));

        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(2);
        int[] success = {0};
        int[] conflict = {0};
        java.util.function.Function<ClaimService.Submission, Runnable> task = s -> () -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                    svc.claims().review(s.claim().id(), "rev",
                            new ClaimReview("approve", "ok", s.claim().version(), true, true, true));
                    synchronized (success) { success[0]++; }
                } catch (Exception e) {
                    synchronized (conflict) { conflict[0]++; }
                } finally {
                    done.countDown();
                }
        };
        Thread t1 = new Thread(task.apply(a));
        Thread t2 = new Thread(task.apply(b));
        t1.start();
        t2.start();
        start.countDown();
        done.await(10, TimeUnit.SECONDS);

        assertThat(success[0] + conflict[0]).isEqualTo(2);
        assertThat(success[0]).isEqualTo(1);
        assertThat(svc.grants().has("acc-3")).isTrue();
    }
}
