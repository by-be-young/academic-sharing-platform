package com.asp.admin.application;

import com.asp.admin.domain.AdminProblem;
import com.asp.admin.domain.Models.*;
import com.asp.admin.application.AdminState.*;
import com.asp.admin.application.AdminPorts.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import java.util.function.Function;
import static com.asp.admin.domain.AdminProblem.require;

/** 采集受理、治理骨架和审计应用事务；只按保存的预览执行，不接受临时改写动作。 */
public final class AdminService {
    private final Store store;
    private final Transport transport;
    private final Governance governance;
    private final boolean isolatedGovernance;
    private final ObjectMapper json;
    private final Clock clock;
    private final Duration retention;
    private final Set<String> masked;
    private final PermissionAudits permissionAudits;
    public AdminService(Store store, Transport transport, Governance governance, boolean isolatedGovernance,
                        ObjectMapper json, Clock clock) {
        this(store, transport, governance, isolatedGovernance, json, clock, 180, Set.of(), cutoff -> List.of());
    }
    public AdminService(Store store, Transport transport, Governance governance, boolean isolatedGovernance,
                        ObjectMapper json, Clock clock, int days) {
        this(store, transport, governance, isolatedGovernance, json, clock, days, Set.of(), cutoff -> List.of());
    }
    public AdminService(Store store, Transport transport, Governance governance, boolean isolatedGovernance,
                        ObjectMapper json, Clock clock, int days, Set<String> masked, PermissionAudits permissionAudits) {
        if (days <= 0) throw new IllegalArgumentException("审计保留期须为正数");
        this.retention = Duration.ofDays(days);
        this.masked = masked;
        this.permissionAudits = permissionAudits;
        this.store = store; this.transport = transport; this.governance = governance;
        this.isolatedGovernance = isolatedGovernance; this.json = json; this.clock = clock;
    }
    public static String id() { return UUID.randomUUID().toString(); }
    public static boolean scoped(Set<String> actors, Actor actor) { return actors.contains(actor.accountId()); }
    public Task getTask(Actor actor, String id) {
        actor.require(Permission.COLLECTION);
        return store.transact(s -> task(s, actor, id).value());
    }
    private TaskEntry task(AdminState s, Actor actor, String id) {
        var entry = s.tasks.get(id);
        require(entry != null, 40401, "任务不存在");
        require(scoped(entry.actors(), actor), 40301, "对象权限不足");
        return entry;
    }
    public Page<Task> tasks(Actor actor, String status, int page, int size) {
        actor.require(Permission.COLLECTION);
        require(status == null || Arrays.stream(Status.values()).anyMatch(v -> v.name().equals(status)), 40001, "无效六态");
        return store.transact(s -> page(s.tasks.values().stream().filter(t -> scoped(t.actors(), actor))
                .sorted(Comparator.comparing(TaskEntry::createdAt).reversed().thenComparing(t -> t.value().id()))
                .map(TaskEntry::value).filter(t -> status == null || t.status().name().equals(status)).toList(), page, size));
    }
    public Reply<Task> create(Actor actor, TaskRequest request, String key, String trace) {
        return audited(actor, "collection.create", "source", request.sourceId(), trace, s -> {
            actor.require(Permission.COLLECTION);
            require(request.sourceId() != null && Set.of("full", "incremental").contains(Objects.toString(request.mode(), "")), 40001, "来源与模式必填");
            require(request.windowStart() == null || request.windowEnd() == null || !request.windowEnd().isBefore(request.windowStart()), 40001, "时间范围无效");
            var source = s.sources.get(request.sourceId());
            require(source != null, 40401, "数据源不存在");
            require(scoped(source.actors(), actor), 40301, "对象权限不足");
            return once(s, actor, "create", key, request, Task.class, trace, () -> {
                require(validate(source.value()).eligible(), 40001, "数据源准入条件不满足");
                require(transport.available(), 50301, "消息中间件不可用");
                String id = id();
                Task task = new Task(id, Status.PENDING, null, 0, null, 0, 0, clock.instant(),
                        new Downstream("pending", "pending"), List.of(), 1, "/api/v1/admin/collection/tasks/" + id, 1, null);
                s.tasks.put(id, new TaskEntry(task, request, source.value().id(), source.actors(), clock.instant(), 1, null, null));
                requested(s, task, request, source, actor.accountId(), trace);
                audit(s, actor, "collection.create", "task", id, null, Map.of("status", "PENDING", "version", 1), "accepted", trace);
                return task;
            });
        });
    }
    public Reply<Task> action(Actor actor, String id, TaskAction request, String key, String trace) {
        return audited(actor, "collection.action", "task", id, trace, s -> {
            actor.require(Permission.COLLECTION);
            var entry = task(s, actor, id);
            require(Set.of("stop", "reopen").contains(Objects.toString(request.action(), "")) && request.version() > 0
                    && request.reason() != null && !request.reason().isBlank(), 40001, "动作参数无效");
            return once(s, actor, "action/" + id, key, request, Task.class, trace, () -> {
                var old = entry.value();
                require(old.version() == request.version(), 40901, "任务版本已变化");
                require(transport.available(), 50301, "消息中间件不可用");
                boolean stop = request.action().equals("stop");
                require(stop ? Set.of(Status.PENDING, Status.RUNNING, Status.RETRYING).contains(old.status()) && entry.operationId() == null
                        : old.status() == Status.FAILED, 40904, "非法任务迁移");
                String operationId = id();
                Task updated = new Task(id, stop ? old.status() : Status.PENDING, stop ? old.resultStatus() : null,
                        old.processed(), old.total(), old.fetched(), old.failed(), clock.instant(), old.downstream(),
                        stop ? old.failureReasons() : List.of(), old.version() + 1, old.statusUrl(), old.attempt() + (stop ? 0 : 1),
                        new Operation(request.action(), "accepted"));
                s.tasks.put(id, new TaskEntry(updated, entry.request(), entry.sourceId(), entry.actors(), entry.createdAt(),
                        entry.receiptVersion(), stop ? operationId : null, entry.lastReceipt()));
                if (stop) event(s, "collection.task.stop", Map.of("taskId", id, "attempt", updated.attempt(),
                        "taskVersion", updated.version(), "operationId", operationId), trace);
                else requested(s, updated, entry.request(), s.sources.get(entry.sourceId()), actor.accountId(), trace);
                audit(s, actor, "collection." + request.action(), "task", id,
                        Map.of("status", old.status().name(), "version", old.version()),
                        Map.of("status", updated.status().name(), "version", updated.version()), "accepted", trace);
                return updated;
            });
        });
    }
    private void requested(AdminState s, Task task, TaskRequest request, SourceEntry source, String actor, String trace) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("mode", request.mode()); params.put("windowStart", request.windowStart()); params.put("windowEnd", request.windowEnd());
        event(s, "collection.task.requested", Map.of("taskId", task.id(), "attempt", task.attempt(), "taskVersion", task.version(),
                "sourceId", source.value().id(), "sourceCode", source.sourceCode(), "sourceConfigVersion", source.value().configVersion(),
                "params", params, "requestedBy", actor), trace);
    }
    private void event(AdminState s, String type, Map<String, Object> payload, String trace) {
        String id = id();
        s.outbox.put(id, Map.of("eventId", id, "eventType", type, "occurredAt", clock.instant().toString(),
                "producer", "admin-service", "traceId", trace, "version", 1, "payload", payload));
    }
    /** 发布确认后才删除本地 Outbox；崩溃重投保留原 eventId。 */
    public void publishPending() {
        store.transact(s -> {
            var iterator = s.outbox.entrySet().iterator();
            while (iterator.hasNext()) { transport.publish(iterator.next().getValue()); iterator.remove(); }
            return null;
        });
    }
    public Page<Source> sources(Actor actor, int page, int size) {
        actor.require(Permission.COLLECTION);
        return store.transact(s -> page(s.sources.values().stream().filter(x -> scoped(x.actors(), actor)).map(SourceEntry::value).toList(), page, size));
    }
    public SourceValidation validateSource(Actor actor, String id) {
        actor.require(Permission.COLLECTION);
        return store.transact(s -> {
            var source = s.sources.get(id);
            require(source != null, 40401, "数据源不存在");
            require(scoped(source.actors(), actor), 40301, "对象权限不足");
            return validate(source.value());
        });
    }
    public SourceValidation validateSource(Actor actor, String id, String configVersion) {
        var validation = validateSource(actor, id);
        require(configVersion != null && configVersion.equals(validation.configVersion()), 40901, "配置版本已变化");
        return validation;
    }
    public static SourceValidation validate(Source source) {
        List<String> reasons = new ArrayList<>();
        if (!Boolean.TRUE.equals(source.robotsAllowed())) reasons.add("robots_allowed");
        if (source.license() == null || source.license().isBlank()) reasons.add("license");
        if (source.rateLimit() == null || !Double.isFinite(source.rateLimit()) || source.rateLimit() <= 0 || source.rateLimit() > 1) reasons.add("rate_limit");
        if (!"approved".equals(source.permissionStatus())) reasons.add("permission_status");
        if (!"active".equals(source.status())) reasons.add("status");
        return new SourceValidation(source.id(), source.configVersion(), reasons.isEmpty(), reasons);
    }
    private ItemEntry item(AdminState s, Actor actor, String id) {
        var entry = s.items.get(id);
        require(entry != null, 40401, "治理项不存在");
        require(scoped(entry.actors(), actor), 40301, "对象权限不足");
        return entry;
    }
    public Page<Item> items(Actor actor, String status, int page, int size) {
        actor.require(Permission.GOVERN);
        require(status == null || Set.of("pending", "applied", "rejected").contains(status), 40001, "无效治理状态");
        return store.transact(s -> page(s.items.values().stream().filter(x -> scoped(x.actors(), actor))
                .sorted(Comparator.comparing(ItemEntry::createdAt).thenComparing(x -> x.value().id())).map(ItemEntry::value)
                .filter(x -> status == null || status.equals(x.status())).toList(), page, size));
    }
    public Reply<Preview> preview(Actor actor, String id, Change change, String trace) {
        return audited(actor, "governance.preview", "governance", id, trace, s -> {
            actor.require(Permission.GOVERN);
            var item = item(s, actor, id).value();
            require(change.version() > 0 && Set.of("merge", "correct", "restore").contains(Objects.toString(change.action(), ""))
                    && change.reason() != null && !change.reason().isBlank(), 40001, "治理参数无效");
            require(item.version() == change.version() && item.status().equals("pending"), 40901, "治理版本已变化");
            require(item.evidence() != null, 40901, "缺少治理依据");
            if (change.targetId() != null) {
                // 目标必须由同一作用域中的治理对象提供，防止任意跨对象引用。
                require(s.items.values().stream().anyMatch(x -> x.value().objectId().equals(change.targetId()) && scoped(x.actors(), actor)), 40301, "目标对象权限不足");
            }
            var impact = governance.inspect(item, change);
            require(impact.before() != null || !change.action().equals("restore"), 40901, "缺少恢复依据");
            var preview = new Preview(id(), item.version(), impact.outputs(), impact.scholars(), impact.search(), List.copyOf(impact.ids()));
            s.previews.put(preview.previewId(), new SavedPreview(id, actor.accountId(), change, preview, fingerprint(impact), governance instanceof Writer ? impact : null));
            audit(s, actor, "governance.preview", "governance", id, null, Map.of("version", item.version()), "success", trace);
            return new Reply<>(preview, trace);
        });
    }
    public Reply<Execution> execute(Actor actor, String id, Execute request, String key, String trace) {
        return audited(actor, "governance.execute", "governance", id, trace, s -> {
            actor.require(Permission.GOVERN);
            var entry = item(s, actor, id);
            return once(s, actor, "execute/" + id, key, request, Execution.class, trace, () -> {
                var saved = s.previews.get(request.previewId());
                require(saved != null && saved.itemId().equals(id), 40901, "预览不存在或不属于该治理项");
                require(saved.actorId().equals(actor.accountId()), 40301, "预览操作人不匹配");
                var item = entry.value();
                require(item.status().equals("pending") && item.version() == request.version()
                        && saved.value().version() == request.version(), 40901, "预览已失效，请重新预览");
                if (saved.change().targetId() != null)
                    require(s.items.values().stream().anyMatch(x -> x.value().objectId().equals(saved.change().targetId()) && scoped(x.actors(), actor)), 40301, "目标对象权限已变化");
                Impact impact;
                String auditId;
                if (governance instanceof Writer writer) {
                    require(saved.expected() != null, 40901, "请重新生成事实预览");
                    var applied = writer.apply(item, saved.change(), saved.expected(), actor.accountId(),
                            request.previewId(), fingerprint(List.of(actor.accountId(), id, key)), trace);
                    impact = applied.impact();
                    auditId = applied.auditId();
                } else {
                    require(isolatedGovernance, 50301, "治理事实写入口尚未连接");
                    impact = governance.inspect(item, saved.change());
                    auditId = id();
                }
                require(saved.snapshot().equals(fingerprint(impact)), 40901, "对象快照已变化，请重新预览");
                require(impact.ids().equals(saved.value().affectedIds()) && impact.outputs() == saved.value().affectedOutputs()
                        && impact.scholars() == saved.value().affectedScholars() && impact.search() == saved.value().affectedSearch(), 40901, "影响范围已变化，请重新预览");
                var updated = new Item(id, item.kind(), "applied", item.objectId(), item.version() + 1, item.evidence());
                s.items.put(id, new ItemEntry(updated, entry.actors(), entry.createdAt()));
                s.audits.add(new Audit(auditId, trace, "account", actor.accountId(), "governance." + saved.change().action(),
                        "governance", id, "difference=0", mask(impact.before()), mask(impact.after()), "success", clock.instant()));
                return new Execution(id, updated.version(), auditId, saved.value().affectedIds());
            });
        });
    }
    /** 权限成功审计与角色在同一 JDBC 事务写入，拒绝记录由管理工作集保存。 */
    public Reply<PermissionReceipt> permission(Actor actor, String id, PermissionChange change, boolean grant,
                                               String key, String trace, PermissionAdminService permissions) {
        String action = grant ? "permission.grant" : "permission.revoke";
        return audited(actor, action, "account", id, trace, state -> {
            actor.require(Permission.CONFIGURE);
            // 管理工作集仅保存请求摘要，避免将变更理由作为幂等载荷明文保存。
            return once(state, actor, action, key, fingerprint(List.of(id, change)), PermissionReceipt.class, trace,
                    () -> permissions.change(actor, id, change, grant, trace));
        });
    }
    public Page<Audit> audits(Actor actor, AuditFilter filter, int page, int size) {
        actor.require(Permission.GOVERN); // admin.openapi listAuditEvents 的入口权限。
        require(filter.from() == null || filter.to() == null || !filter.to().isBefore(filter.from()), 40001, "时间范围无效");
        Instant cutoff = clock.instant().minus(retention);
        var permissions = actor.permissions().contains(Permission.CONFIGURE)
                && matches(filter.objectType(), "account") ? permissionAudits.since(cutoff) : List.<Audit>of();
        return store.transact(s -> page(java.util.stream.Stream.concat(
                s.audits.stream().filter(a -> a.createdAt().isAfter(cutoff)), permissions.stream())
                .filter(a -> visible(s, actor, a)).filter(a -> matches(filter.traceId(), a.traceId()) && matches(filter.actorId(), a.actorId())
                        && matches(filter.objectType(), a.objectType()) && matches(filter.objectId(), a.objectId()) && matches(filter.result(), a.result()))
                .filter(a -> filter.from() == null || !a.createdAt().isBefore(filter.from()))
                .filter(a -> filter.to() == null || !a.createdAt().isAfter(filter.to()))
                .sorted(Comparator.comparing(Audit::createdAt).reversed().thenComparing(Audit::id))
                .map(this::sanitized).toList(), page, size));
    }
    private Audit sanitized(Audit row) {
        return new Audit(row.id(), row.traceId(), row.actorType(), row.actorId(), row.action(), row.objectType(),
                row.objectId(), "difference=0".equals(row.detail()) ? row.detail() : null, mask(row.beforeValue()), mask(row.afterValue()), row.result(), row.createdAt());
    }
    private Object mask(Object raw) {
        Object safe = Redactor.mask(raw);
        if (safe instanceof Map<?, ?> fields) fields.keySet().removeAll(masked);
        return safe;
    }
    private int archive(AdminState state, Instant cutoff) {
        int before = state.audits.size();
        state.audits.removeIf(row -> {
            if (row.createdAt().isAfter(cutoff)) return false;
            state.archivedAudits.add(sanitized(row));
            return true;
        });
        return before - state.audits.size();
    }
    /** 在相同持久化事务中将到期记录移入历史分区；调度入口统一由 AuditArchiver 提供。 */
    public int archive() {
        Instant cutoff = clock.instant().minus(retention);
        return store.transact(s -> archive(s, cutoff));
    }
    private boolean visible(AdminState s, Actor actor, Audit a) {
        return switch (a.objectType()) {
            case "account" -> actor.permissions().contains(Permission.CONFIGURE);
            case "governance" -> s.items.containsKey(a.objectId()) && scoped(s.items.get(a.objectId()).actors(), actor);
            case "task" -> actor.permissions().contains(Permission.COLLECTION) && s.tasks.containsKey(a.objectId()) && scoped(s.tasks.get(a.objectId()).actors(), actor);
            case "source" -> actor.permissions().contains(Permission.COLLECTION) && s.sources.containsKey(a.objectId()) && scoped(s.sources.get(a.objectId()).actors(), actor);
            default -> false;
        };
    }
    private static boolean matches(String filter, String value) { return filter == null || filter.equals(value); }
    private String fingerprint(Object value) {
        try {
            byte[] canonical = json.writer().with(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).writeValueAsBytes(value);
            return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(canonical));
        } catch (java.security.NoSuchAlgorithmException | com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException(e); }
    }
    public static <T> Page<T> page(List<T> values, int page, int size) {
        require(page >= 1 && size >= 1, 40001, "分页参数无效");
        int effective = Math.min(size, 100);
        int start = (int) Math.min((long) (page - 1) * effective, values.size());
        return new Page<>(values.subList(start, Math.min(start + effective, values.size())), values.size(), page, effective);
    }
    private <T> Reply<T> once(AdminState s, Actor actor, String operation, String key, Object request, Class<T> type,
                               String trace, java.util.function.Supplier<T> work) {
        require(key != null && !key.isBlank(), 40001, "缺少幂等键");
        String binding = actor.accountId() + "/" + operation + "/" + key;
        String payload = json.valueToTree(request).toString();
        var previous = s.idempotency.get(binding);
        if (previous != null && previous.expiresAt().isAfter(clock.instant())) {
            require(previous.payload().equals(payload), 40902, "同幂等键载荷不同");
            return new Reply<>(json.convertValue(previous.value(), type), previous.traceId());
        }
        T result = work.get();
        s.idempotency.put(binding, new SavedReply(payload, result, trace, clock.instant().plus(Duration.ofHours(24))));
        return new Reply<>(result, trace);
    }
    private <T> T audited(Actor actor, String action, String type, String id, String trace, Function<AdminState, T> work) {
        try { return store.transact(work); }
        catch (AdminProblem e) {
            store.transact(s -> { audit(s, actor, action, type, Objects.toString(id, "unknown"), null, null, "rejected", trace); return null; });
            throw e;
        }
    }
    public String audit(AdminState s, Actor actor, String action, String type, String objectId, Object before, Object after, String result, String trace) {
        String id = id();
        s.audits.add(new Audit(id, trace, actor == null ? "system" : "account", actor == null ? null : actor.accountId(),
                action, type, objectId, null, mask(before), mask(after), result, clock.instant()));
        return id;
    }
}
