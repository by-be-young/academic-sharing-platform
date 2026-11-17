import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'

import HomeView from '@/views/HomeView.vue'

/**
 * 路由表与 UI 设计说明书的信息架构一致。
 * 核心页面为本地交互原型，业务契约接入前不发起业务请求。
 */
const placeholder = () => import('@/views/PlaceholderView.vue')
/** 成果检索页（已按视觉规范 v2.0 实现，见 docs/05-构件设计/ui/pages/01-成果检索页.md） */
const SearchView = () => import('@/views/SearchView.vue')

const routes: RouteRecordRaw[] = [
    { path: '/', name: 'home', component: HomeView, meta: { title: '首页' } },
    {
        path: '/search',
        name: 'search',
        component: () => import('@/views/SearchView.vue'),
        meta: { title: '成果检索' },
    },
    {
        path: '/scholars',
        name: 'scholars',
        component: () => import('@/views/ScholarsView.vue'),
        meta: { title: '学者检索' },
    },
    {
        path: '/scholars/:id',
        name: 'scholar-detail',
        component: () => import('@/views/ScholarView.vue'),
        meta: { title: '学者门户' },
    },
    {
        path: '/outputs/:id',
        name: 'output-detail',
        component: () => import('@/views/OutputView.vue'),
        meta: { title: '成果详情' },
    },
    {
        path: '/claim',
        name: 'claim',
        component: () => import('@/views/ClaimView.vue'),
        meta: { title: '认领申请' },
    },
    {
        path: '/stats',
        name: 'stats',
        component: () => import('@/views/StatsView.vue'),
        meta: { title: '统计分析' },
    },
    {
        path: '/claim/status',
        name: 'claim-status',
        component: () => import('@/views/ClaimStatusView.vue'),
        meta: { title: '申请反馈' },
    },
    {
        path: '/profile/manage',
        name: 'profile-manage',
        component: () => import('@/views/ProfileManageView.vue'),
        meta: { title: '门户维护' },
    },
    {
        path: '/admin/collection',
        name: 'admin-collection',
        component: () => import('@/views/CollectionView.vue'),
        meta: { title: '采集任务管理' },
    },
    {
        path: '/admin/claims',
        name: 'admin-claims',
        component: () => import('@/views/ReviewView.vue'),
        meta: { title: '认领审核' },
    },
    {
        path: '/admin/governance',
        name: 'admin-governance',
        component: () => import('@/views/GovernanceView.vue'),
        meta: { title: '消歧工作台' },
    },
    {
        path: '/admin/audit',
        name: 'admin-audit',
        component: () => import('@/views/AuditView.vue'),
        meta: { title: '审计日志' },
    },
    {
        path: '/admin/access',
        name: 'admin-access',
        component: () => import('@/views/AccessView.vue'),
        meta: { title: '权限范围' },
    },
    {
        path: '/docs',
        name: 'api-docs',
        component: () => import('@/views/DocsView.vue'),
        meta: { title: '接口文档' },
    },
    {
        path: '/login',
        name: 'login',
        component: () => import('@/views/LoginView.vue'),
        meta: { title: '登录' },
    },
    { path: '/:pathMatch(.*)*', name: 'not-found', component: placeholder, meta: { title: '页面不存在' } },
]

export const router = createRouter({
    history: createWebHistory(),
    routes,
    scrollBehavior: () => ({ top: 0 }),
})

router.afterEach((to) => {
    const title = to.meta.title as string | undefined
    document.title = title ? `${title} · 格物志` : '格物志 · 学术成果分享平台'
})
