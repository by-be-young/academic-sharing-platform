// 由 scripts/generate_workbench.py 生成，请修改契约或生成器。
import { request } from './client'
type Id = string
export type ClaimRequest = { scholarId: Id; evidenceIds: Array<Id>; previousApplicationId: Id | null; applicantName: string; institution: string | null; contactEmail: string; statement: string; selectedOutputIds: Array<Id> }
export type Claim = { id: Id; scholarId: Id; status: "submitted" | "verifying" | "pending_conditions" | "pending_review" | "approved" | "rejected" | "expired"; queueState: "normal" | "held"; missingConditions: Array<string>; reviewReason: string | null; version: number; submittedAt: string; reviewedAt: string | null }
export type ClaimReview = { decision: "approve" | "reject"; reason: string; version: number; checkClear: boolean; checkValid: boolean; checkConsistent: boolean }
export type ClaimPage = { items: Array<Claim>; total: number; page: number; size: number }
export type Evidence = { id: Id; mediaType: "application/pdf" | "image/jpeg" | "image/png"; sizeBytes: number }
export type ClaimDetail = Claim & { applicantId: Id; evidence: Array<Evidence>; previousApplicationId: Id | null; applicantName: string; institution: string | null; contactEmail: string; statement: string; selectedOutputIds: Array<Id> }
export type ClaimEvidenceSupplement = { version: number; evidenceIds: Array<Id> }
export type ClaimAppeal = { id: Id; claimId: Id; status: "pending_review" | "approved" | "rejected"; reason: string; evidenceIds: Array<Id>; version: number; submittedAt: string; reviewReason: string | null }
export type ClaimAppealRequest = { version: number; reason: string; evidenceIds: Array<Id> }
export type ClaimAppealPage = { items: Array<ClaimAppeal>; total: number; page: number; size: number }

/** 提交门户认领申请 */
export const submitClaim = (body: ClaimRequest, idempotencyKey = crypto.randomUUID()) =>
    request<Claim>(`/api/v1/claims`, { method: 'POST', body, idempotencyKey })

/** 查询我的认领申请 */
export const listMyClaims = (query: { page?: number; size?: number } = {}) =>
    request<ClaimPage>(`/api/v1/claims/mine`, { query })

/** 查询本人认领进度及审核反馈 */
export const getMyClaim = (id: Id) =>
    request<ClaimDetail>(`/api/v1/claims/${encodeURIComponent(id)}`, {  })

/** 查询认领审核队列 */
export const listClaimsForReview = (query: { page?: number; size?: number } = {}) =>
    request<ClaimPage>(`/api/v1/admin/claims`, { query })

/** 人工审核认领申请 */
export const reviewClaim = (id: Id, body: ClaimReview) =>
    request<Claim>(`/api/v1/admin/claims/${encodeURIComponent(id)}/review`, { method: 'POST', body })

/** 上传认领证明材料 */
export const uploadClaimEvidence = (body: FormData, idempotencyKey = crypto.randomUUID()) =>
    request<Evidence>(`/api/v1/claim-evidence`, { method: 'POST', body, idempotencyKey })

/** 查询待审核申请及证明材料引用 */
export const getClaimForReview = (id: Id) =>
    request<ClaimDetail>(`/api/v1/admin/claims/${encodeURIComponent(id)}`, {  })

/** 补充认领材料 */
export const supplementClaimEvidence = (id: Id, body: ClaimEvidenceSupplement, idempotencyKey = crypto.randomUUID()) =>
    request<Claim>(`/api/v1/claims/${encodeURIComponent(id)}/evidence`, { method: 'POST', body, idempotencyKey })

/** 提交认领申诉 */
export const requestClaimAppeal = (id: Id, body: ClaimAppealRequest, idempotencyKey = crypto.randomUUID()) =>
    request<ClaimAppeal>(`/api/v1/claims/${encodeURIComponent(id)}/appeals`, { method: 'POST', body, idempotencyKey })

/** 查询本人申诉 */
export const listMyClaimAppeals = (query: { page?: number; size?: number } = {}) =>
    request<ClaimAppealPage>(`/api/v1/claim-appeals/mine`, { query })

/** 查询认领申诉队列 */
export const listClaimAppealsForReview = (query: { status?: "pending_review" | "approved" | "rejected"; page?: number; size?: number } = {}) =>
    request<ClaimAppealPage>(`/api/v1/admin/claim-appeals`, { query })

/** 审核认领申诉 */
export const reviewClaimAppeal = (id: Id, body: ClaimReview, idempotencyKey = crypto.randomUUID()) =>
    request<ClaimAppeal>(`/api/v1/admin/claim-appeals/${encodeURIComponent(id)}/review`, { method: 'POST', body, idempotencyKey })
