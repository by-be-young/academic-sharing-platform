import { session } from './client'

/** 与网关 AccessPolicy 对齐的四类管理权限；前端只做入口显隐与即时无权限提示，最终判定仍在后端。 */
export type PermissionCode = 'collection:manage' | 'claim:review' | 'data:govern' | 'permission:configure'

export const ADMIN_MODULE_PERMISSION: Record<string, PermissionCode> = {
    'admin-collection': 'collection:manage',
    'admin-claims': 'claim:review',
    'admin-governance': 'data:govern',
    'admin-audit': 'data:govern',
    'admin-access': 'permission:configure',
}

/** 登录响应中的 identity.permissions 是唯一来源；未保存身份时按无权限处理。 */
export function hasPermission(code: PermissionCode): boolean {
    const permissions = session.identity?.permissions
    return Boolean(session.accessToken) && Array.isArray(permissions) && permissions.includes(code)
}

/** 门户授权与管理权限独立。账号没有绑定学者时，不能据管理角色推断维护资格。 */
export function canMaintainPortal(scholarId?: string): boolean {
    const bound = session.identity?.scholarId
    return Boolean(session.accessToken && bound && (scholarId === undefined || bound === scholarId))
}

/** 访客可以从门户入口进入登录引导，已登录用户只显示自己的维护入口。 */
export function showPortalEntry(scholarId?: string): boolean {
    return !session.accessToken || canMaintainPortal(scholarId)
}

export function portalTarget() {
    const scholar = session.identity?.scholarId
    return session.accessToken && scholar
        ? { name: 'profile-manage', query: { scholar } }
        : { name: 'profile-manage' }
}

export function hasAnyAdminPermission(): boolean {
    return Object.values(ADMIN_MODULE_PERMISSION).some((code) => hasPermission(code))
}

/** 登录后的「管理工作台」入口落到当前账号第一个有权限的模块。 */
export function firstAdminPath(): string | null {
    const order: Array<[string, PermissionCode]> = [
        ['/workbench/admin/collection', 'collection:manage'],
        ['/workbench/admin/claims', 'claim:review'],
        ['/workbench/admin/governance', 'data:govern'],
        ['/workbench/admin/audit', 'data:govern'],
        ['/workbench/admin/access', 'permission:configure'],
    ]
    return order.find(([, code]) => hasPermission(code))?.[0] ?? null
}