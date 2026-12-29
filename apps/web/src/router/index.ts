import {
    createRouter,
    createWebHistory,
    type LocationQuery,
    type RouteLocationNormalizedLoaded,
    type RouteRecordRaw,
} from 'vue-router'

import ArchiveLayout from '@/layouts/ArchiveLayout.vue'
import StatsLayout from '@/layouts/StatsLayout.vue'
import WorkbenchLayout from '@/layouts/WorkbenchLayout.vue'
import HomeView from '@/views/HomeView.vue'

/**
 * 路由表按「四个主页面 + 多级子页面」组织：
 * 总览 `/`、档案 `/archive/*`、统计 `/stats`、工作台 `/workbench/*`。
 * 旧路径保留为重定向并携带查询参数与哈希，外部书签与历史链接继续可达。
 * 核心页面为本地交互原型，业务契约接入前不发起业务请求。
 */
declare module 'vue-router' {
    interface RouteMeta {
        /** 页面标题，用于文档标题与状态边界 */
        title?: string
        /** 所属主页面，顶栏、底栏与分区盘据此高亮 */
        section?: 'home' | 'archive' | 'stats' | 'workbench' | 'account'
        /** 面包屑显示名；缺省不进入面包屑 */
        crumb?: string
        /** 面包屑段图标 */
        icon?: string
        /** 详情页所属列表路由名，面包屑中作为可回退的上一级 */
        crumbList?: string
        /** 路径参数在面包屑中的跳转目标路由名 */
        crumbParamTo?: string
    }
}

const placeholder = () => import('@/views/PlaceholderView.vue')

/** 重定向时保留查询参数与哈希；drop 中的参数在目标路径里已体现。 */
function carry(to: { query: LocationQuery; hash: string }, path: string, drop: string[] = []) {
    const query = { ...to.query }
    for (const key of drop) delete query[key]
    return { path, query, hash: to.hash }
}

/** 旧统计页的 tab 参数映射到四个规范子页。 */
function statsTabName(tab: unknown): string {
    const value = Array.isArray(tab) ? tab[0] : tab
    if (value === 'ranking') return 'stats-institutions'
    if (value === 'network') return 'stats-network'
    if (value === 'trends') return 'stats-trends'
    return 'stats-overview'
}

/** 旧统计链接 `/stats`（可带 tab、field、scholar）保留其余查询转到对应子页。 */
function statsLanding(to: { query: LocationQuery; hash: string }) {
    const query = { ...to.query }
    const tab = query.tab
    delete query.tab
    return { name: statsTabName(tab), query, hash: to.hash }
}

