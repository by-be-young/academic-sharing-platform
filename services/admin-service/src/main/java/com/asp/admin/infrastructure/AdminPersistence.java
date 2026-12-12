package com.asp.admin.infrastructure;

import com.asp.admin.domain.AdminDomain.AuditEvent;
import com.asp.admin.domain.AdminDomain.CollectionTask;
import com.asp.commons.web.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 采集任务与审计的 MySQL 持久化（C1-10 GAP-04 最小闭环）。
 *
 * <p>表：col_task / col_task_log / sys_audit_log / evt_outbox / evt_consumed，
 * 以及隔离库辅助表 adm_task_idempotency（创建幂等键）。状态存储小写、接口返回大写，
 * 与冻结基线 col_task 注释一致。任务创建/停止与 Outbox 事件同事务提交，
 * 发布由 data-plane outbox_relay 统一承担。
 *
 * <p>六态推进只消费 collector 回执（started/progress/finished/failed/shard.reported/stop.ack），
 * 先核对 attempt 与状态机迁移表，再落库；eventId 幂等记 evt_consumed。
 */
public class AdminPersistence {

    private static final Set<String> STOPPABLE = Set.of("PENDING", "RUNNING", "RETRYING");
    private static final int MAX_REOPEN = 3;
    private static final String CONSUMER_CODE = "admin";

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper json;
    private final Clock clock;
    private final AtomicLong seq = new AtomicLong();

    public AdminPersistence(JdbcTemplate jdbc, TransactionTemplate tx, ObjectMapper json, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.json = json;
        this.clock = clock;
    }

    private long nextId() {
        return clock.millis() * 1000 + seq.incrementAndGet() % 1000;
    }

