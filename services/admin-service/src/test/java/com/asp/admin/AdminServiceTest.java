package com.asp.admin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.asp.admin.application.AdminService;
import com.asp.admin.domain.AdminDomain.AuditEvent;
import com.asp.admin.domain.AdminDomain.CollectionTask;
import com.asp.admin.domain.AdminDomain.GovernanceItem;
import com.asp.admin.domain.AdminDomain.PreviewToken;
import com.asp.commons.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/** C1-09 覆盖：任务幂等与终态保护、治理预览失效、权限码校验与审计前后值。 */
class AdminServiceTest {

    /** 可推进的时钟，用于验证预览 5 分钟过期。 */
    static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-12-09T00:00:00Z");

        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    @Test
    void createTaskIsIdempotentByKey() {
        AdminService service = new AdminService();
        CollectionTask first = service.createTask("k-1", "openalex", "trace-1");
        CollectionTask second = service.createTask("k-1", "openalex", "trace-1");
        assertEquals(first.taskId(), second.taskId());
        assertEquals(1, service.listTasks().size());
    }

    @Test
    void createTaskRejectsUnregisteredSource() {
        AdminService service = new AdminService();
        ApiException error = assertThrows(ApiException.class,
            () -> service.createTask("k-2", "unknown-source", "trace"));
        assertEquals(422, error.status());
    }

    @Test
    void terminalTaskCannotBeStoppedAgain() {
        AdminService service = new AdminService();
        CollectionTask task = service.createTask("k-3", "openalex", "trace");
        service.actTask(task.taskId(), "stop");
        ApiException error = assertThrows(ApiException.class,
            () -> service.actTask(task.taskId(), "stop"));
        assertEquals(409, error.status());
    }

    @Test
    void reopenOnlyFromFailed() {
        AdminService service = new AdminService();
        CollectionTask task = service.createTask("k-4", "openalex", "trace");
        ApiException error = assertThrows(ApiException.class,
            () -> service.actTask(task.taskId(), "reopen"));
        assertEquals(409, error.status());
    }

    @Test
    void previewExpiresAfterFiveMinutes() {
        TestClock clock = new TestClock();
        AdminService service = new AdminService(clock);
        PreviewToken token = service.previewGovernance("gov-1");

        clock.advance(Duration.ofMinutes(5).plusSeconds(1));
        ApiException error = assertThrows(ApiException.class,
            () -> service.executeGovernance("gov-1", token.previewId()));
        assertEquals(409, error.status());
    }

    @Test
    void executeRejectsStalePreviewVersion() {
        AdminService service = new AdminService();
        PreviewToken first = service.previewGovernance("gov-1");
        PreviewToken second = service.previewGovernance("gov-1");

        GovernanceItem applied = service.executeGovernance("gov-1", first.previewId());
        assertEquals("APPLIED", applied.status());

        ApiException error = assertThrows(ApiException.class,
            () -> service.executeGovernance("gov-1", second.previewId()));
        assertEquals(409, error.status());
    }

    @Test
    void permissionCodeMustBeOneOfFour() {
        AdminService service = new AdminService();
        assertEquals("granted", service.grant("acc-1", "collection:manage").action());
        ApiException error = assertThrows(ApiException.class,
            () -> service.grant("acc-1", "collection:everything"));
        assertEquals(422, error.status());
    }

    @Test
    void auditRecordsBeforeAndAfter() {
        AdminService service = new AdminService();
        service.grant("acc-2", "data:govern");
        AuditEvent latest = service.listAudit().get(0);
        assertEquals("permission.grant", latest.action());
        assertTrue(latest.after().contains("data:govern"));
        assertTrue(latest.at() != null);
    }
}
