package com.asp.admin.application;

import com.asp.admin.domain.Models.*;
import java.time.Instant;
import java.util.*;

/** 单进程本地骨架的持久化工作集；不连接或修改其他服务的数据表。 */
public final class AdminState {
    public Map<String, TaskEntry> tasks = new LinkedHashMap<>();
    public Map<String, SourceEntry> sources = new LinkedHashMap<>();
    public Map<String, ItemEntry> items = new LinkedHashMap<>();
    public Map<String, SavedPreview> previews = new LinkedHashMap<>();
    public Map<String, SavedReply> idempotency = new LinkedHashMap<>();
    public List<Audit> archivedAudits = new ArrayList<>();
    public List<Audit> audits = new ArrayList<>();
    public Map<String, Object> seen = new LinkedHashMap<>();
    public Map<String, Object> outbox = new LinkedHashMap<>();
    public record SourceEntry(Source value, String sourceCode, Set<String> actors) { }
    public record TaskEntry(Task value, TaskRequest request, String sourceId, Set<String> actors,
                            Instant createdAt, long receiptVersion, String operationId, Object lastReceipt) { }
    public record ItemEntry(Item value, Set<String> actors, Instant createdAt) { }
    public record SavedPreview(String itemId, String actorId, Change change, Preview value, String snapshot, AdminPorts.Impact expected) { }
    public record SavedReply(String payload, Object value, String traceId, Instant expiresAt) { }
}