    private static String eventId() {
        return "evt_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }

    private static String upper(String status) {
        return status == null ? null : status.toUpperCase(java.util.Locale.ROOT);
    }

    private static String lower(String status) {
        return status == null ? null : status.toLowerCase(java.util.Locale.ROOT);
    }

    private final RowMapper<CollectionTask> taskMapper = (rs, i) -> new CollectionTask(
            String.valueOf(rs.getLong("id")),
            rs.getString("source_code"),
            upper(rs.getString("status")),
            rs.getString("result_status"),
            rs.getInt("attempt"),
            rs.getInt("reopen_count"),
            rs.getInt("fetched_count"),
            rs.getInt("failed_count"),
            rs.getString("trace_id"),
            rs.getTimestamp("created_at").toInstant());

    private static final String TASK_SELECT = """
            SELECT t.id, s.name AS source_code, t.status, t.result_status, t.attempt,
                   t.fetched_count, t.failed_count, t.created_at,
                   (SELECT COUNT(*) FROM sys_audit_log a
                     WHERE a.object_type = 'collection_task' AND a.object_id = CAST(t.id AS CHAR)
                       AND a.action = 'collection.task.reopen') AS reopen_count,
                   (SELECT a.trace_id FROM sys_audit_log a
                     WHERE a.object_type = 'collection_task' AND a.object_id = CAST(t.id AS CHAR)
                       AND a.action = 'collection.task.create' ORDER BY a.id LIMIT 1) AS trace_id
            FROM col_task t JOIN col_source s ON s.id = t.source_id
            """;

    // ---------- 创建 / 查询 ----------

    public CollectionTask createTask(String idempotencyKey, String sourceCode, String traceId) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(400, "Idempotency-Key required");
        }
        return tx.execute(status -> {
            List<Long> existing = jdbc.queryForList(
                    "SELECT task_id FROM adm_task_idempotency WHERE idem_key = ?", Long.class, idempotencyKey);
            if (!existing.isEmpty()) {
                return getTask(String.valueOf(existing.get(0)));
            }
            List<Map<String, Object>> sources = jdbc.queryForList(
                    "SELECT id, config_version FROM col_source WHERE name = ? AND status = 'active'", sourceCode);
            if (sources.isEmpty()) {
                throw new ApiException(422, "Source not registered");
            }
            long sourceId = ((Number) sources.get(0).get("id")).longValue();
            String configVersion = String.valueOf(sources.get(0).get("config_version"));
            long taskId = nextId();
            String trace = traceId == null || traceId.isBlank() ? "trace-" + UUID.randomUUID() : traceId;
            Instant now = clock.instant();
            jdbc.update("""
                    INSERT INTO col_task (id, source_id, status, attempt, created_at, version)
                    VALUES (?, ?, 'pending', 1, ?, 1)""",
                    taskId, sourceId, Timestamp.from(now));
            jdbc.update("INSERT INTO adm_task_idempotency (idem_key, task_id, created_at) VALUES (?, ?, ?)",
                    idempotencyKey, taskId, Timestamp.from(now));
            audit(trace, "collection.task.create", String.valueOf(taskId), null, "PENDING");
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("taskId", String.valueOf(taskId));
            payload.put("attempt", 1);
            payload.put("taskVersion", 1);
            payload.put("sourceId", String.valueOf(sourceId));
            payload.put("sourceCode", sourceCode);
            payload.put("sourceConfigVersion", configVersion);
            payload.put("params", Map.of());
            payload.put("requestedBy", "admin");
            outbox(trace, "collection.task.requested", String.valueOf(taskId), 1, payload);
            return getTask(String.valueOf(taskId));
        });
    }

    public List<CollectionTask> listTasks() {
        return jdbc.query(TASK_SELECT + " ORDER BY t.created_at, t.id", taskMapper);
    }

    public CollectionTask getTask(String taskId) {
        List<CollectionTask> rows = jdbc.query(TASK_SELECT + " WHERE t.id = ?", taskMapper, Long.parseLong(taskId));
        if (rows.isEmpty()) {
            throw ApiException.notFound("Task not found");
        }
        return rows.get(0);
    }

    // ---------- 停止 / 重开 ----------

    public CollectionTask actTask(String taskId, String action) {
        return tx.execute(status -> {
            CollectionTask task = getTask(taskId);
            long id = Long.parseLong(taskId);
            String trace = task.traceId() == null ? "trace-" + UUID.randomUUID() : task.traceId();
            long version = currentVersion(id);
            if ("stop".equals(action)) {
                if (!STOPPABLE.contains(task.status())) {
                    throw new ApiException(409, "Terminal task cannot be stopped");
                }
                String operationId = "op-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
                // 契约：收到 stop.ack 才写 STOPPED；此处仅登记人工动作并发指令。
                jdbc.update("""
                        UPDATE col_task SET operation_action = 'stop', operation_state = 'accepted', version = version + 1
                        WHERE id = ?""", id);
                audit(trace, "collection.task.stop", taskId, task.status(), "STOP_ACCEPTED");
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("taskId", taskId);
                payload.put("attempt", task.attempt());
                payload.put("taskVersion", version + 1);
                payload.put("operationId", operationId);
                outbox(trace, "collection.task.stop", taskId, version + 1, payload);
                return getTask(taskId);
            }
            if ("reopen".equals(action)) {
                if (!"FAILED".equals(task.status())) {
                    throw new ApiException(409, "Only FAILED task can be reopened");
                }
                if (task.reopenCount() >= MAX_REOPEN) {
                    throw new ApiException(409, "Reopen limit reached");
                }
                int nextAttempt = task.attempt() + 1;
                jdbc.update("""
                        UPDATE col_task SET status = 'pending', result_status = NULL, attempt = ?,
                            operation_action = 'reopen', operation_state = 'completed',
                            started_at = NULL, finished_at = NULL, failure_reasons = NULL, version = version + 1
                        WHERE id = ?""", nextAttempt, id);
                audit(trace, "collection.task.reopen", taskId, "FAILED", "PENDING");
                Map<String, Object> source = jdbc.queryForMap(
                        "SELECT s.id, s.name, s.config_version FROM col_task t JOIN col_source s ON s.id = t.source_id WHERE t.id = ?", id);
                Map<String, Object> payload = new LinkedHashMap<>();
                payload.put("taskId", taskId);
                payload.put("attempt", nextAttempt);
                payload.put("taskVersion", version + 1);
                payload.put("sourceId", String.valueOf(source.get("id")));
                payload.put("sourceCode", String.valueOf(source.get("name")));
                payload.put("sourceConfigVersion", String.valueOf(source.get("config_version")));
                payload.put("params", Map.of());
                payload.put("requestedBy", "admin");
                outbox(trace, "collection.task.requested", taskId, version + 1, payload);
                return getTask(taskId);
            }
            throw new ApiException(400, "Unsupported action");
        });
    }

    private long currentVersion(long taskId) {
        Long v = jdbc.queryForObject("SELECT version FROM col_task WHERE id = ?", Long.class, taskId);
        return v == null ? 1 : v;
    }

    // ---------- collector 回执推进六态 ----------

    /** 消费一条 collector 事件；eventId 幂等，attempt 与迁移表守卫。 */
    @SuppressWarnings("unchecked")
    public void applyEvent(Map<String, Object> envelope) {
        String eventId = String.valueOf(envelope.get("eventId"));
        String eventType = String.valueOf(envelope.get("eventType"));
        String traceId = String.valueOf(envelope.getOrDefault("traceId", "trace-" + UUID.randomUUID()));
        Map<String, Object> payload = (Map<String, Object>) envelope.get("payload");
        String taskId = String.valueOf(payload.get("taskId"));
        int attempt = ((Number) payload.get("attempt")).intValue();
        long id = Long.parseLong(taskId);

        Boolean done = tx.execute(status -> {
            Integer dup = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM evt_consumed WHERE consumer_code = ? AND event_id = ?",
                    Integer.class, CONSUMER_CODE, eventId);
            if (dup != null && dup > 0) {
                return Boolean.TRUE;
            }
            CollectionTask task = getTask(taskId);
            if (task.attempt() != attempt) {
                // 过期/未来尝试的回执不推进当前状态（契约：先核对当前尝试）。
                markConsumed(eventId, payload);
                return Boolean.TRUE;
            }
            String current = task.status();
            switch (eventType) {
                case "collection.task.started" -> {
                    if (Set.of("PENDING", "RETRYING").contains(current)) {
                        jdbc.update("""
                                UPDATE col_task SET status = 'running', started_at = ?, version = version + 1
                                WHERE id = ?""", Timestamp.from(clock.instant()), id);
                        audit(traceId, "collection.task.started", taskId, current, "RUNNING");
                    }
                }
                case "collection.task.progress" -> {
                    int fetched = ((Number) payload.get("fetched")).intValue();
                    int failed = ((Number) payload.get("failed")).intValue();
                    Instant at = Instant.parse(String.valueOf(payload.get("progressUpdatedAt")));
                    jdbc.update("""
                            UPDATE col_task SET fetched_count = ?, failed_count = ?, progress_updated_at = ?,
                                processed_count = ?, version = version + 1
                            WHERE id = ? AND (progress_updated_at IS NULL OR progress_updated_at < ?)""",
                            fetched, failed, Timestamp.from(at), fetched, id, Timestamp.from(at));
                }
                case "collection.task.finished" -> {
                    if ("RUNNING".equals(current)) {
                        int fetched = ((Number) payload.get("fetched")).intValue();
                        int failed = ((Number) payload.get("failed")).intValue();
                        Object resultStatus = payload.get("resultStatus");
                        jdbc.update("""
                                UPDATE col_task SET status = 'success', result_status = ?, finished_at = ?,
                                    fetched_count = ?, failed_count = ?, processed_count = ?, version = version + 1
                                WHERE id = ?""",
                                resultStatus == null ? null : String.valueOf(resultStatus),
                                Timestamp.from(clock.instant()), fetched, failed, fetched, id);
                        audit(traceId, "collection.task.finished", taskId, current, "SUCCESS");
                    }
                }
                case "collection.task.failed" -> {
                    if (Set.of("RUNNING", "RETRYING").contains(current)) {
                        String reason = String.valueOf(payload.get("reasonCode"));
                        jdbc.update("""
                                UPDATE col_task SET status = 'failed', finished_at = ?, failure_reasons = ?,
                                    version = version + 1 WHERE id = ?""",
                                Timestamp.from(clock.instant()), "[\"" + reason + "\"]", id);
                        audit(traceId, "collection.task.failed", taskId, current, "FAILED");
                    }
                }
                case "collection.shard.reported" -> {
                    String shardId = String.valueOf(payload.get("shardId"));
                    String shardStatus = String.valueOf(payload.get("status"));
                    Object checkpoint = payload.get("checkpoint");
                    jdbc.update("""
                            INSERT INTO col_task_log (task_id, shard_id, status, cursor_value, updated_at)
                            VALUES (?, ?, ?, ?, ?)
                            ON DUPLICATE KEY UPDATE status = VALUES(status), cursor_value = VALUES(cursor_value),
                                updated_at = VALUES(updated_at)""",
                            id, shardId, shardStatus, checkpoint == null ? null : String.valueOf(checkpoint),
                            Timestamp.from(clock.instant()));
                }
                case "collection.task.stop.ack" -> {
                    Map<String, Object> row = jdbc.queryForMap(
                            "SELECT operation_action, operation_state, status FROM col_task WHERE id = ?", id);
                    String opAction = row.get("operation_action") == null ? null : String.valueOf(row.get("operation_action"));
                    String opState = row.get("operation_state") == null ? null : String.valueOf(row.get("operation_state"));
                    String now = upper(String.valueOf(row.get("status")));
                    if ("stop".equals(opAction) && "accepted".equals(opState) && STOPPABLE.contains(now)) {
                        jdbc.update("""
                                UPDATE col_task SET status = 'stopped', operation_state = 'completed',
                                    finished_at = ?, version = version + 1 WHERE id = ?""",
                                Timestamp.from(clock.instant()), id);
                        audit(traceId, "collection.task.stopped", taskId, now, "STOPPED");
                    }
                }
                default -> { }
            }
            markConsumed(eventId, payload);
            return Boolean.TRUE;
        });
        if (!Boolean.TRUE.equals(done)) {
            throw new IllegalStateException("事件处理事务失败: " + eventId);
        }
    }

    private void markConsumed(String eventId, Map<String, Object> payload) {
        Object version = payload.getOrDefault("taskVersion", 1);
        jdbc.update("""
                INSERT IGNORE INTO evt_consumed (consumer_code, event_id, aggregate_version, completed_at)
                VALUES (?, ?, ?, ?)""",
                CONSUMER_CODE, eventId, ((Number) version).longValue(), Timestamp.from(clock.instant()));
    }

    // ---------- 审计 / Outbox ----------

    public void audit(String traceId, String action, String resourceId, String before, String after) {
        String trace = traceId == null || traceId.isBlank() ? "trace-" + UUID.randomUUID() : traceId;
        if (trace.length() > 64) {
            trace = trace.substring(0, 64);
        }
        jdbc.update("""
                INSERT INTO sys_audit_log (id, trace_id, actor_type, actor_id, action, object_type, object_id,
                    detail, before_value, after_value, result, created_at)
                VALUES (?, ?, 'system', NULL, ?, 'collection_task', ?, NULL, ?, ?, 'applied', ?)""",
                nextId(), trace, action, resourceId,
                before == null ? null : "{\"status\":\"" + before + "\"}",
                after == null ? null : "{\"status\":\"" + after + "\"}",
                Timestamp.from(clock.instant()));
    }

    /** 治理/权限等内存域操作的审计落库（object_type 区分）。 */
    public void auditGeneric(String traceId, String action, String objectType, String resourceId,
                             String before, String after) {
        String trace = traceId == null || traceId.isBlank() ? "trace-" + UUID.randomUUID() : traceId;
        if (trace.length() > 64) {
            trace = trace.substring(0, 64);
        }
        jdbc.update("""
                INSERT INTO sys_audit_log (id, trace_id, actor_type, actor_id, action, object_type, object_id,
                    detail, before_value, after_value, result, created_at)
                VALUES (?, ?, 'system', NULL, ?, ?, ?, NULL, ?, ?, 'applied', ?)""",
                nextId(), trace, action, objectType, resourceId,
                before == null ? null : "{\"value\":\"" + before.replace("\"", "'") + "\"}",
                after == null ? null : "{\"value\":\"" + after.replace("\"", "'") + "\"}",
                Timestamp.from(clock.instant()));
    }

    public List<AuditEvent> listAudit() {
        return jdbc.query("""
                SELECT id, action, object_id, before_value, after_value, created_at
                FROM sys_audit_log ORDER BY created_at DESC, id DESC LIMIT 500""",
                (rs, i) -> new AuditEvent(
                        String.valueOf(rs.getLong("id")), "admin", rs.getString("action"),
                        rs.getString("object_id"), rs.getString("before_value"),
                        rs.getString("after_value"), rs.getTimestamp("created_at").toInstant()));
    }

    private void outbox(String traceId, String eventType, String aggregateId, long version,
                        Map<String, Object> payload) {
        try {
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("eventId", eventId());
            envelope.put("eventType", eventType);
            envelope.put("occurredAt", clock.instant().toString());
            envelope.put("producer", "admin");
            envelope.put("traceId", traceId);
            envelope.put("version", 1);
            envelope.put("payload", payload);
            jdbc.update("""
                    INSERT INTO evt_outbox (event_id, aggregate_type, aggregate_id, aggregate_version,
                        event_type, payload, created_at, published_at)
                    VALUES (?, 'collection_task', ?, ?, ?, ?, ?, NULL)""",
                    envelope.get("eventId"), aggregateId, version, eventType,
                    json.writeValueAsString(envelope), Timestamp.from(clock.instant()));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("事件信封序列化失败", e);
        }
    }
}