import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'

import HomeView from '@/views/HomeView.vue'

/**
 * 路由表与设计文档 §9.2 一一对应。
 * 除首页外均指向占位视图，待对应页面原型确认后逐个替换。
 */
const placeholder = () => import('@/views/PlaceholderView.vue')
/** 成果检索页（已按视觉规范 v2.0 实现，见 docs/05-构件设计/ui/pages/01-成果检索页.md） */
const SearchView = () => import('@/views/SearchView.vue')

const routes: RouteRecordRaw[] = [
    { path: '/', name: 'home', component: HomeView, meta: { title: '首页' } },
    { path: '/search', name: 'search', component: SearchView, meta: { title: '成果检索', immersive: true } },
    { path: '/scholars', name: 'scholars', component: placeholder, meta: { title: '学者检索' } },
    { path: '/scholars/:id', name: 'scholar-detail', component: placeholder, meta: { title: '学者门户' } },
    { path: '/outputs/:id', name: 'output-detail', component: placeholder, meta: { title: '成果详情' } },
    { path: '/claim', name: 'claim', component: placeholder, meta: { title: '认领申请' } },
    { path: '/stats', name: 'stats', component: placeholder, meta: { title: '统计分析' } },
    { path: '/admin/collection', name: 'admin-collection', component: placeholder, meta: { title: '采集任务管理' } },
    { path: '/admin/claims', name: 'admin-claims', component: placeholder, meta: { title: '认领审核' } },
    { path: '/admin/governance', name: 'admin-governance', component: placeholder, meta: { title: '消歧工作台' } },
    { path: '/admin/audit', name: 'admin-audit', component: placeholder, meta: { title: '审计日志' } },
    { path: '/docs', name: 'api-docs', component: placeholder, meta: { title: '接口文档' } },
    { path: '/login', name: 'login', component: placeholder, meta: { title: '登录' } },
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