const routes: RouteRecordRaw[] = [
    { path: '/', name: 'home', component: HomeView, meta: { title: '首页', section: 'home' } },
    {
        path: '/archive',
        component: ArchiveLayout,
        meta: { section: 'archive', crumb: '档案', icon: 'archive' },
        children: [
            { path: '', redirect: { name: 'search' } },
            {
                path: 'outputs',
                name: 'search',
                component: () => import('@/views/SearchView.vue'),
                meta: { title: '成果检索', crumb: '成果', icon: 'paper' },
            },
            {
                path: 'outputs/:id',
                name: 'output-detail',
                component: () => import('@/views/OutputView.vue'),
                meta: { title: '成果详情', crumb: '成果', crumbList: 'search' },
            },
            {
                path: 'scholars',
                name: 'scholars',
                component: () => import('@/views/ScholarsView.vue'),
                meta: { title: '学者检索', crumb: '学者', icon: 'user' },
            },
            {
                path: 'scholars/:id',
                name: 'scholar-detail',
                component: () => import('@/views/ScholarView.vue'),
                meta: { title: '学者门户', crumb: '学者', crumbList: 'scholars' },
            },
            {
                path: 'scholars/:id/claim',
                name: 'claim',
                component: () => import('@/views/ClaimView.vue'),
                meta: { title: '认领申请', crumb: '认领', crumbList: 'scholars', crumbParamTo: 'scholar-detail' },
            },
        ],
    },
    {
        path: '/stats',
        component: StatsLayout,
        meta: { section: 'stats', crumb: '统计', icon: 'stats' },
        children: [
            { path: '', redirect: statsLanding },
            {
                path: 'overview',
                name: 'stats-overview',
                component: () => import('@/views/StatsOverviewView.vue'),
                meta: { title: '统计总览', crumb: '总览', icon: 'stats' },
            },
            {
                path: 'institutions',
                name: 'stats-institutions',
                component: () => import('@/views/StatsInstitutionsView.vue'),
                meta: { title: '机构排名', crumb: '机构', icon: 'rank' },
            },
            {
                path: 'trends',
                name: 'stats-trends',
                component: () => import('@/views/StatsTrendsView.vue'),
                meta: { title: '领域趋势', crumb: '趋势', icon: 'trend' },
            },
            {
                path: 'network',
                name: 'stats-network',
                component: () => import('@/views/StatsNetworkView.vue'),
                meta: { title: '合作网络', crumb: '网络', icon: 'network' },
            },
        ],
    },
    {
        path: '/workbench',
        component: WorkbenchLayout,
        meta: { section: 'workbench', crumb: '工作台', icon: 'grid' },
        children: [
            { path: '', redirect: { name: 'claim-status' } },
            {
                path: 'claims',
                name: 'claim-status',
                component: () => import('@/views/ClaimStatusView.vue'),
                meta: { title: '申请反馈', crumb: '我的申请', icon: 'claim' },
            },
            {
                path: 'profile',
                name: 'profile-manage',
                component: () => import('@/views/ProfileManageView.vue'),
                meta: { title: '门户维护', crumb: '门户维护', icon: 'id-card' },
            },
            {
                path: 'admin/collection',
                name: 'admin-collection',
                component: () => import('@/views/CollectionView.vue'),
                meta: { title: '采集任务管理', crumb: '采集任务', icon: 'database' },
            },
            {
                path: 'admin/claims',
                name: 'admin-claims',
                component: () => import('@/views/ReviewView.vue'),
                meta: { title: '认领审核', crumb: '认领审核', icon: 'check' },
            },
            {
                path: 'admin/governance',
                name: 'admin-governance',
                component: () => import('@/views/GovernanceView.vue'),
                meta: { title: '消歧工作台', crumb: '数据治理', icon: 'network' },
            },
            {
                path: 'admin/audit',
                name: 'admin-audit',
                component: () => import('@/views/AuditView.vue'),
                meta: { title: '审计日志', crumb: '审计记录', icon: 'file' },
            },
            {
                path: 'admin/access',
                name: 'admin-access',
                component: () => import('@/views/AccessView.vue'),
                meta: { title: '权限范围', crumb: '权限范围', icon: 'locked' },
            },
        ],
    },
    {
        path: '/docs',
        name: 'api-docs',
        component: () => import('@/views/DocsView.vue'),
        meta: { title: '接口文档', section: 'account' },
    },
    {
        path: '/notice',
        name: 'notice',
        component: () => import('@/views/NoticeView.vue'),
        meta: { title: '图形与许可', section: 'account' },
    },
    {
        path: '/login',
        name: 'login',
        component: () => import('@/views/LoginView.vue'),
        meta: { title: '登录', section: 'account' },
    },
    {
        path: '/register',
        name: 'register',
        component: () => import('@/views/RegisterView.vue'),
        meta: { title: '注册账号', section: 'account' },
    },
    {
        // 开发期组件样张：不进入主导航，用于核对图标、图形组件与动效
        path: '/ui-kit',
        name: 'ui-kit',
        component: () => import('@/views/UiKitView.vue'),
        meta: { title: '组件样张' },
    },
    // —— 旧路径重定向：保留查询参数与哈希 ——
    { path: '/search', redirect: (to) => carry(to, '/archive/outputs') },
    { path: '/scholars', redirect: (to) => carry(to, '/archive/scholars') },
    {
        path: '/scholars/:id',
        redirect: (to) => carry(to, `/archive/scholars/${encodeURIComponent(String(to.params.id))}`),
    },
    {
        path: '/outputs/:id',
        redirect: (to) => carry(to, `/archive/outputs/${encodeURIComponent(String(to.params.id))}`),
    },
    {
        path: '/claim',
        redirect: (to) => {
            const scholar = typeof to.query.scholar === 'string' ? to.query.scholar.trim() : ''
            // 认领必须对应一位学者：没有学者编号时回到学者目录选择。
            if (!scholar) return carry(to, '/archive/scholars')
            return carry(to, `/archive/scholars/${encodeURIComponent(scholar)}/claim`, ['scholar'])
        },
    },
    { path: '/claim/status', redirect: (to) => carry(to, '/workbench/claims') },
    { path: '/profile/manage', redirect: (to) => carry(to, '/workbench/profile') },
    { path: '/admin/collection', redirect: (to) => carry(to, '/workbench/admin/collection') },
    { path: '/admin/claims', redirect: (to) => carry(to, '/workbench/admin/claims') },
    { path: '/admin/governance', redirect: (to) => carry(to, '/workbench/admin/governance') },
    { path: '/admin/audit', redirect: (to) => carry(to, '/workbench/admin/audit') },
    { path: '/admin/access', redirect: (to) => carry(to, '/workbench/admin/access') },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '页面不存在' } },
]

/** 滚动落点：窗口坐标与可选滚动行为。 */
interface ScrollTarget {
    left: number
    top: number
    behavior?: ScrollOptions['behavior']
}

