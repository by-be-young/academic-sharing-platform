package com.asp.scholar.claim;

import com.asp.scholar.TestSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** 持久化证据：重建服务实例（模拟重启）后数据仍在。 */
class PersistenceRestartTest {

    private static final byte[] PDF = "%PDF-1.4 r".getBytes();

    @TempDir
    Path dir;

    @Test
    @DisplayName("重启后申请与资格仍在")
    void dataSurvivesRestart() {
        JdbcTemplate jdbc = TestSupport.jdbc();
        TestSupport.Services first = TestSupport.services(jdbc, dir);
        String evId = first.evidence().upload("acc-1", "a.pdf", PDF).id();
        ClaimService.Submission s = first.claims().submit("acc-1", UUID.randomUUID().toString(),
                new ClaimRequest("sch-1", List.of(evId), null, "n", "i", "e@x.org", "s", List.of()));
        first.claims().review(s.claim().id(), "rev", new ClaimReview("approve", "ok",
                s.claim().version(), true, true, true));

        // 用同一数据库重建服务，等价于进程重启
        TestSupport.Services restarted = TestSupport.services(jdbc, dir);
        Claim reloaded = restarted.claims().require(s.claim().id());
        assertThat(reloaded.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(reloaded.applicantAccountId()).isEqualTo("acc-1");
        assertThat(restarted.grants().has("acc-1")).isTrue();
        assertThat(restarted.claims().ofApplicant("acc-1")).hasSize(1);
    }
}
