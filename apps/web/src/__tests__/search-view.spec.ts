import { mount, flushPromises } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { configureForTest, resetForTest } from '@/api/client'
import type { Envelope, SearchResult } from '@/api/contract'
import SearchView from '@/views/SearchView.vue'

const emptyResult: SearchResult = {
    items: [],
    total: 0,
    page: 1,
    size: 10,
    nextCursor: null,
    effectiveSort: 'relevance',
    facets: { type: [], field: [], year: [], institutionId: [] },
}

const oneResult: SearchResult = {
    ...emptyResult,
    total: 1,
    items: [{
        id: '900001',
        type: 'paper',
        title: '学术成果平台的数据治理方法研究',
        authors: [{ id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
        relatedDate: { value: '2024', precision: 'year' },
        citationCount: 12,
    }],
    facets: {
        type: [{ value: 'paper', count: 1 }],
        field: [{ value: '0812', count: 1 }],
        year: [{ value: '2024', count: 1 }],
        institutionId: [],
    },
}

function respond(handler: (url: string) => { status: number; body: unknown }): void {
    configureForTest({
        base: '',
        trace: () => 'trace-search',
        fetch: (async (input: RequestInfo | URL) => {
            const { status, body } = handler(String(input))
            return new Response(JSON.stringify(body), {
                status,
                headers: { 'Content-Type': 'application/json' },
            })
        }) as typeof fetch,
    })
}

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-search' }
}

async function settle(wrapper: ReturnType<typeof mount>): Promise<void> {
    await flushPromises()
    await wrapper.vm.$nextTick()
}

/** 档案域路由：检索、成果详情、学者门户都使用命名路由，测试路由与正式路由同名。 */
async function mountSearch(query: Record<string, string>) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/archive/outputs', name: 'search', component: SearchView },
            { path: '/archive/outputs/:id', name: 'output-detail', component: { template: '<div />' } },
            { path: '/archive/scholars/:id', name: 'scholar-detail', component: { template: '<div />' } },
            { path: '/', component: { template: '<div />' } },
        ],
    })
    await router.push({ name: 'search', query })
    await router.isReady()
    const wrapper = mount(SearchView, { global: { plugins: [router] } })
    await settle(wrapper)
    return { wrapper, router }
}

