package com.asp.admin.domain;

import java.time.Instant;
import java.util.List;

/** 管理域的内存模型：采集任务、治理项、审计事件与预览令牌。 */
public final class AdminDomain {
    private AdminDomain() {}

    /** 采集任务视图，状态沿用 SPEC-COLL-002 六态与 resultStatus。 */
    public record CollectionTask(
        String taskId,
        String sourceCode,
        String status,
        String resultStatus,
        int attempt,
        int reopenCount,
        int fetched,
        int failed,
        String traceId,
        Instant createdAt) {}

    /** 治理项：带版本号，执行时必须与预览版本一致。 */
    public record GovernanceItem(String itemId, String status, int version, String evidence, String note) {
        public GovernanceItem withStatus(String next, String newNote) {
            return new GovernanceItem(itemId, next, version + 1, evidence, newNote);
        }
    }

    /** 预览令牌：5 分钟有效，绑定治理项与版本，防止执行过期预览。 */
    public record PreviewToken(
        String previewId, String itemId, int itemVersion, String before, String after, Instant expiresAt) {}

    /** 审计事件：记录操作前后的值，供管理端查询。 */
    public record AuditEvent(
        String eventId, String actor, String action, String resourceId,
        String before, String after, Instant at) {}

    /** 权限授予/回收结果。 */
    public record PermissionChange(String accountId, List<String> permissions, String action) {}

    /** 数据源登记项。 */
    public record SourceRegistration(String sourceId, String sourceCode, String status, String reason) {}
}
