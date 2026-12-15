package com.asp.admin.domain;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/** 冻结管理契约的强类型值对象；状态、结果和下游就绪分别表达。 */
public final class Models {
    private Models() { }
    public enum Permission {
        COLLECTION("collection:manage"), CLAIM("claim:review"), GOVERN("data:govern"), CONFIGURE("permission:configure");
        public final String code;
        Permission(String code) { this.code = code; }
        public static Permission parse(String code) {
            for (var p : values()) if (p.code.equals(code)) return p;
            throw new AdminProblem(40001, "无效权限码");
        }
    }
    public enum Status { PENDING, RUNNING, SUCCESS, FAILED, RETRYING, STOPPED }
    public record Actor(String accountId, Set<Permission> permissions) {
        public void require(Permission permission) {
            AdminProblem.require(permissions.contains(permission), 40301, "权限不足");
        }
    }
    public record Page<T>(List<T> items, long total, int page, int size) { }
    public record Reply<T>(T data, String traceId) { }
    public record TaskRequest(String sourceId, String mode, Instant windowStart, Instant windowEnd) { }
    public record TaskAction(String action, long version, String reason) { }
    public record Downstream(String indexState, String statsState) { }
    public record Operation(String action, String state) { }
    public record Task(String id, Status status, String resultStatus, long processed, Long total,
                       long fetched, long failed, Instant progressUpdatedAt, Downstream downstream,
                       List<String> failureReasons, long version, String statusUrl, int attempt, Operation operation) { }
    public record Source(String id, String name, Boolean robotsAllowed, String license, Double rateLimit,
                         String configVersion, String status, String permissionStatus) { }
    public record SourceValidation(String sourceId, String configVersion, boolean eligible, List<String> reasons) { }
    public record PermissionChange(String permission, String reason) { }
    public record PermissionReceipt(String accountId, String permission, boolean granted) { }
    public record ValidateRequest(String configVersion) { }
    public record Evidence(String kind, String referenceId, String summary) { }
    public record Item(String id, String kind, String status, String objectId, long version, Evidence evidence) { }
    public record Change(long version, String action, String reason, String targetId) { }
    public record Execute(String previewId, long version) { }
    public record Preview(String previewId, long version, long affectedOutputs, long affectedScholars,
                          long affectedSearch, List<String> affectedIds) { }
    public record Execution(String id, long version, String auditId, List<String> affectedIds) { }
    public record Audit(String id, String traceId, String actorType, String actorId, String action,
                        String objectType, String objectId, String detail, Object beforeValue,
                        Object afterValue, String result, Instant createdAt) { }
    public record AuditFilter(String traceId, String actorId, String objectType, String objectId,
                              String result, Instant from, Instant to) { }
}
