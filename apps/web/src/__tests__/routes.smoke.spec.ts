import { describe, expect, it } from 'vitest'

import { createMemoryHistory, createRouter } from 'vue-router'
import { mount } from '@vue/test-utils'
import HomeView from '@/views/HomeView.vue'
import { router } from '@/router'

/** 与 UI 说明书信息架构一致的必需路由：首页、检索、学者门户、成果详情。 */
const REQUIRED_ROUTES: Array<{ name: string; path: string }> = [
    { name: 'home', path: '/' },
    { name: 'search', path: '/search' },
    { name: 'scholars', path: '/scholars' },
    { name: 'scholar-detail', path: '/scholars/:id' },
    { name: 'output-detail', path: '/outputs/:id' },
    { name: 'claim', path: '/claim' },
    { name: 'admin-collection', path: '/admin/collection' },
    { name: 'admin-claims', path: '/admin/claims' },
]

describe('路由冒烟', () => {
    it('首页样例无详情或学科跳转，保留浏览论文入口', () => {
        const memoryRouter = createRouter({ history: createMemoryHistory(), routes: router.options.routes })
        const home = mount(HomeView, { global: { plugins: [memoryRouter], stubs: { TerrainMap: true } } })
        expect(home.findAll('.home-latest .output-row')).toHaveLength(3)
        expect(home.get('.home-latest').text()).toContain('静态样例')
        expect(home.get('.discipline-grid').text()).toContain('静态样例')
        expect(home.find('.home-latest .output-row a, .discipline-grid a').exists()).toBe(false)
        expect(home.get('.home-latest a').attributes('href')).toContain('type=paper')
    })

    it('页面 01～04 依赖的路由全部存在且路径未变', () => {
        const routes = router.getRoutes()
        for (const expected of REQUIRED_ROUTES) {
            const found = routes.find((route) => route.name === expected.name)
            expect(found, `缺少路由 ${expected.name}`).toBeTruthy()
            expect(found?.path, `路由 ${expected.name} 的路径被改动`).toBe(expected.path)
        }
    })

    it('每位路由都带页面标题，未匹配路径落到 not-found', () => {
        for (const expected of REQUIRED_ROUTES) {
            const found = router.getRoutes().find((route) => route.name === expected.name)
            expect(found?.meta.title, `路由 ${expected.name} 缺少标题`).toBeTruthy()
        }
        const wildcard = router.getRoutes().find((route) => route.name === 'not-found')
        expect(wildcard?.path).toBe('/:pathMatch(.*)*')
    })
})
