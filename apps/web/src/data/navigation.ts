/**
 * 全站分区导航定义：门户（PORTAL）/ 学者（SCHOLAR）/ 管理（ADMIN）。
 * 统一服务桌面端顶栏分区切换、二级页签与窄屏底部分区栏。
 */

export type NavSectionKey = 'portal' | 'scholar' | 'admin'

export interface NavEntry {
    to: string
    label: string
    en: string
    /** 键盘索引号，仅用于展示 */
    code: string
}

export interface NavSection {
    key: NavSectionKey
    label: string
    en: string
    shortcut: '1' | '2' | '3'
    defaultTo: string
    items: NavEntry[]
}

export const NAV_SECTIONS: NavSection[] = [
    {
        key: 'portal',
        label: '门户',
        en: 'PORTAL',
        shortcut: '1',
        defaultTo: '/',
        items: [
            { to: '/', label: '总览', en: 'INDEX', code: '01' },
            { to: '/search', label: '成果档案', en: 'ARCHIVE', code: '02' },
            { to: '/stats', label: '统计分析', en: 'BRIEFING', code: '03' },
            { to: '/docs', label: '能力目录', en: 'DOCS', code: '04' },
        ],
    },
    {
        key: 'scholar',
        label: '学者',
        en: 'SCHOLAR',
        shortcut: '2',
        defaultTo: '/scholars',
        items: [
            { to: '/scholars', label: '学者门户', en: 'SCHOLARS', code: '01' },
            { to: '/claim', label: '门户认领', en: 'CLAIM', code: '02' },
            { to: '/claim/status', label: '申请反馈', en: 'STATUS', code: '03' },
            { to: '/profile/manage', label: '门户维护', en: 'PROFILE', code: '04' },
        ],
    },
    {
        key: 'admin',
        label: '管理',
        en: 'ADMIN',
        shortcut: '3',
        defaultTo: '/admin/collection',
        items: [
            { to: '/admin/collection', label: '采集任务', en: 'COLLECTION', code: '01' },
            { to: '/admin/claims', label: '认领审核', en: 'REVIEW', code: '02' },
            { to: '/admin/governance', label: '数据治理', en: 'GOVERNANCE', code: '03' },
            { to: '/admin/audit', label: '审计日志', en: 'AUDIT', code: '04' },
            { to: '/admin/access', label: '权限范围', en: 'ACCESS', code: '05' },
        ],
    },
]

/** 根据当前路由路径判断所属分区 */
export function resolveSectionKey(path: string): NavSectionKey {
    if (path.startsWith('/admin')) return 'admin'
    if (
        path.startsWith('/scholars') ||
        path.startsWith('/claim') ||
        path.startsWith('/profile/manage')
    ) {
        return 'scholar'
    }
    return 'portal'
}

/** 判断某条导航项是否为当前激活路由 */
export function isNavEntryActive(entryTo: string, currentPath: string): boolean {
    if (entryTo === '/') return currentPath === '/'
    if (entryTo === '/scholars') {
        return currentPath === '/scholars' || currentPath.startsWith('/scholars/')
    }
    if (entryTo === '/search') {
        return currentPath === '/search' || currentPath.startsWith('/outputs/')
    }
    if (entryTo === '/claim') {
        return currentPath === '/claim'
    }
    return currentPath === entryTo || currentPath.startsWith(`${entryTo}/`)
}