describe('页面 01/02 检索页状态', () => {
    afterEach(() => resetForTest())

    it('切换学科芯片后传递分类码，保留未分类标记并能进入详情', async () => {
        const fields = [{ value: 'UNCLASSIFIED', count: 1 }, { value: '0812', count: 1 }]
        respond(url => {
            const field = new URL(url, 'https://gateway.invalid').searchParams.get('field')
            const data = field === '0812' ? oneResult : { ...oneResult, facets: { ...oneResult.facets, field: fields },
                items: [{ ...oneResult.items[0]!, id: '99', title: '其他记录' }] }
            return { status: 200, body: envelope(data) }
        })
        const { wrapper, router } = await mountSearch({ type: 'paper' })
        expect(wrapper.text()).toContain('其他记录')
        const chips = wrapper.findAll('.arc-chips .chip-main')
        expect(chips.some((chip) => chip.text().includes('未分类'))).toBe(true)
        await chips.find((chip) => chip.text().includes('计算机科学与技术'))!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).not.toContain('其他记录')
        await wrapper.get('a[href="/archive/outputs/900001"]').trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.path).toBe('/archive/outputs/900001')
    })

    it('空分面仍显示学科芯片，清除只移除学科和翻页状态', async () => {
        respond(() => ({ status: 200, body: envelope(emptyResult) }))
        const filters = { q: 'SYNTHETIC', type: 'paper', yearFrom: '2018', sort: 'recency' }
        const { wrapper, router } = await mountSearch({ ...filters, field: '0812', page: '2' })
        const chips = wrapper.findAll('.arc-chips .chip-main')
        expect(chips).toHaveLength(1)
        expect(chips[0]!.text()).toContain('计算机科学与技术')
        expect(chips[0]!.attributes('aria-pressed')).toBe('true')
        const fieldBlock = wrapper.findAll('.arc-rail-block').find((block) => block.text().includes('学科方向'))!
        await fieldBlock.get('.arc-clear').trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual(filters)
    })

    it('检索结果最多展示前 10 页（100 条），页码与下一页在 10 页内切换', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope({ ...oneResult, page: null, total: 12000, nextCursor: 'ignored' }) }
        })
        const filters = { q: 'SYNTHETIC', type: 'paper', sort: 'recency', field: '0812' }
        const { wrapper, router } = await mountSearch({ ...filters, page: '9' })
        expect(requests[0]?.get('page')).toBe('9')
        expect(wrapper.findAll('.arc-page-num').map((button) => button.text())).toEqual(['1', '6', '7', '8', '9', '10'])
        await wrapper.findAll('.arc-page-num').find((button) => button.text() === '10')!.trigger('click')
        await settle(wrapper)
        expect(requests[1]?.get('page')).toBe('10')
        expect(requests[1]?.has('cursor')).toBe(false)
        expect(router.currentRoute.value.query).toEqual({ ...filters, page: '10' })
        expect(wrapper.findAll('.arc-page-num').map((button) => button.text())).toEqual(['1', '6', '7', '8', '9', '10'])
        expect(wrapper.get('[aria-label="下一页"]').attributes('disabled')).toBeDefined()
        expect(wrapper.get('.arc-pager-info').text()).toContain('第 10 / 10 页')
        expect(wrapper.get('.arc-pager-info').text()).toContain('仅展示前 100 条')
        const sortGroup = wrapper.get('[role="radiogroup"][aria-label="排序方式"]')
        await sortGroup.findAll('[role="radio"]').find((button) => button.text().includes('被引'))!.trigger('click')
        await settle(wrapper)
        expect(requests[2]?.get('page')).toBe('1')
        expect(requests[2]?.has('cursor')).toBe(false)
    })

    it('直接访问超上限页码不请求深页，提示仅展示前 100 条并可返回第一页', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({ q: 'SYNTHETIC', page: '1001' })
        expect(requests).toHaveLength(0)
        expect(wrapper.text()).toContain('仅展示前 100 条结果')
        expect(wrapper.text()).toContain('当前页码超出可浏览范围')
        expect(wrapper.find('.arc-pager').exists()).toBe(false)
        await wrapper.findAll('button').find((button) => button.text().includes('返回第一页'))!.trigger('click')
        await settle(wrapper)
        expect(requests).toHaveLength(1)
        expect(requests[0]?.get('page')).toBe('1')
        expect(router.currentRoute.value.query.page).toBeUndefined()
    })

    it('倒置年份按错误原因提示，修正即恢复', async () => {
        respond(url => url.includes('yearFrom=2025')
            ? { status: 400, body: { code: 40001, message: 'Invalid query',
                details: [{ field: 'yearTo', reason: 'year_to_before_year_from' }] } }
            : { status: 200, body: envelope(oneResult) })
        const { wrapper } = await mountSearch({ yearFrom: '2025', yearTo: '2020' })
        expect(wrapper.text()).toContain('起始年份应早于或等于结束年份')
        expect(wrapper.text()).not.toMatch(/暂时不可用|重试/)
        const from = wrapper.get('#year-from')
        await from.setValue('2018')
        await from.trigger('change')
        await settle(wrapper)
        expect(wrapper.find('.arc-row').exists()).toBe(true)
    })

    it('检索分面只请求轻量三面，不触发高基数机构分面', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        await mountSearch({ q: '数据治理' })
        expect(requests).toHaveLength(1)
        expect(requests[0]?.getAll('facets')).toEqual(['type', 'field', 'year'])
        expect(requests[0]?.has('institutionId')).toBe(false)
    })

    it('成功：渲染契约字段、被引刻度、分面计数与方章', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const { wrapper } = await mountSearch({ q: '数据治理' })

        expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
        expect(wrapper.text()).toContain('林一')
        expect(wrapper.text()).toContain('2024')
        expect(wrapper.text()).toContain('论文')
        expect(wrapper.find('a[href="/archive/outputs/900001"]').exists()).toBe(true)
        expect(wrapper.findAll('.arc-row')).toHaveLength(1)
        expect(wrapper.get('.arc-typebar').text()).toContain('论文')
        expect(wrapper.get('.arc-typebar').text()).toContain('1')
        expect(wrapper.find('.arc-row-meter .meter-track').exists()).toBe(true)
        expect(wrapper.find('.arc-peek').attributes('aria-hidden')).toBe('true')
    })

    it('学科方向不限数量全部渲染在可滚动分组，速览条编号、标题与查看详情提示齐全', async () => {
        const manyFields = Array.from({ length: 12 }, (_, index) => ({ value: `SYN-F${String(index + 1).padStart(2, '0')}`, count: 100 - index }))
        respond(() => ({ status: 200, body: envelope({ ...oneResult, facets: { ...oneResult.facets, field: manyFields } }) }))
        const { wrapper } = await mountSearch({ q: '数据治理' })

        const group = wrapper.get('.arc-chips')
        expect(group.attributes('role')).toBe('group')
        expect(group.attributes('aria-label')).toContain('共 12 项')
        expect(group.findAll('.chip-main')).toHaveLength(12)
        expect(wrapper.get('.arc-rail-count').text()).toBe('12')

        const peek = wrapper.get('.arc-peek')
        expect(peek.get('.arc-peek-head .arc-peek-hint').text()).toContain('查看详情')
        expect(peek.get('.arc-peek-id').text()).toBe('#900001')
        expect(peek.get('.arc-peek-title').text()).toBe('学术成果平台的数据治理方法研究')
        expect(peek.findAll('.arc-peek-grid > div')).toHaveLength(4)
        expect(wrapper.get('.arc-row-title a').attributes('title')).toBe('学术成果平台的数据治理方法研究')
    })

    it('学科超出可视高度时徽标带滚动箭头，滚到底箭头翻转并撤去渐隐', async () => {
        const manyFields = Array.from({ length: 12 }, (_, index) => ({ value: `SYN-F${String(index + 1).padStart(2, '0')}`, count: 100 - index }))
        respond(() => ({ status: 200, body: envelope({ ...oneResult, facets: { ...oneResult.facets, field: manyFields } }) }))
        const { wrapper } = await mountSearch({ q: '数据治理' })

        const group = wrapper.get('.arc-chips')
        const el = group.element as HTMLElement
        Object.defineProperty(el, 'scrollHeight', { configurable: true, value: 300 })
        Object.defineProperty(el, 'clientHeight', { configurable: true, value: 152 })
        Object.defineProperty(el, 'scrollTop', { configurable: true, writable: true, value: 0 })
        window.dispatchEvent(new Event('resize'))
        await wrapper.vm.$nextTick()
        expect(group.classes()).toContain('is-scrollable')
        expect(wrapper.get('.arc-rail-count').text()).toBe('12')
        expect(wrapper.get('.arc-rail-count svg').classes()).not.toContain('is-end')

        el.scrollTop = 148
        await group.trigger('scroll')
        await wrapper.vm.$nextTick()
        expect(group.classes()).not.toContain('is-scrollable')
        expect(wrapper.get('.arc-rail-count svg').classes()).toContain('is-end')
    })

    it('卡片视图：切换后以网格卡片渲染同一条结果', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const { wrapper } = await mountSearch({ q: '数据治理' })
        const view = wrapper.get('[role="radiogroup"][aria-label="结果视图"]')
        await view.findAll('[role="radio"]').find((button) => button.text().includes('卡片'))!.trigger('click')
        await wrapper.vm.$nextTick()
        expect(wrapper.findAll('.arc-card')).toHaveLength(1)
        expect(wrapper.find('a[href="/archive/outputs/900001"]').exists()).toBe(true)
    })

    it('行与卡片箭头是带无障碍名称的真实链接，整行与整卡空白点击也能进入详情', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const row = await mountSearch({ q: '数据治理' })
        const arrow = row.wrapper.get('a.arc-row-arrow')
        expect(arrow.attributes('href')).toBe('/archive/outputs/900001')
        expect(arrow.attributes('aria-label')).toBe('查看详情：学术成果平台的数据治理方法研究')
        await row.wrapper.get('.arc-row').trigger('click')
        await settle(row.wrapper)
        expect(row.router.currentRoute.value.path).toBe('/archive/outputs/900001')

        const card = await mountSearch({ q: '数据治理' })
        await card.wrapper.get('[role="radiogroup"][aria-label="结果视图"]')
            .findAll('[role="radio"]').find((button) => button.text().includes('卡片'))!.trigger('click')
        await card.wrapper.vm.$nextTick()
        expect(card.wrapper.get('a.arc-card-arrow').attributes('aria-label')).toBe('查看详情：学术成果平台的数据治理方法研究')
        await card.wrapper.get('.arc-card').trigger('click')
        await settle(card.wrapper)
        expect(card.router.currentRoute.value.path).toBe('/archive/outputs/900001')
    })

    it('点击行内标题只触发一次导航', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const { wrapper, router } = await mountSearch({ q: '数据治理' })
        const pushSpy = vi.spyOn(router, 'push')
        await wrapper.get('.arc-row-title a').trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.path).toBe('/archive/outputs/900001')
        expect(pushSpy).toHaveBeenCalledTimes(1)
    })

    it('无筛选条件进入时为推荐态：只取 6 条按被引精选的成果，隐藏全库总数、分页与计数徽标', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return {
                status: 200,
                body: envelope({
                    ...oneResult,
                    total: 10331,
                    size: 6,
                    effectiveSort: 'citations',
                    facets: {
                        ...oneResult.facets,
                        type: [{ value: 'paper', count: 10331 }],
                        field: [{ value: 'SYN-F01', count: 1295 }],
                    },
                }),
            }
        })
        const { wrapper } = await mountSearch({})
        expect(requests[0]?.getAll('type')).toEqual(['paper', 'patent', 'project', 'award'])
        expect(requests[0]?.get('yearFrom')).toBeNull()
        expect(requests[0]?.get('sort')).toBe('citations')
        expect(requests[0]?.get('page')).toBe('1')
        expect(requests[0]?.get('size')).toBe('6')
        expect(wrapper.text()).toContain('项推荐')
        expect(wrapper.text()).toContain('按被引量精选')
        expect(wrapper.text()).toContain('输入关键词或选择筛选条件，检索更多成果')
        expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
        expect(wrapper.text()).toContain('学科方向 01')
        expect(wrapper.text()).not.toContain('全部成果')
        expect(wrapper.text()).not.toContain('10331')
        expect(wrapper.text()).not.toContain('1295')
        expect(wrapper.find('.arc-pager').exists()).toBe(false)
        expect(wrapper.find('[aria-label="排序方式"]').exists()).toBe(false)
        expect(wrapper.get('.arc-masthead-stats').text()).toContain('推荐')
        expect(wrapper.get('.arc-masthead-stats').text()).not.toContain('命中')
        expect(wrapper.findAll('.arc-row')).toHaveLength(1)
    })

    it('推荐态点击成果类型后进入检索态，按第 1 页 10 条检索并显示排序与分页', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope({ ...oneResult, total: 48 }) }
        })
        const { wrapper, router } = await mountSearch({})
        await wrapper.findAll('.arc-typebar .chip-main').find((chip) => chip.text().includes('论文'))!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query.type).toEqual(['paper'])
        expect(requests[1]?.getAll('type')).toEqual(['paper'])
        expect(requests[1]?.get('page')).toBe('1')
        expect(requests[1]?.get('size')).toBe('10')
        expect(requests[1]?.get('sort')).toBe('relevance')
        expect(wrapper.text()).toContain('项成果')
        expect(wrapper.find('.arc-pager').exists()).toBe(true)
        expect(wrapper.find('[aria-label="排序方式"]').exists()).toBe(true)
        expect(wrapper.text()).not.toContain('项推荐')
    })

    it('按类型或学科筛选时不再注入年份兜底，结果范围与首页分面计数同口径', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        await mountSearch({ type: 'paper' })
        expect(requests[0]?.getAll('type')).toEqual(['paper'])
        expect(requests[0]?.has('yearFrom')).toBe(false)
        await mountSearch({ field: 'SYN-F04', sort: 'recency' })
        expect(requests[1]?.getAll('field')).toEqual(['SYN-F04'])
        expect(requests[1]?.has('type')).toBe(false)
        expect(requests[1]?.has('yearFrom')).toBe(false)
    })

    it('空态：合法查询无命中时显示空结果提示', async () => {
        respond(() => ({ status: 200, body: envelope(emptyResult) }))
        const { wrapper } = await mountSearch({ q: '不存在的词' })

        expect(wrapper.text()).toContain('没有找到匹配的成果')
    })

    it('403：权限不足显示无权限状态，不渲染结果', async () => {
        respond(() => ({ status: 403, body: { code: 40301, message: 'Forbidden', details: [], traceId: 'trace-403' } }))
        const { wrapper } = await mountSearch({ q: '数据治理' })

        expect(wrapper.text()).toContain('无权访问该检索范围')
        expect(wrapper.findAll('a[href^="/archive/outputs/"]')).toHaveLength(0)
    })

    it('版本/刷新后输入保留：输入框由 URL 还原', async () => {
        respond(() => ({ status: 200, body: envelope(emptyResult) }))
        const { wrapper, router } = await mountSearch({ q: '知识图谱' })

        expect(wrapper.get<HTMLInputElement>('#archive-query').element.value).toBe('知识图谱')

        await router.push({ name: 'search', query: { q: '知识图谱', page: '2' } })
        await settle(wrapper)
        expect(wrapper.get<HTMLInputElement>('#archive-query').element.value).toBe('知识图谱')
    })

    it('输入关键词后展示联想候选，点选候选更新关键词并发起检索', async () => {
        const requests: string[] = []
        respond(url => {
            requests.push(url)
            if (url.includes('/api/v1/search/suggest')) {
                return { status: 200, body: envelope([
                    { text: 'graph neural networks', entityType: 'output', entityId: 'out-1' },
                    { text: 'Graph 学者', entityType: 'scholar', entityId: 'sch-1' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({})
        const input = wrapper.get('#archive-query')
        const swapBefore = wrapper.get('.arc-swap').element
        await input.setValue('gra')
        // 输入阶段不重挂载结果列表，避免每敲一个字符都触发动画跳动
        expect(wrapper.get('.arc-swap').element).toBe(swapBefore)
        await new Promise((resolve) => setTimeout(resolve, 300))
        await settle(wrapper)
        expect(requests.some((url) => url.includes('/api/v1/search/suggest') && url.includes('prefix=gra'))).toBe(true)
        const items = wrapper.findAll('.arc-suggest-item')
        expect(items).toHaveLength(2)
        expect(items[0]!.text()).toContain('graph neural networks')
        await items[0]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query.q).toBe('graph neural networks')
    })

    it('年份空值或低于可用范围时落到分面最小年份', async () => {
        const yearResult: SearchResult = {
            ...oneResult,
            facets: {
                ...oneResult.facets,
                year: [{ value: '2018', count: 3 }, { value: '2024', count: 2 }],
            },
        }
        respond(() => ({ status: 200, body: envelope(yearResult) }))
        const { wrapper, router } = await mountSearch({})
        const from = wrapper.get('#year-from')
        expect(from.attributes('min')).toBe('2018')
        expect(from.attributes('max')).toBe('2024')
        await from.setValue('1')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query.yearFrom).toBe('2018')
        expect(wrapper.get<HTMLInputElement>('#year-from').element.value).toBe('2018')
    })

    it('结果集较大时页码条只展示前 10 页，展示页码与末页均可直接点击', async () => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, page: null, total: 12000, nextCursor: 'next-cursor' }),
        }))
        const { wrapper, router } = await mountSearch({ q: 'SYNTHETIC', page: '4' })
        const numbers = wrapper.findAll('.arc-page-num')
        expect(numbers.map((button) => button.text())).toEqual(['1', '2', '3', '4', '5', '6', '10'])
        expect(wrapper.findAll('.arc-page-gap')).toHaveLength(1)
        expect(numbers.find((button) => button.text() === '10')!.attributes('disabled')).toBeUndefined()
        expect(numbers.find((button) => button.text() === '1')!.attributes('disabled')).toBeUndefined()
        expect(numbers.find((button) => button.text() === '4')!.classes()).toContain('is-current')
        expect(numbers.find((button) => button.text() === '4')!.attributes('aria-current')).toBe('page')
        await numbers.find((button) => button.text() === '10')!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual({ q: 'SYNTHETIC', page: '10' })
    })

    it('可取消显示合成数据，URL 与请求同步切换 includeMock=false', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({ q: '数据治理' })
        const toggle = wrapper.get<HTMLInputElement>('#archive-include-mock')
        expect(toggle.element.checked).toBe(true)
        expect(requests[0]?.get('includeMock')).toBe('true')
        await toggle.setValue(false)
        await settle(wrapper)
        expect(router.currentRoute.value.query.includeMock).toBe('false')
        expect(requests.at(-1)?.get('includeMock')).toBe('false')
        expect(wrapper.get<HTMLInputElement>('#archive-include-mock').element.checked).toBe(false)
    })

    it('可按作者手动切换检索范围并在结果中高亮命中词', async () => {
        const requests: URLSearchParams[] = []
        respond(url => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({ q: '数据治理' })
        expect(requests[0]?.has('searchIn')).toBe(false)
        expect(wrapper.findAll('.arc-row-title .arc-hit').map((node) => node.text())).toContain('数据治理')
        const scope = wrapper.get<HTMLSelectElement>('#archive-scope')
        expect(scope.element.value).toBe('all')
        await scope.setValue('author')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toMatchObject({ q: '数据治理', searchIn: 'author' })
        expect(requests.at(-1)?.get('searchIn')).toBe('author')
        expect(requests.at(-1)?.get('q')).toBe('数据治理')
        expect(scope.element.value).toBe('author')
    })
})