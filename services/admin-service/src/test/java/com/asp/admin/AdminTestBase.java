package com.asp.admin;

import com.asp.admin.application.*;
import com.asp.admin.application.AdminPorts.*;
import com.asp.admin.application.AdminState.*;
import com.asp.admin.domain.Models.*;
import com.asp.admin.infrastructure.FileStore;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.*;

/** 用实际原子文件事务验证重启与回滚，不以 Map 替身替代持久化行为。 */
class AdminTestBase {
    Path temp;
    ObjectMapper json = new ObjectMapper().registerModule(new JavaTimeModule()).disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    FileStore store;
    Instant now = Instant.parse("2026-12-07T02:00:00Z");
    Clock clock = Clock.fixed(now, ZoneOffset.UTC);
    Actor admin = new Actor("admin", EnumSet.allOf(Permission.class));
    Actor outsider = new Actor("outsider", EnumSet.allOf(Permission.class));
    List<Object> sent = new ArrayList<>();
    boolean available = true;
    boolean failPublish = false;
    AdminService service;
    ReceiptAdapter receipts;
    Impact impact = new Impact(1, 0, 1, List.of("output-1"), Map.of("status", "pending", "password", "never-store-secret",
            "nested", Map.of("access_token", "never-store-token")), Map.of("status", "applied", "email", "private@example.invalid"));
    @BeforeEach void setup() throws Exception {
        // 保留各用例隔离目录供审计，随 target 构建产物统一清理，避免 Windows 临时目录删除竞态。
        temp = Files.createTempDirectory(Files.createDirectories(Path.of("target/test-work")), "admin-");
        store = new FileStore(temp.resolve("state.json"), json);
        var transport = new Transport() {
            public boolean available() { return available; }
            public void publish(Object event) { if (failPublish) throw new com.asp.admin.domain.AdminProblem(50301, "模拟确认失败"); sent.add(event); }
        };
        service = new AdminService(store, transport, (item, change) -> impact, true, json, clock);
        receipts = new ReceiptAdapter(store, json, service);
        store.transact(s -> {
            s.sources.put("synthetic-source", new SourceEntry(new Source("synthetic-source", "合成来源", true, "CC0", 0.5, "cfg-1", "active", "approved"), "synthetic", Set.of("admin")));
            s.items.put("gov-1", new ItemEntry(new Item("gov-1", "duplicate", "pending", "output-1", 1,
                    new Evidence("snapshot", "snapshot-1", "合成依据")), Set.of("admin", "second"), now));
            return null;
        });
    }
    @AfterEach void close() throws Exception { store.close(); }
    TaskRequest request() { return new TaskRequest("synthetic-source", "full", null, null); }
    Task create() { return service.create(admin, request(), "create-key", "trace-create").data(); }
    Change change() { return new Change(1, "correct", "合成纠正", null); }
    Preview preview() { return service.preview(admin, "gov-1", change(), "trace-preview").data(); }
    JsonNode event(Task task, String type, long version, Map<String, Object> fields) {
        Map<String, Object> payload = new LinkedHashMap<>(Map.of("taskId", task.id(), "attempt", task.attempt(), "taskVersion", version));
        payload.putAll(fields);
        return json.valueToTree(Map.of("eventId", "event-" + UUID.randomUUID(), "eventType", "collection.task." + type,
                "producer", "collector", "traceId", "trace-worker", "occurredAt", now.toString(), "version", 1, "payload", payload));
    }
    void started(Task task, long version) { receipts.accept(event(task, "started", version, Map.of("startedAt", now.toString()))); }
}