/**
 * 滚动策略固定：进入新页面回到顶部；同页筛选、分页与轮询保留位置，仅锚点（hash）变化时滚动到目标区块；
 * 浏览器前进后退优先恢复原位置。返回 false 表示不滚动。
 * 跨页滚动的目标在出场过渡结束后由 App.vue 放行，避免过渡期间页面先跳到顶部。
 */
let release: (() => void) | null = null

/** 跨页进入带锚点的路由时，等待目标区块挂载的最长时间。 */
const ANCHOR_WAIT_MS = 800

/** 出场过渡结束（或没有过渡）时放行一次待定的滚动。 */
export function releaseScroll(): void {
    release?.()
    release = null
}

/** 锚点哈希转元素 id；空哈希、纯 `#` 与不合法编码返回空串。 */
function anchorId(hash: string): string {
    const raw = hash.replace(/^#/, '')
    if (!raw) return ''
    try {
        return decodeURIComponent(raw)
    } catch {
        return raw
    }
}

/** 顶部留白：与样式表 `html { scroll-padding-top }` 同口径，避免锚点目标被吸顶顶栏遮住。 */
function anchorOffset(): number {
    if (typeof window === 'undefined' || !document.documentElement) return 0
    const value = Number.parseFloat(window.getComputedStyle(document.documentElement).scrollPaddingTop)
    return Number.isFinite(value) ? value : 0
}

/** 目标区块的滚动落点；元素不存在时返回 null，交给调用方决定是否等待或回退。 */
function anchorPosition(hash: string): ScrollTarget | null {
    const id = anchorId(hash)
    if (!id || typeof document === 'undefined') return null
    const el = document.getElementById(id)
    if (!el) return null
    // 直接给出窗口坐标：与 scrollIntoView 一致使用 scroll-padding-top，避免横向按元素左边缘偏移
    const top = el.getBoundingClientRect().top + window.scrollY - anchorOffset()
    return { left: 0, top: Math.max(0, Math.round(top)), behavior: 'smooth' }
}

/**
 * 等待锚点元素出现：跨页进入时目标区块在出场过渡结束后才挂载，逐帧探测直至超时。
 * 元素已存在或环境不支持逐帧调度时立即结算。
 */
function waitForAnchor(hash: string, timeout = ANCHOR_WAIT_MS): Promise<ScrollTarget | null> {
    const immediate = anchorPosition(hash)
    if (immediate || typeof window === 'undefined' || typeof window.requestAnimationFrame !== 'function') {
        return Promise.resolve(immediate)
    }
    return new Promise((resolve) => {
        const deadline = Date.now() + timeout
        const probe = (): void => {
            const position = anchorPosition(hash)
            if (position || Date.now() >= deadline) {
                resolve(position)
                return
            }
            window.requestAnimationFrame(probe)
        }
        window.requestAnimationFrame(probe)
    })
}

export function scrollBehavior(
    to: RouteLocationNormalizedLoaded,
    from: RouteLocationNormalizedLoaded,
    savedPosition: { left: number; top: number } | null,
): ScrollTarget | false | Promise<ScrollTarget> {
    // 同页：筛选、分页与轮询保留位置；仅锚点变化时滚动到目标区块。
    // SPA 内哈希跳转由路由处理，浏览器不会执行默认的锚点滚动，需要在这里显式落点。
    if (to.path === from.path) {
        if (!to.hash || to.hash === from.hash) return false
        return anchorPosition(to.hash) ?? false
    }
    // 首屏没有出场过渡：直接落位，避免 scrollBehavior 的 Promise 拖到 500ms 兜底才挂载页面
    if (!from.matched.length) {
        if (!to.hash) return { left: 0, top: 0 }
        return waitForAnchor(to.hash).then((position) => position ?? { left: 0, top: 0 })
    }
    const target = savedPosition ?? { left: 0, top: 0 }
    return new Promise((resolve) => {
        // 上一次导航尚未放行时先结算，避免悬挂
        release?.()
        let settled = false
        const finish = (): void => {
            if (settled) return
            settled = true
            if (release === finish) release = null
            if (to.hash) {
                // 目标区块在新页面挂载后才出现：先等新页放行，再等锚点元素落位
                void waitForAnchor(to.hash).then((position) => resolve(position ?? target))
            } else {
                resolve(target)
            }
        }
        release = finish
        // 兜底：首屏、浮层或异常情况下没有出场过渡时直接滚动
        window.setTimeout(finish, 500)
    })
}

export const router = createRouter({
    history: createWebHistory(),
    routes,
    scrollBehavior,
})

router.afterEach((to) => {
    const title = to.meta.title as string | undefined
    document.title = title ? `${title} · 格物志` : '格物志 · 学术成果分享平台'
})