export type CollectionTask = { id: Id; status: "PENDING" | "RUNNING" | "SUCCESS" | "FAILED" | "RETRYING" | "STOPPED"; resultStatus: "complete" | "partial_success" | null; processed: number; total: number | null; fetched: number; failed: number; progressUpdatedAt: string; downstream: { indexState: "pending" | "processing" | "ready" | "failed"; statsState: "pending" | "processing" | "ready" | "failed" }; failureReasons: Array<string>; version: number; statusUrl: string; attempt: number; operation: { action: "stop" | "reopen"; state: "accepted" | "processing" | "completed" } | null }
export type CollectionTaskRequest = { sourceId: Id; mode: "full" | "incremental"; windowStart: string | null; windowEnd: string | null }
export type CollectionTaskAction = { action: "stop" | "reopen"; version: number; reason: string }
export type CollectionTaskPage = { items: Array<CollectionTask>; total: number; page: number; size: number }
export type AuditEvent = { id: Id; traceId: string; actorType: string; actorId: Id | null; action: string; objectType: string; objectId: Id; detail: string | null; beforeValue: unknown; afterValue: unknown; result: string; createdAt: string }
export type GovernanceItem = { id: Id; kind: string; status: "pending" | "applied" | "rejected"; objectId: Id; version: number; evidence: GovernanceEvidence | null }
export type SourceRegistration = { id: Id; name: string; robotsAllowed: boolean | null; license: string | null; rateLimit: number | null; configVersion: string; status: "active" | "inactive" | "degraded"; permissionStatus: "pending" | "approved" | "rejected" }
export type SourceValidation = { sourceId: Id; configVersion: string; eligible: boolean; reasons: Array<string> }
export type PermissionChange = { permission: "collection:manage" | "claim:review" | "data:govern" | "permission:configure"; reason: string }
export type PermissionReceipt = { accountId: Id; permission: "collection:manage" | "claim:review" | "data:govern" | "permission:configure"; granted: boolean }
export type GovernanceChange = { version: number; action: "merge" | "correct" | "restore"; reason: string; targetId?: Id | null }
export type GovernancePreview = { previewId: Id; version: number; affectedOutputs: number; affectedScholars: number; affectedSearch: number; affectedIds: Array<Id> }
export type GovernanceExecution = { id: Id; version: number; auditId: Id; affectedIds: Array<Id> }
export type GovernanceEvidence = { kind: "source_record" | "correction" | "snapshot"; referenceId: Id; summary: string }

/** 异步创建采集任务 */
export const createCollectionTask = (body: CollectionTaskRequest, idempotencyKey = crypto.randomUUID()) =>
    request<CollectionTask>(`/api/v1/admin/collection/tasks`, { method: 'POST', body, idempotencyKey })

/** 分页查询采集任务 */
export const listCollectionTasks = (query: { status?: "PENDING" | "RUNNING" | "SUCCESS" | "FAILED" | "RETRYING" | "STOPPED"; page?: number; size?: number } = {}) =>
    request<CollectionTaskPage>(`/api/v1/admin/collection/tasks`, { query })

/** 查询采集进度及下游状态 */
export const getCollectionTask = (id: Id) =>
    request<CollectionTask>(`/api/v1/admin/collection/tasks/${encodeURIComponent(id)}`, {  })

/** 停止或人工重开采集任务 */
export const actOnCollectionTask = (id: Id, body: CollectionTaskAction, idempotencyKey = crypto.randomUUID()) =>
    request<CollectionTask>(`/api/v1/admin/collection/tasks/${encodeURIComponent(id)}/actions`, { method: 'POST', body, idempotencyKey })

/** 查询治理队列 */
export const listGovernanceItems = (query: { status?: "pending" | "applied" | "rejected"; page?: number; size?: number } = {}) =>
    request<{ items: Array<GovernanceItem>; total: number; page: number; size: number }>(`/api/v1/admin/governance`, { query })

/** 查询审计事件 */
export const listAuditEvents = (query: { traceId?: string; actorId?: Id; objectType?: string; objectId?: Id; result?: string; from?: string; to?: string; page?: number; size?: number } = {}) =>
    request<{ items: Array<AuditEvent>; total: number; page: number; size: number }>(`/api/v1/admin/audit`, { query })

/** 查询数据源登记 */
export const listSourceRegistrations = (query: { page?: number; size?: number } = {}) =>
    request<{ items: Array<SourceRegistration>; total: number; page: number; size: number }>(`/api/v1/admin/collection/sources`, { query })

/** 校验数据源准入 */
export const validateSourceRegistration = (id: Id, body: { configVersion: string }) =>
    request<SourceValidation>(`/api/v1/admin/collection/sources/${encodeURIComponent(id)}/validate`, { method: 'POST', body })

/** 授予权限 */
export const grantPermission = (id: Id, body: PermissionChange, idempotencyKey = crypto.randomUUID()) =>
    request<PermissionReceipt>(`/api/v1/admin/accounts/${encodeURIComponent(id)}/permissions/grant`, { method: 'POST', body, idempotencyKey })

/** 撤销权限 */
export const revokePermission = (id: Id, body: PermissionChange, idempotencyKey = crypto.randomUUID()) =>
    request<PermissionReceipt>(`/api/v1/admin/accounts/${encodeURIComponent(id)}/permissions/revoke`, { method: 'POST', body, idempotencyKey })

/** 预览治理影响 */
export const previewGovernance = (id: Id, body: GovernanceChange) =>
    request<GovernancePreview>(`/api/v1/admin/governance/${encodeURIComponent(id)}/preview`, { method: 'POST', body })

/** 执行已预览治理 */
export const executeGovernance = (id: Id, body: { previewId: Id; version: number }, idempotencyKey = crypto.randomUUID()) =>
    request<GovernanceExecution>(`/api/v1/admin/governance/${encodeURIComponent(id)}/execute`, { method: 'POST', body, idempotencyKey })
