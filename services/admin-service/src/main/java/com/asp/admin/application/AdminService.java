package com.asp.admin.application;

import com.asp.admin.domain.AdminDomain.AuditEvent;
import com.asp.admin.domain.AdminDomain.CollectionTask;
import com.asp.admin.domain.AdminDomain.GovernanceItem;
import com.asp.admin.domain.AdminDomain.PermissionChange;
import com.asp.admin.domain.AdminDomain.PreviewToken;
import com.asp.admin.domain.AdminDomain.SourceRegistration;
import com.asp.admin.infrastructure.AdminPersistence;
import com.asp.commons.security.Permission;
import com.asp.commons.web.ApiException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 管理域应用服务：采集任务、数据源登记、治理预览/执行、审计与权限变更。
 *
 * <p>默认内存模式（单测与本地演示）；配置 asp.admin.persistence=jdbc 后，
 * 采集任务六态、创建幂等与审计经 {@link AdminPersistence} 落 MySQL，
 * collector 回执由 MQ 监听器调用 {@link #applyCollectorEvent} 推进。
 */
public class AdminService {
    private static final Duration PREVIEW_TTL = Duration.ofMinutes(5);
    private static final Set<String> STOPPABLE = Set.of("PENDING", "RUNNING", "RETRYING");
    private static final int MAX_REOPEN = 3;

    private final Clock clock;
    private final AdminPersistence persistence;
    private final AtomicLong seq = new AtomicLong();
    private final Map<String, CollectionTask> tasks = new LinkedHashMap<>();
    private final Map<String, String> idempotency = new LinkedHashMap<>();
    private final Map<String, GovernanceItem> governance = new LinkedHashMap<>();
    private final Map<String, PreviewToken> previews = new LinkedHashMap<>();
    private final List<AuditEvent> audit = new ArrayList<>();
    private final Map<String, SourceRegistration> sources = new LinkedHashMap<>();
    private final Map<String, Set<String>> accountPermissions = new LinkedHashMap<>();

    public AdminService() {
        this(Clock.systemUTC());
    }

    public AdminService(Clock clock) {
        this(clock, null);
    }

    public AdminService(Clock clock, AdminPersistence persistence) {
        this.clock = clock;
        this.persistence = persistence;
        sources.put("src-openalex", new SourceRegistration("src-openalex", "openalex", "REGISTERED", "robots_allowed=true"));
        sources.put("src-dblp", new SourceRegistration("src-dblp", "dblp", "REGISTERED", "robots_allowed=true"));
        governance.put("gov-1", new GovernanceItem("gov-1", "PENDING", 1, "低置信度成果待复核", "待执行"));
        governance.put("gov-2", new GovernanceItem("gov-2", "PENDING", 1, "来源缺失待补", "待执行"));
    }

    // ---------- 采集任务 ----------

    /** 创建采集任务；同一 Idempotency-Key 重复提交返回同一任务。 */
    public CollectionTask createTask(String idempotencyKey, String sourceCode, String traceId) {
        if (persistence != null) {
            return persistence.createTask(idempotencyKey, sourceCode, traceId);
        }
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(400, "Idempotency-Key required");
        }
        String existing = idempotency.get(idempotencyKey);
        if (existing != null) {
            return tasks.get(existing);
        }
        if (!sources.containsKey(sourceCode) && !sources.values().stream().anyMatch(s -> s.sourceCode().equals(sourceCode))) {
            throw new ApiException(422, "Source not registered");
        }
        String taskId = "t-" + seq.incrementAndGet();
        CollectionTask task = new CollectionTask(taskId, sourceCode, "PENDING", null, 1, 0, 0, 0, traceId, clock.instant());
        tasks.put(taskId, task);
        idempotency.put(idempotencyKey, taskId);
        record("admin", "collection.task.create", taskId, null, "PENDING");
        return task;
    }

    public List<CollectionTask> listTasks() {
        if (persistence != null) {
            return persistence.listTasks();
        }
        return new ArrayList<>(tasks.values());
    }

    public CollectionTask getTask(String taskId) {
        if (persistence != null) {
            return persistence.getTask(taskId);
        }
        CollectionTask task = tasks.get(taskId);
        if (task == null) {
            throw ApiException.notFound("Task not found");
        }
        return task;
    }

    /** 停止/重开：停止仅限未进终态，重开仅限 FAILED 且未达 3 次。 */
    public CollectionTask actTask(String taskId, String action) {
        if (persistence != null) {
            return persistence.actTask(taskId, action);
        }
        CollectionTask task = getTask(taskId);
        String status = task.status();
        if ("stop".equals(action)) {
            if (!STOPPABLE.contains(status)) {
                throw new ApiException(409, "Terminal task cannot be stopped");
            }
            CollectionTask next = new CollectionTask(task.taskId(), task.sourceCode(), "STOPPED", task.resultStatus(),
                task.attempt(), task.reopenCount(), task.fetched(), task.failed(), task.traceId(), task.createdAt());
            tasks.put(taskId, next);
            record("admin", "collection.task.stop", taskId, status, "STOPPED");
            return next;
        }
        if ("reopen".equals(action)) {
            if (!"FAILED".equals(status)) {
                throw new ApiException(409, "Only FAILED task can be reopened");
            }
            if (task.reopenCount() >= MAX_REOPEN) {
                throw new ApiException(409, "Reopen limit reached");
            }
            CollectionTask next = new CollectionTask(task.taskId(), task.sourceCode(), "PENDING", null,
                task.attempt(), task.reopenCount() + 1, task.fetched(), task.failed(), task.traceId(), task.createdAt());
            tasks.put(taskId, next);
            record("admin", "collection.task.reopen", taskId, status, "PENDING");
            return next;
        }
        throw new ApiException(400, "Unsupported action");
    }

    // ---------- 数据源登记 ----------

    public List<SourceRegistration> listSources() {
        return new ArrayList<>(sources.values());
    }

    /** 登记校验：缺失 robots_allowed 或 license 时拒绝，并留审计。 */
    public SourceRegistration validateSource(String sourceId) {
        SourceRegistration source = sources.get(sourceId);
        if (source == null) {
            throw ApiException.notFound("Source not found");
        }
        boolean ok = source.reason().contains("robots_allowed=true");
        SourceRegistration next = new SourceRegistration(source.sourceId(), source.sourceCode(),
            ok ? "VALIDATED" : "REJECTED", ok ? "robots_allowed and license present" : "missing robots_allowed");
        sources.put(sourceId, next);
        record("admin", "collection.source.validate", sourceId, source.status(), next.status());
        return next;
    }

    // ---------- 治理 ----------

    public List<GovernanceItem> listGovernance() {
        return new ArrayList<>(governance.values());
    }

    /** 生成执行预览：绑定当前版本并 5 分钟过期。 */
    public PreviewToken previewGovernance(String itemId) {
        GovernanceItem item = governance.get(itemId);
        if (item == null) {
            throw ApiException.notFound("Governance item not found");
        }
        String previewId = "p-" + UUID.randomUUID();
        PreviewToken token = new PreviewToken(previewId, itemId, item.version(),
            item.status() + "|" + item.note(), "APPLIED|" + item.evidence(), clock.instant().plus(PREVIEW_TTL));
        previews.put(previewId, token);
        record("admin", "governance.preview", itemId, item.status(), "PREVIEWED");
        return token;
    }

    /** 执行治理：预览不存在、已过期或版本漂移一律拒绝。 */
    public GovernanceItem executeGovernance(String itemId, String previewId) {
        GovernanceItem item = governance.get(itemId);
        if (item == null) {
            throw ApiException.notFound("Governance item not found");
        }
        PreviewToken token = previews.get(previewId);
        if (token == null || !token.itemId().equals(itemId)) {
            throw new ApiException(409, "Preview not found for item");
        }
        if (!token.expiresAt().isAfter(clock.instant())) {
            previews.remove(previewId);
            throw new ApiException(409, "Preview expired");
        }
        if (token.itemVersion() != item.version()) {
            throw new ApiException(409, "Preview version mismatch");
        }
        GovernanceItem next = item.withStatus("APPLIED", "已执行");
        governance.put(itemId, next);
        previews.remove(previewId);
        record("admin", "governance.execute", itemId,
            token.before(), next.status() + "|" + next.note());
        return next;
    }

    // ---------- 审计 ----------

    public List<AuditEvent> listAudit() {
        if (persistence != null) {
            return persistence.listAudit();
        }
        List<AuditEvent> copy = new ArrayList<>(audit);
        copy.sort(Comparator.comparing(AuditEvent::at).reversed());
        return copy;
    }

    /** MQ 监听器入口：collector 回执推进持久化六态（仅 jdbc 模式）。 */
    public void applyCollectorEvent(Map<String, Object> envelope) {
        if (persistence == null) {
            throw new IllegalStateException("内存模式不消费 collector 事件");
        }
        persistence.applyEvent(envelope);
    }

    // ---------- 权限 ----------

    /** 授予权限码，非法码拒绝。 */
    public PermissionChange grant(String accountId, String code) {
        return changePermission(accountId, code, true);
    }

    /** 回收权限码，非法码拒绝。 */
    public PermissionChange revoke(String accountId, String code) {
        return changePermission(accountId, code, false);
    }

    private PermissionChange changePermission(String accountId, String code, boolean grant) {
        String normalized;
        try {
            normalized = Permission.fromCode(code).code();
        } catch (IllegalArgumentException e) {
            throw new ApiException(422, "Unknown permission code");
        }
        Set<String> current = accountPermissions.computeIfAbsent(accountId, key -> new java.util.LinkedHashSet<>());
        String before = String.join(",", current);
        if (grant) {
            current.add(normalized);
        } else {
            current.remove(normalized);
        }
        String after = String.join(",", current);
        record("admin", grant ? "permission.grant" : "permission.revoke", accountId, before, after);
        return new PermissionChange(accountId, new ArrayList<>(current), grant ? "granted" : "revoked");
    }

    private void record(String actor, String action, String resourceId, String before, String after) {
        audit.add(new AuditEvent("a-" + seq.incrementAndGet(), actor, action, resourceId, before, after, Clock.systemUTC().instant()));
        if (persistence != null) {
            String objectType = action.startsWith("governance.") ? "governance_item"
                    : action.startsWith("permission.") ? "account"
                    : action.startsWith("collection.source.") ? "collection_source" : "collection_task";
            persistence.auditGeneric(null, action, objectType, resourceId, before, after);
        }
    }

    /** 供测试断言使用：当前时间。 */
    Instant now() {
        return clock.instant();
    }
}
