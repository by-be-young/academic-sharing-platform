import { afterEach, beforeAll, describe, expect, it } from 'vitest'

import { flushPromises, mount } from '@vue/test-utils'
import { nextTick } from 'vue'
import { createMemoryHistory, createRouter, type RouteLocationNormalizedLoaded } from 'vue-router'

import { configureForTest, resetForTest, session } from '@/api/client'
import type { Envelope, SearchResult } from '@/api/contract'

import AppHeader from '@/components/AppHeader.vue'
import Breadcrumb from '@/components/Breadcrumb.vue'
import ArchiveLayout from '@/layouts/ArchiveLayout.vue'
import WorkbenchLayout from '@/layouts/WorkbenchLayout.vue'
import { releaseScroll, router, scrollBehavior } from '@/router'
import ClaimView from '@/views/ClaimView.vue'
import HomeView from '@/views/HomeView.vue'

/** 四个主页面与全部子页面；路径即 UI 设计说明书信息架构的规范地址。 */
const CANONICAL_ROUTES: Array<{ name: string; path: string; section: string }> = [
    { name: 'home', path: '/', section: 'home' },
    { name: 'search', path: '/archive/outputs', section: 'archive' },
    { name: 'output-detail', path: '/archive/outputs/:id', section: 'archive' },
    { name: 'scholars', path: '/archive/scholars', section: 'archive' },
    { name: 'scholar-detail', path: '/archive/scholars/:id', section: 'archive' },
    { name: 'claim', path: '/archive/scholars/:id/claim', section: 'archive' },
    { name: 'stats-overview', path: '/stats/overview', section: 'stats' },
    { name: 'stats-institutions', path: '/stats/institutions', section: 'stats' },
    { name: 'stats-trends', path: '/stats/trends', section: 'stats' },
    { name: 'stats-network', path: '/stats/network', section: 'stats' },
    { name: 'claim-status', path: '/workbench/claims', section: 'workbench' },
    { name: 'profile-manage', path: '/workbench/profile', section: 'workbench' },
    { name: 'admin-collection', path: '/workbench/admin/collection', section: 'workbench' },
    { name: 'admin-claims', path: '/workbench/admin/claims', section: 'workbench' },
    { name: 'admin-governance', path: '/workbench/admin/governance', section: 'workbench' },
    { name: 'admin-audit', path: '/workbench/admin/audit', section: 'workbench' },
    { name: 'admin-access', path: '/workbench/admin/access', section: 'workbench' },
    { name: 'api-docs', path: '/docs', section: 'account' },
    { name: 'notice', path: '/notice', section: 'account' },
    { name: 'login', path: '/login', section: 'account' },
    { name: 'register', path: '/register', section: 'account' },
]

/** 旧路径到规范地址的重定向；查询参数必须原样保留。 */
const REDIRECTS: Array<{ from: string; to: string; query: Record<string, string>; kept: Record<string, string> }> = [
    { from: '/search', to: '/archive/outputs', query: { q: '知识图谱', page: '2' }, kept: { q: '知识图谱', page: '2' } },
    { from: '/scholars', to: '/archive/scholars', query: { q: '林' }, kept: { q: '林' } },
    { from: '/scholars/900001', to: '/archive/scholars/900001', query: {}, kept: {} },
    { from: '/outputs/OP1', to: '/archive/outputs/OP1', query: {}, kept: {} },
    { from: '/claim/status', to: '/workbench/claims', query: { page: '2' }, kept: { page: '2' } },
    { from: '/stats', to: '/stats/overview', query: { field: 'AI', scholar: '1' }, kept: { field: 'AI', scholar: '1' } },
    { from: '/stats', to: '/stats/institutions', query: { tab: 'ranking', field: 'AI' }, kept: { field: 'AI' } },
    { from: '/stats', to: '/stats/trends', query: { tab: 'trends', field: 'AI' }, kept: { field: 'AI' } },
    { from: '/stats', to: '/stats/network', query: { tab: 'network', field: 'AI' }, kept: { field: 'AI' } },
    { from: '/profile/manage', to: '/workbench/profile', query: { scholar: '10' }, kept: { scholar: '10' } },
    { from: '/admin/collection', to: '/workbench/admin/collection', query: {}, kept: {} },
    { from: '/admin/claims', to: '/workbench/admin/claims', query: {}, kept: {} },
    { from: '/admin/governance', to: '/workbench/admin/governance', query: {}, kept: {} },
    { from: '/admin/audit', to: '/workbench/admin/audit', query: { traceId: 't1' }, kept: { traceId: 't1' } },
    { from: '/admin/access', to: '/workbench/admin/access', query: {}, kept: {} },
]

