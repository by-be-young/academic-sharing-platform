package com.asp.admin.application;

import com.asp.admin.domain.Models.*;
import com.asp.admin.application.AdminState.TaskEntry;
import com.asp.admin.application.AdminPorts.Store;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;
import static com.asp.admin.domain.AdminProblem.require;

/** 消费冻结 collector 回执：任务版本保证顺序，attempt 隔离重开，分片回执不改权威总数。 */
public final class ReceiptAdapter {
    private final Store store;
    private final ObjectMapper json;
    private final AdminService service;
    public ReceiptAdapter(Store store, ObjectMapper json, AdminService service) {
        this.store = store; this.json = json; this.service = service;
    }
    public boolean accept(JsonNode event) {
        require(event.isObject() && event.path("producer").asText().equals("collector") && event.path("version").asInt() == 1, 40001, "回执信封无效");
        String eventId = text(event, "eventId"), type = text(event, "eventType"), trace = text(event, "traceId");
        fields(event, Set.of("eventId", "eventType", "occurredAt", "producer", "traceId", "version", "payload"));
        Instant occurred = Instant.parse(text(event, "occurredAt"));
        JsonNode p = event.path("payload");
        String taskId = text(p, "taskId");
        long attempt = positive(p, "attempt");
        Set<String> required = new HashSet<>(Set.of("taskId", "attempt"));
        if (!type.equals("collection.shard.reported")) required.add("taskVersion");
        required.addAll(switch (type) {
            case "collection.task.started" -> Set.of("startedAt");
            case "collection.task.progress" -> Set.of("fetched", "failed", "progressUpdatedAt");
            case "collection.task.failed" -> Set.of("reasonCode", "retryable");
            case "collection.task.finished" -> Set.of("resultStatus", "fetched", "failed", "snapshotPaths");
            case "collection.task.stop.ack" -> Set.of("operationId", "stoppedAt");
            case "collection.shard.reported" -> Set.of("shardId", "reportedAt", "status", "fetched", "failed", "checkpoint");
            default -> Set.of();
        });
        fields(p, required);
        return store.transact(s -> {
            var previous = s.seen.get(eventId);
            if (previous != null) {
                require(equal(json.valueToTree(previous), event), 40902, "同事件标识载荷不同");
                return false;
            }
            var entry = s.tasks.get(taskId);
            require(entry != null, 40401, "回执任务不存在");
            var old = entry.value();
            if (attempt < old.attempt()) return false;
            require(attempt == old.attempt(), 40901, "回执尝试无效");
            if (type.equals("collection.shard.reported")) {
                // 分片的 SUCCESS/FAILED 是局部结果，不代表整个任务；粗进度来自 task.progress。
                text(p, "shardId"); Instant.parse(text(p, "reportedAt"));
                require(Set.of("SUCCESS", "FAILED", "STOPPED").contains(text(p, "status")), 40001, "分片状态无效");
                count(p, "fetched"); count(p, "failed");
                s.seen.put(eventId, event); return true;
            }
            require(Set.of("collection.task.started", "collection.task.progress", "collection.task.failed", "collection.task.finished", "collection.task.stop.ack").contains(type), 40001, "不支持的回执类型");
            long version = positive(p, "taskVersion");
            var receipt = Map.of("eventType", type, "payload", p);
            if (version < entry.receiptVersion()) return false;
            if (version == entry.receiptVersion()) {
                require(entry.lastReceipt() != null && equal(json.valueToTree(entry.lastReceipt()), json.valueToTree(receipt)), 40901, "同任务版本回执冲突");
                return false;
            }
            if (Set.of(Status.SUCCESS, Status.FAILED, Status.STOPPED).contains(old.status())) return false;
            Status status = old.status();
            String result = old.resultStatus();
            long fetched = old.fetched(), failed = old.failed();
            Instant updated = occurred;
            var reasons = old.failureReasons();
            var operation = old.operation();
            switch (type) {
                case "collection.task.started" -> {
                    require(status == Status.PENDING || status == Status.RETRYING, 40904, "非法启动回执");
                    Instant.parse(text(p, "startedAt")); status = Status.RUNNING;
                    if (operation != null && operation.action().equals("reopen")) operation = new Operation("reopen", "completed");
                }
                case "collection.task.progress" -> {
                    require(status == Status.RUNNING, 40904, "非法进度回执");
                    fetched = count(p, "fetched"); failed = count(p, "failed");
                    require(fetched >= old.fetched() && failed >= old.failed(), 40901, "进度回退");
                    updated = Instant.parse(text(p, "progressUpdatedAt"));
                }
                case "collection.task.failed" -> {
                    require(status == Status.RUNNING || status == Status.RETRYING, 40904, "非法失败回执");
                    require(p.path("retryable").isBoolean(), 40001, "retryable必填");
                    status = p.path("retryable").asBoolean() ? Status.RETRYING : Status.FAILED;
                    reasons = List.of(text(p, "reasonCode").matches("[A-Z0-9_]{1,64}") ? p.path("reasonCode").asText() : "COLLECTOR_FAILED");
                }
                case "collection.task.finished" -> {
                    require(status == Status.RUNNING, 40904, "非法完成回执");
                    require(p.has("resultStatus") && (p.get("resultStatus").isNull() || Set.of("complete", "partial_success").contains(p.get("resultStatus").asText())), 40001, "结果字段无效");
                    fetched = count(p, "fetched"); failed = count(p, "failed");
                    require(p.path("snapshotPaths").isArray(), 40001, "快照列表必填");
                    status = Status.SUCCESS;
                    result = p.get("resultStatus").isNull() ? null : p.get("resultStatus").asText();
                }
                case "collection.task.stop.ack" -> {
                    require(entry.operationId() != null && entry.operationId().equals(text(p, "operationId")), 40901, "停止确认不匹配");
                    updated = Instant.parse(text(p, "stoppedAt")); status = Status.STOPPED;
                    operation = new Operation("stop", "completed");
                }
                default -> throw new IllegalStateException();
            }
            require(fetched <= Long.MAX_VALUE - failed, 40001, "回执计数超限");
            Task next = new Task(taskId, status, result, fetched + failed, old.total(), fetched, failed, updated,
                    old.downstream(), reasons, Math.max(old.version() + 1, version), old.statusUrl(), old.attempt(), operation);
            s.tasks.put(taskId, new TaskEntry(next, entry.request(), entry.sourceId(), entry.actors(), entry.createdAt(), version, entry.operationId(), receipt));
            s.seen.put(eventId, event);
            service.audit(s, null, type, "task", taskId, Map.of("status", old.status().name()), Map.of("status", next.status().name()), "success", trace);
            return true;
        });
    }
    private static void fields(JsonNode node, Set<String> required) {
        Set<String> actual = new HashSet<>(); node.fieldNames().forEachRemaining(actual::add);
        require(actual.equals(required), 40001, "回执字段集合无效");
    }
    private static String text(JsonNode value, String field) {
        require(value.path(field).isTextual() && !value.path(field).asText().isBlank(), 40001, "回执字段缺失");
        return value.path(field).asText();
    }
    private static boolean equal(JsonNode left, JsonNode right) {
        // JSON 整数没有 Java int/long 之分；持久化重读后的节点类型变化仍应幂等。
        return left.equals((a, b) -> a.isNumber() && b.isNumber() ? a.decimalValue().compareTo(b.decimalValue()) : a.equals(b) ? 0 : 1, right);
    }
    private static long positive(JsonNode value, String field) { long n = count(value, field); require(n > 0, 40001, "回执版本无效"); return n; }
    private static long count(JsonNode value, String field) {
        require(value.path(field).isIntegralNumber() && value.path(field).canConvertToLong() && value.path(field).asLong() >= 0, 40001, "回执计数无效");
        return value.path(field).asLong();
    }
}
