package com.asp.admin;

import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ReceiptAdapterTest extends AdminTestBase {
    private void code(int expected, org.junit.jupiter.api.function.Executable call) { assertEquals(expected, assertThrows(AdminProblem.class, call).code); }
    @Test void retryingIsNotFailedAndPartialResultIsPreserved() {
        var task = create(); started(task, 2);
        assertEquals(Status.RUNNING, service.getTask(admin, task.id()).status());
        var retry = event(task, "failed", 3, Map.of("reasonCode", "TEMP", "retryable", true));
        assertTrue(receipts.accept(retry)); assertFalse(receipts.accept(retry));
        assertEquals(Status.RETRYING, service.getTask(admin, task.id()).status());
        started(task, 4);
        var progress = event(task, "progress", 5, Map.of("fetched", 2, "failed", 1, "progressUpdatedAt", now.toString()));
        receipts.accept(progress);
        receipts.accept(event(task, "finished", 6, Map.of("resultStatus", "partial_success", "fetched", 2, "failed", 1, "snapshotPaths", List.of("synthetic/one.json"))));
        var done = service.getTask(admin, task.id());
        assertEquals(Status.SUCCESS, done.status()); assertEquals("partial_success", done.resultStatus());
        assertEquals(3, done.processed()); assertEquals("pending", done.downstream().indexState());
        assertFalse(receipts.accept(event(task, "stop.ack", 7, Map.of("operationId", "forged", "stoppedAt", now.toString()))));
        assertEquals(Status.SUCCESS, service.getTask(admin, task.id()).status());
        code(40904, () -> service.action(admin, task.id(), new TaskAction("stop", done.version(), "stop"), "stop", "t"));
    }
    @Test void stopWaitsForWorkerAndReopenSeparatesAttempts() {
        var task = create(); started(task, 2);
        var running = service.getTask(admin, task.id());
        var accepted = service.action(admin, task.id(), new TaskAction("stop", running.version(), "stop"), "stop", "t");
        assertEquals(Status.RUNNING, accepted.data().status()); assertEquals("accepted", accepted.data().operation().state());
        assertEquals(accepted, service.action(admin, task.id(), new TaskAction("stop", running.version(), "stop"), "stop", "new-trace"));
        String op = store.transact(s -> s.tasks.get(task.id()).operationId());
        code(40901, () -> receipts.accept(event(task, "stop.ack", 4, Map.of("operationId", "wrong", "stoppedAt", now.toString()))));
        receipts.accept(event(task, "stop.ack", 4, Map.of("operationId", op, "stoppedAt", now.toString())));
        assertEquals(Status.STOPPED, service.getTask(admin, task.id()).status());
        assertEquals("completed", service.getTask(admin, task.id()).operation().state());
        code(40904, () -> service.action(admin, task.id(), new TaskAction("reopen", 4, "reopen"), "reopen", "t"));
    }
    @Test void terminalFailureReopensAndOldAttemptCannotOverwrite() {
        var task = create(); started(task, 2);
        receipts.accept(event(task, "failed", 3, Map.of("reasonCode", "PERMANENT", "retryable", false)));
        var failed = service.getTask(admin, task.id()); assertEquals(Status.FAILED, failed.status());
        var reopened = service.action(admin, task.id(), new TaskAction("reopen", failed.version(), "reopen"), "reopen", "t").data();
        assertEquals(Status.PENDING, reopened.status()); assertEquals(2, reopened.attempt());
        assertFalse(receipts.accept(event(task, "finished", 99, Map.of("resultStatus", "complete", "fetched", 99, "failed", 0, "snapshotPaths", List.of()))));
        started(reopened, 5);
        assertEquals("completed", service.getTask(admin, task.id()).operation().state());
        var completed = new LinkedHashMap<String, Object>(); completed.put("resultStatus", null); completed.put("fetched", 0); completed.put("failed", 0); completed.put("snapshotPaths", List.of());
        receipts.accept(event(reopened, "finished", 6, completed));
        assertNull(service.getTask(admin, task.id()).resultStatus());
    }
    @Test void oldVersionsDuplicatesAndMalformedReceipts() {
        var task = create();
        var start = event(task, "started", 2, Map.of("startedAt", now.toString())); receipts.accept(start);
        var sameVersion = start.deepCopy(); ((ObjectNode) sameVersion).put("eventId", "another"); assertFalse(receipts.accept(sameVersion));
        var conflict = start.deepCopy(); ((ObjectNode) conflict.withObject("payload")).put("startedAt", now.plusSeconds(1).toString());
        code(40902, () -> receipts.accept(conflict));
        ((ObjectNode) conflict).put("eventId", "different-id"); code(40901, () -> receipts.accept(conflict));
        assertFalse(receipts.accept(event(task, "started", 1, Map.of("startedAt", now.toString()))));
        var future = event(task, "started", 3, Map.of("attempt", 2, "startedAt", now.toString())); code(40901, () -> receipts.accept(future));
        var unknown = event(task, "started", 3, Map.of("taskId", "missing", "startedAt", now.toString())); code(40401, () -> receipts.accept(unknown));
        code(40904, () -> started(task, 3));
        code(40001, () -> receipts.accept(event(task, "unknown", 3, Map.of())));
        var wrongProducer = start.deepCopy(); ((ObjectNode) wrongProducer).put("producer", "caller"); code(40001, () -> receipts.accept(wrongProducer));
        code(40001, () -> receipts.accept(event(task, "progress", 3, Map.of("fetched", -1, "failed", 0, "progressUpdatedAt", now.toString()))));
        code(40001, () -> receipts.accept(event(task, "finished", 3, Map.of("resultStatus", "invented", "fetched", 0, "failed", 0, "snapshotPaths", List.of()))));
        var progress = event(task, "progress", 3, Map.of("fetched", 3, "failed", 0, "progressUpdatedAt", now.toString())); receipts.accept(progress);
        code(40901, () -> receipts.accept(event(task, "progress", 4, Map.of("fetched", 1, "failed", 0, "progressUpdatedAt", now.toString()))));
    }
    @Test void shardReceiptsDoNotReplaceTaskStateOrDoubleCount() {
        var task = create(); started(task, 2);
        var event = event(task, "progress", 3, Map.of("fetched", 2, "failed", 0, "progressUpdatedAt", now.toString()));
        ((ObjectNode) event).put("eventType", "collection.shard.reported");
        var p = (ObjectNode) event.path("payload"); p.remove("taskVersion"); p.remove("progressUpdatedAt");
        p.put("shardId", "page-1"); p.put("reportedAt", now.toString()); p.put("status", "SUCCESS"); p.putNull("checkpoint");
        assertTrue(receipts.accept(event)); assertFalse(receipts.accept(event));
        assertEquals(0, service.getTask(admin, task.id()).fetched());
        assertEquals(Status.RUNNING, service.getTask(admin, task.id()).status());
    }
    @Test void invalidActionsAndPermissionFailures() {
        var task = create();
        code(40001, () -> service.action(admin, task.id(), new TaskAction("delete", 1, "x"), "k", "t"));
        code(40901, () -> service.action(admin, task.id(), new TaskAction("stop", 9, "x"), "k", "t"));
        code(40301, () -> service.action(outsider, task.id(), new TaskAction("stop", 1, "x"), "k", "t"));
        available = false; code(50301, () -> service.action(admin, task.id(), new TaskAction("stop", 1, "x"), "k", "t"));
        available = true;
        receipts.accept(event(task, "started", 2, Map.of("startedAt", now.toString())));
        receipts.accept(event(task, "finished", 3, Map.of("resultStatus", "complete", "fetched", 1, "failed", 0, "snapshotPaths", List.of())));
        assertEquals("complete", service.getTask(admin, task.id()).resultStatus());
    }
}