function memoryRouter() {
    return createRouter({ history: createMemoryHistory(), routes: router.options.routes })
}

/** 测试只关心路径、锚点与是否已匹配；空 matched 表示首屏尚无前序路由。 */
const at = (path: string) => ({ path, matched: [{ path }] }) as unknown as RouteLocationNormalizedLoaded
const anchor = (path: string, hash: string) => ({ path, hash, matched: [{ path }] }) as unknown as RouteLocationNormalizedLoaded

beforeAll(() => {
    // jsdom 未实现滚动，滚动策略只验证解析结果
    window.scrollTo = () => undefined
})

describe('路由结构', () => {
    afterEach(() => resetForTest())

    /** 首屏地形只验证收到的字段与状态，画布本身由独立用例覆盖。 */
    const terrainStub = {
        props: ['fields', 'state'],
        template: '<div class="terrain-stub">{{ fields.map((f) => `${f.code}:${f.name}`).join("|") }}|{{ state }}</div>',
    }

    it('首页下半区读取线上数据，概览、类型、学科与最近归档全部是真实链接', async () => {
        const liveResult: SearchResult = {
            items: [{
                id: '1000013807237910828',
                type: 'paper',
                title: '线上最新成果',
                authors: [{ id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
                relatedDate: { value: '2025', precision: 'year' },
                citationCount: 3,
            }],
            total: 10331,
            page: 1,
            size: 3,
            nextCursor: null,
            effectiveSort: 'recency',
            facets: {
                type: [
                    { value: 'paper', count: 2577 },
                    { value: 'patent', count: 2578 },
                    { value: 'project', count: 2585 },
                    { value: 'award', count: 2591 },
                ],
                field: [
                    { value: 'SYN-F01', count: 1295 },
                    { value: 'SYN-F02', count: 1302 },
                ],
                year: [{ value: '2025', count: 1 }],
                institutionId: [],
            },
        }
        const homeRequests: URL[] = []
        configureForTest({
            base: '',
            trace: () => 'trace-home',
            fetch: ((input: RequestInfo | URL) => {
                homeRequests.push(new URL(String(input), 'https://gateway.invalid'))
                return Promise.resolve(new Response(JSON.stringify({ code: 0, message: 'ok', data: liveResult, traceId: 'trace-home' } satisfies Envelope<SearchResult>), {
                    status: 200,
                    headers: { 'Content-Type': 'application/json' },
                }))
            }) as typeof fetch,
        })
        const memory = memoryRouter()
        const home = mount(HomeView, { global: { plugins: [memory], stubs: { TerrainMap: terrainStub } } })
        await flushPromises()
        await nextTick()

        // 首屏 4 个快捷入口保持不变；地形收到按成果数降序的线上学科，不含演示学科
        expect(home.findAll('.hm-quick-link')).toHaveLength(4)
        // 首页概览与检索空条件浏览同口径：以四类成果类型的 OR 兜底，不按年份过滤
        expect(homeRequests).toHaveLength(1)
        expect(homeRequests[0]!.searchParams.getAll('type')).toEqual(['paper', 'patent', 'project', 'award'])
        expect(homeRequests[0]!.searchParams.has('yearFrom')).toBe(false)
        expect(home.get('.terrain-stub').text()).toBe('SYN-F02:学科方向 02|SYN-F01:学科方向 01|ready')
        expect(home.text()).not.toContain('计算机科学与技术')
        expect(home.findAll('.hm-metric-link')).toHaveLength(3)
        expect(home.findAll('.hm-metric-link')[0]!.attributes('href')).toBe('/archive/outputs')
        // 学科方向与成果类型是首页内锚点：地址落到 /#hm-*，由路由滚动到对应区块
        expect(home.findAll('.hm-metric-link')[1]!.attributes('href')).toBe('/#hm-disciplines')
        expect(home.findAll('.hm-metric-link')[2]!.attributes('href')).toBe('/#hm-types')
        expect(home.findAll('.hm-metric-link')[1]!.text()).toContain('2')
        expect(home.findAll('.hm-type-legend a')).toHaveLength(4)
        expect(home.findAll('.hm-type-legend a')[0]!.attributes('href')).toContain('type=paper')
        expect(home.findAll('.hm-field-bars a')).toHaveLength(2)
        expect(home.findAll('.hm-field-bars a')[0]!.attributes('href')).toContain('field=SYN-F02')
        const disciplines = home.findAll('.discipline-grid a.discipline-card')
        expect(disciplines).toHaveLength(2)
        expect(disciplines[0]!.text()).toContain('学科方向 02')
        expect(disciplines[0]!.text()).toContain('1,302')
        expect(disciplines[0]!.attributes('href')).toContain('field=SYN-F02')
        expect(disciplines[0]!.attributes('href')).toContain('sort=recency')
        const latest = home.findAll('.hm-output-grid a.hm-output-card')
        expect(latest).toHaveLength(1)
        expect(latest[0]!.attributes('href')).toBe('/archive/outputs/1000013807237910828')
        expect(home.text()).toContain('线上检索数据')
        home.unmount()
    })

    it('首页学科分面超过八个时只展示前八个，概览仍显示学科总数', async () => {
        const fields = Array.from({ length: 12 }, (_, index) => ({
            value: `SYN-F${String(index + 1).padStart(2, '0')}`,
            count: 1200 - index * 20,
        }))
        const liveResult: SearchResult = {
            items: [],
            total: 10331,
            page: 1,
            size: 3,
            nextCursor: null,
            effectiveSort: 'recency',
            facets: { type: [], field: fields, year: [], institutionId: [] },
        }
        configureForTest({
            base: '',
            trace: () => 'trace-home-fields',
            fetch: (async () => new Response(JSON.stringify({ code: 0, message: 'ok', data: liveResult, traceId: 'trace-home-fields' } satisfies Envelope<SearchResult>), {
                status: 200,
                headers: { 'Content-Type': 'application/json' },
            })) as typeof fetch,
        })
        const memory = memoryRouter()
        const home = mount(HomeView, { global: { plugins: [memory], stubs: { TerrainMap: terrainStub } } })
        await flushPromises()
        await nextTick()

        expect(home.get('.terrain-stub').text()).toContain('SYN-F01:学科方向 01|SYN-F02:学科方向 02|SYN-F03:学科方向 03|ready')
        expect(home.get('.terrain-stub').text()).not.toContain('SYN-F04')
        expect(home.findAll('.hm-field-bars li')).toHaveLength(8)
        expect(home.findAll('.discipline-grid a.discipline-card')).toHaveLength(8)
        expect(home.findAll('.hm-metric-link')[1]!.text()).toContain('12')
        expect(home.text()).toContain('学科方向 08')
        expect(home.text()).not.toContain('SYN-F09')
        home.unmount()
    })

    it('关闭显示合成数据后，首页各成果入口携带同一开关，跳转范围与首页计数一致', async () => {
        const requests: URL[] = []
        const liveResult: SearchResult = {
            items: [],
            total: 10331,
            page: 1,
            size: 3,
            nextCursor: null,
            effectiveSort: 'recency',
            facets: {
                type: [{ value: 'paper', count: 2577 }],
                field: [{ value: 'SYN-F01', count: 1295 }],
                year: [],
                institutionId: [],
            },
        }
        configureForTest({
            base: '',
            trace: () => 'trace-home-mock',
            fetch: ((input: RequestInfo | URL) => {
                requests.push(new URL(String(input), 'https://gateway.invalid'))
                return Promise.resolve(new Response(JSON.stringify({ code: 0, message: 'ok', data: liveResult, traceId: 'trace-home-mock' } satisfies Envelope<SearchResult>), {
                    status: 200,
                    headers: { 'Content-Type': 'application/json' },
                }))
            }) as typeof fetch,
        })
        const memory = memoryRouter()
        const home = mount(HomeView, { global: { plugins: [memory], stubs: { TerrainMap: terrainStub } } })
        await flushPromises()
        await nextTick()
        expect(home.get('.hm-type-legend a').attributes('href')).toBe('/archive/outputs?type=paper')

        await home.get('#home-include-mock').setValue(false)
        await flushPromises()
        await nextTick()

        expect(requests).toHaveLength(2)
        expect(requests[1]!.searchParams.get('includeMock')).toBe('false')
        expect(requests[1]!.searchParams.getAll('type')).toEqual(['paper', 'patent', 'project', 'award'])
        const hrefs = [
            home.findAll('.hm-metric-link')[0]!.attributes('href')!,
            home.get('.hm-type-legend a').attributes('href')!,
            home.get('.hm-field-bars a').attributes('href')!,
            home.get('.discipline-grid a.discipline-card').attributes('href')!,
            ...home.findAll('.hm-section .text-link').map((link) => link.attributes('href') ?? ''),
        ]
        expect(hrefs).toHaveLength(6)
        for (const href of hrefs) expect(href).toContain('includeMock=false')
        home.unmount()
    })

    it('四个主页面与全部子页面按规范地址存在，并标记所属分区', () => {
        const routes = router.getRoutes()
        for (const expected of CANONICAL_ROUTES) {
            const found = routes.find((route) => route.name === expected.name)
            expect(found, `缺少路由 ${expected.name}`).toBeTruthy()
            expect(found?.path, `路由 ${expected.name} 的路径不符`).toBe(expected.path)
            // 分区与标题按匹配链合并后的 meta 判定，与顶栏高亮使用同一来源
            const resolved = router.resolve(expected.path.replace(':id', 'X'))
            expect(resolved.name, `地址 ${expected.path} 未解析到 ${expected.name}`).toBe(expected.name)
            expect(resolved.meta.section, `路由 ${expected.name} 缺少分区`).toBe(expected.section)
            expect(resolved.meta.title, `路由 ${expected.name} 缺少标题`).toBeTruthy()
        }
    })

    it('主页面入口落到默认子页面，未匹配路径落到 not-found', async () => {
        const memory = memoryRouter()
        await memory.push('/archive')
        expect(memory.currentRoute.value.name).toBe('search')
        await memory.push('/workbench')
        expect(memory.currentRoute.value.name).toBe('claim-status')
        await memory.push('/stats')
        expect(memory.currentRoute.value.name).toBe('stats-overview')
        await memory.push('/missing-page')
        expect(memory.currentRoute.value.name).toBe('not-found')
        expect(router.getRoutes().find((route) => route.name === 'not-found')?.path).toBe('/:pathMatch(.*)*')
    })
})

describe('旧路径重定向', () => {
    it.each(REDIRECTS)('$from 重定向到 $to 并保留查询参数', async ({ from, to, query, kept }) => {
        const memory = memoryRouter()
        await memory.push({ path: from, query })
        expect(memory.currentRoute.value.path).toBe(to)
        expect(memory.currentRoute.value.query).toEqual(kept)
    })

    it('认领旧链接按学者编号进入门户下的认领子页，其余参数保留', async () => {
        const memory = memoryRouter()
        await memory.push({ path: '/claim', query: { scholar: '42', previous: 'old' } })
        expect(memory.currentRoute.value.path).toBe('/archive/scholars/42/claim')
        expect(memory.currentRoute.value.query).toEqual({ previous: 'old' })
        expect(memory.currentRoute.value.name).toBe('claim')
    })

    it('认领旧链接缺少学者编号时回到学者目录', async () => {
        const memory = memoryRouter()
        await memory.push('/claim')
        expect(memory.currentRoute.value.path).toBe('/archive/scholars')
    })
})

describe('滚动策略', () => {
    it('同页筛选与分页保留位置', () => {
        expect(scrollBehavior(at('/archive/outputs'), at('/archive/outputs'), null)).toBe(false)
    })

    it('跨页在放行后回到顶部，后退恢复原位置', async () => {
        const pending = scrollBehavior(at('/archive/outputs/OP1'), at('/archive/outputs'), null)
        expect(pending).toBeInstanceOf(Promise)
        releaseScroll()
        await expect(pending).resolves.toEqual({ left: 0, top: 0 })
        const restored = scrollBehavior(at('/archive/outputs'), at('/archive/outputs/OP1'), { left: 0, top: 240 })
        releaseScroll()
        await expect(restored).resolves.toEqual({ left: 0, top: 240 })
    })

    it('首次进入直接落位顶部，不等待出场过渡', () => {
        const fresh = { matched: [] } as unknown as RouteLocationNormalizedLoaded
        const result = scrollBehavior(at('/'), fresh, null)
        expect(result).not.toBeInstanceOf(Promise)
        expect(result).toEqual({ left: 0, top: 0 })
    })

    /** 首页概览卡片的两个锚点目标区块。 */
    function mountAnchor(id: string): HTMLElement {
        const section = document.createElement('section')
        section.id = id
        document.body.appendChild(section)
        return section
    }

    it('同页锚点变化滚动到目标区块，同一锚点与缺失目标不滚动', () => {
        const section = mountAnchor('hm-disciplines')
        try {
            const target = scrollBehavior(anchor('/', '#hm-disciplines'), at('/'), null)
            expect(target).toMatchObject({ left: 0, top: 0, behavior: 'smooth' })
            expect(scrollBehavior(anchor('/', '#hm-disciplines'), anchor('/', '#hm-disciplines'), null)).toBe(false)
            expect(scrollBehavior(anchor('/', '#hm-missing'), at('/'), null)).toBe(false)
        } finally {
            section.remove()
        }
    })

    it('跨页进入锚点地址在放行后落位到目标区块', async () => {
        const section = mountAnchor('hm-types')
        try {
            const pending = scrollBehavior(anchor('/', '#hm-types'), at('/archive/outputs'), null)
            expect(pending).toBeInstanceOf(Promise)
            releaseScroll()
            await expect(pending).resolves.toMatchObject({ left: 0, top: 0, behavior: 'smooth' })
        } finally {
            section.remove()
        }
    })

    it('首屏带锚点地址时落位到目标区块', async () => {
        const section = mountAnchor('hm-types')
        try {
            const fresh = { matched: [] } as unknown as RouteLocationNormalizedLoaded
            await expect(scrollBehavior(anchor('/', '#hm-types'), fresh, null)).resolves.toMatchObject({ left: 0, behavior: 'smooth' })
        } finally {
            section.remove()
        }
    })
})

describe('壳层', () => {
    it('面包屑给出可回退的上一级与当前页', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/outputs/OP2026091201')
        const wrapper = mount(Breadcrumb, { global: { plugins: [memory] } })
        const items = wrapper.findAll('.breadcrumb-item')
        expect(items).toHaveLength(3)
        expect(items[0].find('a').attributes('href')).toBe('/archive')
        expect(items[1].find('a').attributes('href')).toBe('/archive/outputs')
        expect(items[2].find('a').exists()).toBe(false)
        expect(items[2].find('[aria-current="page"]').text()).toContain('OP2026091201')
    })

    it('认领子页的面包屑可回到学者门户', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/scholars/42/claim')
        const wrapper = mount(Breadcrumb, { global: { plugins: [memory] } })
        const links = wrapper.findAll('.breadcrumb-item a')
        expect(links.map((link) => link.attributes('href'))).toEqual([
            '/archive',
            '/archive/scholars',
            '/archive/scholars/42',
        ])
        // 列表上级显示学者目录自己的名称，不与当前页同名
        expect(links.map((link) => link.text())).toEqual(['档案', '学者', '42'])
        expect(wrapper.find('[aria-current="page"]').text()).toBe('认领')
    })

    it('列表页的面包屑只有分区与当前页', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/outputs')
        const wrapper = mount(Breadcrumb, { global: { plugins: [memory] } })
        const items = wrapper.findAll('.breadcrumb-item')
        expect(items).toHaveLength(2)
        expect(items[0].find('a').text()).toBe('档案')
        expect(items[1].find('[aria-current="page"]').text()).toBe('成果')
    })

    it('档案外壳提供成果与学者分区，详情页仍高亮所属分区', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/outputs/OP1')
        const wrapper = mount(ArchiveLayout, { global: { plugins: [memory], stubs: { RouterView: true } } })
        const links = wrapper.findAll('.subnav a')
        expect(links).toHaveLength(2)
        expect(links[0].attributes('aria-current')).toBe('true')
        expect(links[1].attributes('aria-current')).toBeUndefined()
        await memory.push('/archive/scholars')
        await nextTick()
        expect(wrapper.findAll('.subnav a')[1].attributes('aria-current')).toBe('page')
    })

    it('有全部管理权限且已绑定学者时列出全部模块并高亮当前模块', async () => {
        session.set('token', 'csrf', {
            accountId: '1', username: 'manager', scholarId: '10',
            permissions: ['claim:review', 'collection:manage', 'data:govern', 'permission:configure'],
        })
        const memory = memoryRouter()
        await memory.push('/workbench/admin/audit')
        const wrapper = mount(WorkbenchLayout, { global: { plugins: [memory], stubs: { RouterView: true } } })
        const links = wrapper.findAll('.subnav a')
        expect(links).toHaveLength(7)
        expect(links[5].attributes('aria-current')).toBe('page')
        expect(links[5].text()).toContain('审计记录')
        wrapper.unmount()
        session.clear()
    })

    it('顶栏与窄屏底栏收敛为四个主页面入口', async () => {
        const memory = memoryRouter()
        await memory.push('/stats')
        const wrapper = mount(AppHeader, { global: { plugins: [memory] } })
        const primary = wrapper.findAll('.primary-nav a:not(.mobile-login)')
        expect(primary.map((link) => link.attributes('href'))).toEqual([
            '/',
            '/archive/outputs',
            '/stats',
            '/workbench',
        ])
        expect(wrapper.find('.primary-nav a.is-active').text()).toContain('统计')
        expect(wrapper.findAll('.quick-dock a')).toHaveLength(4)
        // 路由变化会关闭浮层并释放滚动锁，未打开的弹窗不触发关闭调用
        await memory.push('/archive/outputs')
        await nextTick()
        expect(wrapper.find('.primary-nav a.is-active').text()).toContain('档案')
        wrapper.unmount()
    })

    it('认领子页按路径参数预填学者编号', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/scholars/42/claim?previous=old')
        const { session } = await import('@/api/client')
        session.accessToken = 'test-token'
        const wrapper = mount(ClaimView, { global: { plugins: [memory] } })
        expect(wrapper.find('input').element.value).toBe('42')
        session.accessToken = ''
        wrapper.unmount()
    })

    it('未登录进入认领申请页先显示登录门禁且不发起申请请求', async () => {
        const memory = memoryRouter()
        await memory.push('/archive/scholars/42/claim')
        const { session } = await import('@/api/client')
        session.accessToken = ''
        const wrapper = mount(ClaimView, { global: { plugins: [memory] } })
        expect(wrapper.text()).toContain('登录后申请认领门户')
        expect(wrapper.find('form.arc-step-panel').exists()).toBe(false)
        expect(wrapper.find('input').exists()).toBe(false)
        wrapper.unmount()
    })
})
