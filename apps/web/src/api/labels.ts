/** 契约枚举的中文展示标签：只做展示映射，不改变服务端状态与口径。 */
import type {
    ClaimAppealStatus,
    ClaimStatus,
    CollectionStatus,
    DownstreamState,
    AdminPermission,
    GovernanceItemStatus,
} from './contract'

export const CLAIM_STATUS_LABEL: Record<ClaimStatus, string> = {
    submitted: '已提交',
    verifying: '验证中',
    pending_conditions: '待补件',
    pending_review: '待审核',
    approved: '审核通过',
    rejected: '已驳回',
    expired: '已过期',
}

export function claimStatusLabel(status: ClaimStatus): string {
    return CLAIM_STATUS_LABEL[status] ?? status
}

export function appealStatusLabel(status: ClaimAppealStatus): string {
    return ({ pending_review: '待审核', approved: '审核通过', rejected: '已驳回' } as Record<ClaimAppealStatus, string>)[
        status
    ] ?? status
}

export const COLLECTION_STATUS_LABEL: Record<CollectionStatus, string> = {
    PENDING: '待执行',
    RUNNING: '运行中',
    SUCCESS: '成功',
    FAILED: '失败',
    RETRYING: '重试中',
    STOPPED: '已停止',
}

export function collectionStatusLabel(status: CollectionStatus): string {
    return COLLECTION_STATUS_LABEL[status] ?? status
}

export function downstreamLabel(state: DownstreamState): string {
    return ({ pending: '等待中', processing: '处理中', ready: '就绪', failed: '失败' } as Record<DownstreamState, string>)[
        state
    ] ?? state
}

export function governanceStatusLabel(status: GovernanceItemStatus): string {
    return ({ pending: '待处理', applied: '已应用', rejected: '已拒绝' } as Record<GovernanceItemStatus, string>)[status] ?? status
}

export function governanceActionLabel(action: string): string {
    return ({ merge: '归并', correct: '纠错', restore: '恢复' } as Record<string, string>)[action] ?? action
}

export function permissionLabel(permission: AdminPermission): string {
    return (
        {
            'collection:manage': '采集管理',
            'claim:review': '认领审核',
            'data:govern': '数据治理',
            'permission:configure': '权限配置',
        } as Record<AdminPermission, string>
    )[permission] ?? permission
}
