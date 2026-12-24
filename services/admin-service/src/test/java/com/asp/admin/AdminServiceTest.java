package com.asp.admin;

import com.asp.admin.application.*;
import com.asp.admin.application.AdminState.*;
import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.asp.admin.infrastructure.FileStore;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.nio.file.Files;
import java.time.Duration;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AdminServiceTest extends AdminTestBase {
    private void code(int expected, org.junit.jupiter.api.function.Executable call) { assertEquals(expected, assertThrows(AdminProblem.class, call).code); }
    /** 仅对本次测试新建的 SQLite 库运行跨进程预览、执行与审计核对。 */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable(named="ASP_ADMIN_RUN_MERGE_TEST", matches="true")
    void mergeCommand() throws Exception {
        var path = java.nio.file.Path.of(System.getenv("ASP_ADMIN_ETL_SQLITE"));
        assertFalse(Files.exists(path));
        var root = java.nio.file.Path.of("../../data-plane").toAbsolutePath();
        var python = System.getenv().getOrDefault("ASP_ADMIN_PYTHON", "python");
        var seed = new ProcessBuilder(python, "-").directory(root.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (var input = seed.outputWriter()) {
            input.write("""
                import os
                from pathlib import Path
                from etl.merge.database import Database
                database = Database(Path(os.environ['ASP_ADMIN_ETL_SQLITE']))
                database.initialize_fixture()
                with database.transaction() as db:
                    db.execute("INSERT INTO out_output(id,output_type,title,version) VALUES (1,'paper','A',1),(2,'paper','B',1)")
                    db.execute("INSERT INTO gov_governance_item(id,kind,object_type,object_id,evidence_ref) VALUES (5,'duplicate','output',1,'ref')")
                """);
        }
        assertEquals(0, seed.waitFor());
        var actor = new Actor("8", Set.of(Permission.GOVERN));
        var writer = new com.asp.admin.infrastructure.MergeGovernance(root, python, json);
        var real = new AdminService(store, null, writer, false, json, clock);
        store.transact(s -> {
            for (var id : List.of("1", "2")) {
                String key = id.equals("1") ? "5" : "6";
                s.items.put(key, new ItemEntry(new Item(key, "duplicate", "pending", id, 1,
                        new Evidence("snapshot", "ref", "依据")), Set.of("8"), now));
            }
            return null;
        });
        var value = real.preview(actor, "5", new Change(1, "merge", "重复", "2"), "preview").data();
        var request = new Execute(value.previewId(), 1);
        var result = real.execute(actor, "5", request, "key", "apply").data();
        assertEquals(value.affectedIds(), result.affectedIds());
        assertEquals(result, real.execute(actor, "5", request, "key", "again").data());
        code(40901, () -> real.execute(actor, "5", request, "other", "reject"));
        var row = real.audits(actor, new AuditFilter("apply", null, null, null, null, null, null), 1, 20).items().getFirst();
        assertEquals(result.auditId(), row.id());
        assertEquals("difference=0", row.detail());
    }

    @Test void permissionReplayChecksPayloadAndAuthorization() throws Exception {
        var permissions = new PermissionAdminService((actor, id, value, grant, reason, trace) ->
                new PermissionAdmin.Result(new PermissionReceipt(id, value, grant), !grant, trace));
        var change = new PermissionChange("data:govern", "sensitive-text");
        var original = service.permission(admin, "2", change, true, "key", "first", permissions);
        assertEquals(original, service.permission(admin, "2", change, true, "key", "again", permissions));
        code(40902, () -> service.permission(admin, "3", change, true, "key", "different", permissions));
        code(40301, () -> service.permission(new Actor(admin.accountId(), Set.of()), "2", change, true, "key", "revoked", permissions));
        assertFalse(Files.readString(temp.resolve("state.json")).contains("sensitive-text"));
    }

    @Test void rejectedSelfGrantIsAudited() {
        var permissions = new PermissionAdminService((actor, id, code, grant, reason, trace) -> fail());
        var actor = new Actor("1", EnumSet.allOf(Permission.class));
        code(40301, () -> service.permission(actor, "1", new PermissionChange("claim:review", "private"),
                true, "key", "self", permissions));
        var filter = new AuditFilter("self", null, "account", "1", "rejected", null, null);
        assertEquals(1, service.audits(actor, filter, 1, 20).total());
    }

    @Test void durableAcceptanceOutboxAndIdempotency() throws Exception {
        var task = create();
        assertEquals(Status.PENDING, task.status()); assertNull(task.total()); assertNull(task.resultStatus());
        assertEquals("pending", task.downstream().indexState());
        var replay = service.create(admin, request(), "create-key", "new-trace");
        assertEquals(task, replay.data()); assertEquals("trace-create", replay.traceId());
        code(40902, () -> service.create(admin, new TaskRequest("synthetic-source", "incremental", null, null), "create-key", "trace"));
        failPublish = true; code(50301, service::publishPending);
        assertEquals(1, store.transact(s -> s.outbox.size()).intValue());
        failPublish = false; service.publishPending(); service.publishPending(); assertEquals(1, sent.size());
        var event = json.valueToTree(sent.getFirst());
        assertEquals("cfg-1", event.at("/payload/sourceConfigVersion").asText());
        assertEquals("collection.task.requested", event.path("eventType").asText());
        store.close(); store = new FileStore(temp.resolve("state.json"), json);
        assertEquals(task, store.transact(s -> s.tasks.get(task.id()).value()));
    }
    @Test void failFastBeforeAdmissionAndInvalidParameters() {
        available = false; code(50301, this::create);
        assertEquals(0, store.transact(s -> s.tasks.size()).intValue()); assertEquals(0, store.transact(s -> s.outbox.size()).intValue());
        available = true;
        code(40001, () -> service.create(admin, request(), " ", "trace"));
        code(40001, () -> service.create(admin, new TaskRequest("synthetic-source", "bad", null, null), "key", "trace"));
        code(40001, () -> service.create(admin, new TaskRequest("synthetic-source", "full", now, now.minusSeconds(1)), "key", "trace"));
        code(40401, () -> service.create(admin, new TaskRequest("missing", "full", null, null), "key", "trace"));
        code(40301, () -> service.create(outsider, request(), "key", "trace"));
        store.transact(s -> { s.sources.put("synthetic-source", new SourceEntry(new Source("synthetic-source", "缺项", null, null, null, "cfg-2", "inactive", "pending"), "synthetic", Set.of("admin"))); return null; });
        var validation = service.validateSource(admin, "synthetic-source");
        assertFalse(validation.eligible()); assertEquals(5, validation.reasons().size());
        code(40001, this::create);
    }
    @ParameterizedTest @EnumSource(Permission.class)
    void fourPermissionsStaySeparate(Permission permission) {
        assertEquals(permission, Permission.parse(permission.code));
        var actor = new Actor("admin", Set.of(permission));
        if (permission != Permission.COLLECTION) code(40301, () -> service.create(actor, request(), "k", "t"));
        if (permission != Permission.GOVERN) {
            code(40301, () -> service.items(actor, null, 1, 20));
            code(40301, () -> service.preview(actor, "gov-1", change(), "t"));
            code(40301, () -> service.execute(actor, "gov-1", new Execute("fake", 1), "k", "t"));
            code(40301, () -> service.audits(actor, new AuditFilter(null, null, null, null, null, null, null), 1, 20));
        }
    }
    @Test void queriesFilterBeforePaginationAndValidateBoundaries() {
        var task = create();
        assertEquals(1, service.tasks(admin, "PENDING", 1, 200).total());
        assertEquals(100, service.tasks(admin, null, 1, 200).size());
        assertEquals(0, service.tasks(outsider, null, 1, 20).total());
        assertEquals(0, service.tasks(admin, "FAILED", 1, 20).total());
        assertTrue(service.tasks(admin, null, Integer.MAX_VALUE, 20).items().isEmpty());
        code(40001, () -> service.tasks(admin, "partial_success", 1, 20));
        code(40001, () -> service.tasks(admin, null, 0, 20));
        code(40001, () -> service.sources(admin, 1, 0));
        assertEquals(1, service.sources(admin, 1, 20).total());
        assertTrue(service.sources(outsider, 1, 20).items().isEmpty());
        assertTrue(service.validateSource(admin, "synthetic-source").eligible());
        code(40401, () -> service.validateSource(admin, "missing"));
        code(40301, () -> service.validateSource(outsider, "synthetic-source"));
        code(40401, () -> service.getTask(admin, "missing"));
        code(40301, () -> service.getTask(outsider, task.id()));
        code(40001, () -> Permission.parse("admin:all"));
        assertTrue(service.items(admin, "applied", 1, 20).items().isEmpty());
        assertTrue(service.items(outsider, null, 1, 20).items().isEmpty());
        code(40001, () -> service.items(admin, "bad", 1, 20));
        code(40401, () -> service.preview(admin, "missing", change(), "t"));
    }
    @Test void previewReadOnlyVersionInvalidationActorBindingAndOneExecution() throws Exception {
        var before = service.items(admin, null, 1, 20);
        code(40301, () -> service.preview(outsider, "gov-1", change(), "denied"));
        var preview = preview();
        // 每次签发的预览编号独立，影响范围应完全一致。
        var repeated = preview();
        assertEquals(preview.affectedIds(), repeated.affectedIds());
        assertEquals(preview.affectedOutputs(), repeated.affectedOutputs());
        assertEquals(preview.affectedScholars(), repeated.affectedScholars());
        assertEquals(preview.affectedSearch(), repeated.affectedSearch());
        assertEquals(before, service.items(admin, null, 1, 20));
        assertEquals(impact.outputs(), preview.affectedOutputs());
        assertEquals(impact.scholars(), preview.affectedScholars());
        assertEquals(impact.search(), preview.affectedSearch());
        assertEquals("pending", service.items(admin, null, 1, 20).items().getFirst().status());
        var execute = new Execute(preview.previewId(), 1);
        code(40301, () -> service.execute(new Actor("second", Set.of(Permission.GOVERN)), "gov-1", execute, "k", "t"));
        code(40301, () -> service.execute(outsider, "gov-1", execute, "k", "t"));
        code(40901, () -> service.execute(admin, "gov-1", new Execute("forged", 1), "k", "t"));
        code(40901, () -> service.execute(admin, "gov-1", new Execute(preview.previewId(), 2), "k", "t"));
        var result = service.execute(admin, "gov-1", execute, "execute-key", "trace-execute");
        assertEquals(preview.affectedIds(), result.data().affectedIds());
        assertEquals(2, result.data().version());
        assertEquals(result, service.execute(admin, "gov-1", execute, "execute-key", "other-trace"));
        code(40901, () -> service.execute(admin, "gov-1", execute, "new-key", "t"));
        code(40902, () -> service.execute(admin, "gov-1", new Execute(preview.previewId(), 2), "execute-key", "t"));
        var audit = service.audits(admin, new AuditFilter("trace-execute", null, "governance", "gov-1", "success", now, now), 1, 20).items().getFirst();
        assertEquals(result.data().auditId(), audit.id()); assertNotNull(audit.beforeValue()); assertNotNull(audit.afterValue());
        String state = Files.readString(temp.resolve("state.json"));
        assertFalse(state.contains("never-store-secret")); assertFalse(state.contains("private@example.invalid"));
        assertTrue(state.contains("[REDACTED]"));
    }
    @Test void staleSnapshotAndImpactCountsRejectEvenWithSameItemVersion() {
        var p = preview();
        var original = impact;
        impact = new Impact(original.outputs(), original.scholars(), original.search(), original.ids(), Map.of("version", 99), original.after());
        code(40901, () -> service.execute(admin, "gov-1", new Execute(p.previewId(), 1), "k", "t"));
        assertEquals("pending", service.items(admin, null, 1, 20).items().getFirst().status());
        impact = original;
        store.transact(s -> { var old = s.items.get("gov-1"); var i = old.value();
            s.items.put("gov-1", new ItemEntry(new Item(i.id(), i.kind(), i.status(), i.objectId(), 2, i.evidence()), old.actors(), old.createdAt())); return null; });
        code(40901, () -> service.execute(admin, "gov-1", new Execute(p.previewId(), 1), "k", "t"));
    }
    @Test void previewEvidenceTargetRestoreAndProductionFailClosed() {
        code(40001, () -> service.preview(admin, "gov-1", new Change(1, "erase", "x", null), "t"));
        code(40301, () -> service.preview(admin, "gov-1", new Change(1, "merge", "x", "private-output"), "t"));
        assertNotNull(service.preview(admin, "gov-1", new Change(1, "correct", "x", "output-1"), "t"));
        impact = new Impact(0, 0, 0, List.of(), null, null);
        code(40901, () -> service.preview(admin, "gov-1", new Change(1, "restore", "x", null), "t"));
        var p = preview();
        var production = new AdminService(store, new Transport() { public boolean available() { return true; } public void publish(Object e) {} }, (i, c) -> impact, false, json, clock);
        code(50301, () -> production.execute(admin, "gov-1", new Execute(p.previewId(), 1), "k", "t"));
        store.transact(s -> { var old = s.items.get("gov-1"); var i = old.value();
            s.items.put("gov-1", new ItemEntry(new Item(i.id(), i.kind(), i.status(), i.objectId(), 1, null), old.actors(), old.createdAt())); return null; });
        code(40901, this::preview);
    }
    @Test void auditRetentionFilteringAndRedaction() {
        var task = create(); preview();
        store.transact(s -> {
            s.audits.add(new Audit("expired", "old", "system", null, "test", "governance", "gov-1", null, null, null, "success", now.minus(Duration.ofDays(180))));
            s.audits.add(new Audit("kept", "boundary", "system", null, "test", "governance", "gov-1", null, null, null, "success", now.minus(Duration.ofDays(180)).plusNanos(1)));
            s.audits.add(new Audit("hidden", "private", "system", null, "test", "claim", "private", null, null, null, "success", now)); return null;
        });
        assertTrue(service.audits(admin, new AuditFilter("old", null, null, null, null, null, null), 1, 20).items().isEmpty());
        service.archive();
        assertEquals(List.of("expired"), store.transact(s -> s.archivedAudits.stream().map(Audit::id).toList()));
        assertEquals(1, service.audits(admin, new AuditFilter("boundary", null, null, null, null, null, null), 1, 20).total());
        assertTrue(service.audits(outsider, new AuditFilter(null, null, null, null, null, null, null), 1, 20).items().isEmpty());
        assertEquals(1, service.audits(admin, new AuditFilter(null, "admin", "task", task.id(), "accepted", null, null), 1, 20).total());
        assertTrue(service.audits(admin, new AuditFilter(null, "other", null, null, null, null, null), 1, 20).items().isEmpty());
        code(40001, () -> service.audits(admin, new AuditFilter(null, null, null, null, null, now, now.minusSeconds(1)), 1, 20));
        assertEquals("[REDACTED]", Redactor.mask("password=secret"));
        assertNull(Redactor.mask(null));
        assertEquals(List.of("[REDACTED]"), Redactor.mask(List.of("email")));
        assertEquals("[REDACTED]", ((Map<?, ?>) Redactor.mask(Map.of("status", "token@example.invalid"))).get("status"));
    }
    @Test void competingExecutionsAndRollback() throws Exception {
        var p = preview();
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var tasks = List.of((java.util.concurrent.Callable<Integer>) () -> { try { service.execute(admin, "gov-1", new Execute(p.previewId(), 1), "one", "t"); return 200; } catch (AdminProblem e) { return e.status(); } },
                    () -> { try { service.execute(admin, "gov-1", new Execute(p.previewId(), 1), "two", "t"); return 200; } catch (AdminProblem e) { return e.status(); } });
            var results = pool.invokeAll(tasks); var codes = new ArrayList<Integer>(); for (var f : results) codes.add(f.get());
            Collections.sort(codes); assertEquals(List.of(200, 409), codes);
        } finally { pool.shutdownNow(); }
        assertThrows(IllegalStateException.class, () -> store.transact(s -> { s.items.clear(); throw new IllegalStateException(); }));
        assertEquals(1, service.items(admin, null, 1, 20).total());
    }
}
