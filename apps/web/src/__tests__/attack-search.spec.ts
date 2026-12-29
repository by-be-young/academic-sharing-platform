import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { configureForTest, resetForTest } from '@/api/client'
import type { Envelope, ScholarSearch, SearchResult } from '@/api/contract'
import ScholarsView from '@/views/ScholarsView.vue'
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

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-attack-search' }
}

function respond(handler: (url: string) => { status: number; body: unknown }) {
    configureForTest({
        base: '',
        trace: () => 'trace-attack-search',
        fetch: (async (input: RequestInfo | URL) => {
            const { status, body } = handler(String(input))
            return new Response(JSON.stringify(body), {
                status,
                headers: { 'Content-Type': 'application/json' },
            })
        }) as typeof fetch,
    })
}

async function settle(wrapper: ReturnType<typeof mount>): Promise<void> {
    await flushPromises()
    await wrapper.vm.$nextTick()
}

async function wait(ms: number): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, ms))
}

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

const scholarResult: ScholarSearch = {
    items: [{
        id: 'S002',
        name: '陈知行',
        institutionNames: ['示例大学'],
        claimState: 'claimed',
    }],
    total: 1,
    page: null,
    size: 20,
    nextCursor: null,
}

async function mountScholars(query: Record<string, string>) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/archive/scholars', name: 'scholars', component: ScholarsView },
            { path: '/archive/scholars/:id', name: 'scholar-detail', component: { template: '<div />' } },
            { path: '/archive/outputs', name: 'search', component: { template: '<div />' } },
            { path: '/', component: { template: '<div />' } },
        ],
    })
    await router.push({ name: 'scholars', query })
    await router.isReady()
    const wrapper = mount(ScholarsView, { global: { plugins: [router] } })
    await settle(wrapper)
    return { wrapper, router }
}

function isSuggest(url: string): boolean {
    return url.includes('/api/v1/search/suggest')
}

function suggestQuery(url: string): URLSearchParams {
    return new URL(url, 'https://gateway.invalid').searchParams
}

afterEach(() => resetForTest())

describe('检索页攻击性与边界用例', () => {
    it('仅输入空白时关闭联想且不请求联想接口', async () => {
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({})
        const input = wrapper.get('#archive-query')

        await input.setValue('   ')
        await wait(280)
        await settle(wrapper)

        expect(requests.some(isSuggest)).toBe(false)
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)
        expect(input.attributes('aria-expanded')).toBe('false')
        wrapper.unmount()
    })

    it('快速连续输入只对最终前缀发起一次联想请求，并完整编码特殊字符', async () => {
        const suggestUrls: string[] = []
        respond((url) => {
            if (isSuggest(url)) {
                suggestUrls.push(url)
                return { status: 200, body: envelope([]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({})
        const input = wrapper.get('#archive-query')

        await input.setValue('a')
        await wait(60)
        await input.setValue('a&b=中文#?')
        await wait(300)
        await settle(wrapper)

        expect(suggestUrls).toHaveLength(1)
        expect(suggestQuery(suggestUrls[0]).get('prefix')).toBe('a&b=中文#?')
        expect(suggestQuery(suggestUrls[0]).get('limit')).toBe('10')
        wrapper.unmount()
    })

    it('过期联想响应即使晚到也不会覆盖新前缀候选', async () => {
        const pending: Array<{ prefix: string; resolve: (response: Response) => void }> = []
        configureForTest({
            base: '',
            fetch: (async (input: RequestInfo | URL) => {
                const url = String(input)
                if (isSuggest(url)) {
                    return await new Promise<Response>((resolve) => {
                        pending.push({ prefix: suggestQuery(url).get('prefix') ?? '', resolve })
                    })
                }
                return new Response(JSON.stringify(envelope(oneResult)), { status: 200 })
            }) as typeof fetch,
        })
        const { wrapper } = await mountSearch({})
        const input = wrapper.get('#archive-query')

        await input.setValue('g')
        await wait(250)
        await input.setValue('gr')
        await wait(250)
        expect(pending.map((item) => item.prefix)).toEqual(['g', 'gr'])

        pending[0].resolve(new Response(JSON.stringify(envelope([
            { text: '旧候选', entityType: 'output', entityId: 'old' },
        ])), { status: 200 }))
        await settle(wrapper)
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)

        pending[1].resolve(new Response(JSON.stringify(envelope([
            { text: '新候选', entityType: 'output', entityId: 'new' },
        ])), { status: 200 }))
        await settle(wrapper)
        expect(wrapper.findAll('.arc-suggest-item').map((item) => item.text())).toEqual([expect.stringContaining('新候选')])
        expect(wrapper.text()).not.toContain('旧候选')
        wrapper.unmount()
    })

    it('联想失败、空数组、异常数据结构均静默关闭，不打断现有检索结果', async () => {
        const responses: unknown[] = [
            { status: 500, body: { code: 50001, message: 'boom', data: null, traceId: 't' } },
            { status: 200, body: envelope([]) },
            { status: 200, body: envelope(null) },
            { status: 200, body: envelope([{ text: '缺字段' }, null]) },
        ]
        let mode = 0
        respond((url) => {
            if (isSuggest(url)) {
                return responses[mode] as { status: number; body: unknown }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({ q: '治理' })

        for (const index of [0, 1, 2, 3]) {
            mode = index
            const input = wrapper.get('#archive-query')
            await input.setValue(`治理${index}`)
            await wait(260)
            await settle(wrapper)
            expect(wrapper.find('.arc-suggest').exists()).toBe(false)
            expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
            expect(wrapper.text()).not.toContain('检索暂时不可用')
            await wrapper.get('#archive-query').trigger('focus')
        }
        wrapper.unmount()
    })

    it('键盘上下循环选择、回车选中、Esc 关闭且不误导航', async () => {
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: 'graph neural networks', entityType: 'output', entityId: 'out-1' },
                    { text: 'Graph 学者', entityType: 'scholar', entityId: 'sch-1' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({})
        const input = wrapper.get('#archive-query')

        await input.setValue('gra')
        await wait(260)
        await settle(wrapper)
        expect(input.attributes('aria-expanded')).toBe('true')
        expect(input.attributes('aria-activedescendant')).toBeUndefined()

        await input.trigger('keydown', { key: 'ArrowDown' })
        expect(input.attributes('aria-activedescendant')).toBe('archive-suggest-0')
        expect(wrapper.findAll('.arc-suggest-item')[0]!.classes()).toContain('is-active')

        await input.trigger('keydown', { key: 'ArrowDown' })
        expect(input.attributes('aria-activedescendant')).toBe('archive-suggest-1')
        await input.trigger('keydown', { key: 'ArrowDown' })
        expect(input.attributes('aria-activedescendant')).toBe('archive-suggest-0')
        await input.trigger('keydown', { key: 'ArrowUp' })
        expect(input.attributes('aria-activedescendant')).toBe('archive-suggest-1')

        await input.trigger('keydown', { key: 'Escape' })
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)
        expect(router.currentRoute.value.query.q).toBeUndefined()

        await input.trigger('focus')
        await wait(260)
        await settle(wrapper)
        const reopened = wrapper.findAll('.arc-suggest-item')
        expect(reopened).toHaveLength(2)
        await input.trigger('keydown', { key: 'ArrowDown' })
        await input.trigger('keydown', { key: 'Enter' })
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBe('graph neural networks')
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)
        expect(requests.some((url) => {
            const parsed = new URL(url, 'https://gateway.invalid')
            return parsed.pathname === '/api/v1/search/outputs' && parsed.searchParams.get('q') === 'graph neural networks'
        })).toBe(true)
        wrapper.unmount()
    })

    it('未高亮候选时 Enter 不接管按键，可交给表单提交当前关键词', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '候选一', entityType: 'output', entityId: 'out-1' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({})
        const input = wrapper.get('#archive-query')
        await input.setValue('治理')
        await wait(260)
        await settle(wrapper)

        const event = new KeyboardEvent('keydown', { key: 'Enter', bubbles: true, cancelable: true })
        input.element.dispatchEvent(event)
        expect(event.defaultPrevented).toBe(false)
        expect(router.currentRoute.value.query.q).toBeUndefined()

        await wrapper.get('form.arc-searchbar').trigger('submit')
        await settle(wrapper)
        expect(router.currentRoute.value.query.q).toBe('治理')
        wrapper.unmount()
    })

    it('输入法组合输入期间的 Enter 与方向键不触发联想选择', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '候选一', entityType: 'output', entityId: 'out-1' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper, router } = await mountSearch({})
        const input = wrapper.get('#archive-query')
        await input.setValue('治理')
        await wait(260)
        await settle(wrapper)

        const enter = new KeyboardEvent('keydown', { key: 'Enter', isComposing: true, bubbles: true, cancelable: true })
        input.element.dispatchEvent(enter)
        const down = new KeyboardEvent('keydown', { key: 'ArrowDown', isComposing: true, bubbles: true, cancelable: true })
        input.element.dispatchEvent(down)

        expect(enter.defaultPrevented).toBe(false)
        expect(down.defaultPrevented).toBe(false)
        expect(input.attributes('aria-activedescendant')).toBeUndefined()
        expect(router.currentRoute.value.query.q).toBeUndefined()
        wrapper.unmount()
    })

    it('焦点移出检索区域时关闭联想，移入候选时保持打开', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '候选一', entityType: 'output', entityId: 'out-1' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({})
        const input = wrapper.get('#archive-query')
        await input.setValue('治理')
        await wait(260)
        await settle(wrapper)
        expect(wrapper.find('.arc-suggest').exists()).toBe(true)

        await wrapper.get('.arc-search-shell').trigger('focusout', { relatedTarget: document.body })
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)

        await input.trigger('focus')
        await wait(260)
        await settle(wrapper)
        const option = wrapper.get('.arc-suggest-item').element
        await wrapper.get('.arc-search-shell').trigger('focusout', { relatedTarget: option })
        expect(wrapper.find('.arc-suggest').exists()).toBe(true)
        wrapper.unmount()
    })

    it('输入后未等防抖完成即离开页面，不再发起联想请求', async () => {
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({})
        await wrapper.get('#archive-query').setValue('治理')
        wrapper.unmount()
        await wait(280)
        expect(requests.some(isSuggest)).toBe(false)
    })

    it('联想候选中的 HTML 文本被转义，不产生真实节点', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '<img src=x onerror="alert(1)">', entityType: 'output', entityId: 'out-x' },
                ]) }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({})
        await wrapper.get('#archive-query').setValue('x')
        await wait(260)
        await settle(wrapper)

        expect(wrapper.find('.arc-suggest').exists()).toBe(true)
        expect(wrapper.find('.arc-suggest img').exists()).toBe(false)
        expect(wrapper.get('.arc-suggest-item').text()).toContain('<img src=x onerror="alert(1)">')
        wrapper.unmount()
    })

    it('年份上下界忽略零计数、非数字与非正年份桶', async () => {
        const yearResult: SearchResult = {
            ...oneResult,
            facets: {
                ...oneResult.facets,
                year: [
                    { value: 'abc', count: 5 },
                    { value: '2019', count: 0 },
                    { value: '2020', count: 2 },
                    { value: '2021', count: 1 },
                    { value: '2022.5', count: 3 },
                    { value: '0', count: 2 },
                ],
            },
        }
        respond(() => ({ status: 200, body: envelope(yearResult) }))
        const { wrapper } = await mountSearch({})

        expect(wrapper.get('#year-from').attributes('min')).toBe('2020')
        expect(wrapper.get('#year-from').attributes('max')).toBe('2021')
        expect(wrapper.get('input[aria-label="结束年份"]').attributes('min')).toBe('2020')
        expect(wrapper.get('input[aria-label="结束年份"]').attributes('max')).toBe('2021')
        wrapper.unmount()
    })

    it('没有任何可用年份分面时退回 1–9999 范围', async () => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, facets: { ...oneResult.facets, year: [{ value: 'bad', count: 1 }] } }),
        }))
        const { wrapper } = await mountSearch({})

        expect(wrapper.get('#year-from').attributes('min')).toBe('1')
        expect(wrapper.get('#year-from').attributes('max')).toBe('9999')
        wrapper.unmount()
    })

    it('年份超过上限、负数与小数都收束到可用范围并清除页码', async () => {
        const yearResult: SearchResult = {
            ...oneResult,
            facets: {
                ...oneResult.facets,
                year: [{ value: '2018', count: 3 }, { value: '2024', count: 2 }],
            },
        }
        respond(() => ({ status: 200, body: envelope(yearResult) }))
        const { wrapper, router } = await mountSearch({ page: '3' })

        const from = wrapper.get('#year-from')
        await from.setValue('9999')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query.yearFrom).toBe('2024')
        expect(router.currentRoute.value.query.page).toBeUndefined()
        expect(wrapper.get<HTMLInputElement>('#year-from').element.value).toBe('2024')

        await from.setValue('-5')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query.yearFrom).toBe('2018')

        await from.setValue('2020.9')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query.yearFrom).toBe('2020')
        expect(wrapper.get<HTMLInputElement>('#year-from').element.value).toBe('2020')
        wrapper.unmount()
    })

    it('选定年份后分面收缩，起止年份仍可继续调整', async () => {
        respond((url) => {
            const params = new URL(url, 'https://gateway.invalid').searchParams
            const filtered = params.get('yearFrom') !== null && params.get('yearFrom') !== '1'
            const year = filtered
                ? [{ value: '2021', count: 1 }]
                : [{ value: '2020', count: 3 }, { value: '2021', count: 1 }, { value: '2022', count: 2 }]
            return { status: 200, body: envelope({ ...oneResult, facets: { ...oneResult.facets, year } }) }
        })
        const { wrapper, router } = await mountSearch({})
        const from = wrapper.get('#year-from')

        await from.setValue('2021')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual({ yearFrom: '2021' })
        // 带年份筛选的响应只剩 2021 一个分面桶，输入范围仍保留完整可用年份
        expect(wrapper.get('#year-from').attributes('min')).toBe('2020')
        expect(wrapper.get('#year-from').attributes('max')).toBe('2022')

        await from.setValue('2020')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual({ yearFrom: '2020' })

        const to = wrapper.get('input[aria-label="结束年份"]')
        await to.setValue('2022')
        await to.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual({ yearFrom: '2020', yearTo: '2022' })
        wrapper.unmount()
    })

    it('直接打开带年份条件的链接也能调整起止年份', async () => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, facets: { ...oneResult.facets, year: [{ value: '2021', count: 1 }] } }),
        }))
        const { wrapper, router } = await mountSearch({ yearFrom: '2021', yearTo: '2021' })
        const from = wrapper.get('#year-from')

        expect(from.attributes('min')).toBe('1')
        expect(from.attributes('max')).toBe('9999')
        await from.setValue('2020')
        await from.trigger('change')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toEqual({ yearFrom: '2020', yearTo: '2021' })
        wrapper.unmount()
    })

    it('清空结束年份会移除 URL 中的 yearTo，同时保留其他条件', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const { wrapper, router } = await mountSearch({ q: '治理', yearFrom: '2018', yearTo: '2024' })

        const to = wrapper.get('input[aria-label="结束年份"]')
        await to.setValue('')
        await to.trigger('change')
        await settle(wrapper)

        expect(router.currentRoute.value.query).toEqual({ q: '治理', yearFrom: '2018' })
        expect(wrapper.get<HTMLInputElement>('input[aria-label="结束年份"]').element.value).toBe('')
        wrapper.unmount()
    })

    it.each([
        ['abc', '1'],
        ['0', '1'],
        ['-3', '1'],
        ['2.5', '1'],
        ['Infinity', '1'],
        ['999999999999999999999', '1'],
    ])('非法页码 %s 统一按第 1 页请求，不透传脏值', async (rawPage, expectedPage) => {
        const requests: URLSearchParams[] = []
        respond((url) => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({ q: '治理', page: rawPage })

        expect(requests[0]?.get('page')).toBe(expectedPage)
        expect(requests[0]?.get('cursor')).toBeNull()
        expect(wrapper.get('.arc-pager-info').text()).toContain(`第 ${expectedPage} /`)
        wrapper.unmount()
    })

    it.each([
        [5, ['1', '2', '3', '4', '5'], 0],
        [7, ['1', '2', '3', '4', '5', '6', '7'], 0],
        [8, ['1', '2', '3', '4', '5', '8'], 1],
    ])('小页码场景 total=%s 时省略号仅在缺口出现', async (total, expectedNumbers, expectedGaps) => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, total: total * 10, page: Math.min(total, 4) }),
        }))
        const { wrapper } = await mountSearch({
            q: '治理',
            page: String(Math.min(total, total <= 7 ? 4 : 1)),
        })

        expect(wrapper.findAll('.arc-page-num').map((button) => button.text())).toEqual(expectedNumbers)
        expect(wrapper.findAll('.arc-page-gap')).toHaveLength(expectedGaps)
        wrapper.unmount()
    })

    it.each([
        [8, 1, ['1', '2', '3', '4', '5', '8'], 1],
        [8, 3, ['1', '2', '3', '4', '5', '8'], 1],
        [8, 4, ['1', '2', '3', '4', '5', '6', '7', '8'], 0],
        [8, 6, ['1', '4', '5', '6', '7', '8'], 1],
        [100, 4, ['1', '2', '3', '4', '5', '6', '100'], 1],
        [104128, 1, ['1', '2', '3', '4', '5', '104128'], 1],
        [104128, 3, ['1', '2', '3', '4', '5', '104128'], 1],
        [104128, 4, ['1', '2', '3', '4', '5', '6', '104128'], 1],
        [104128, 1009, ['1', '1007', '1008', '1009', '1010', '1011', '104128'], 2],
        [104128, 104126, ['1', '104124', '104125', '104126', '104127', '104128'], 1],
        [104128, 104128, ['1', '104124', '104125', '104126', '104127', '104128'], 1],
    ])(
        '页码条在 total=%s、current=%s 时显示首末页与当前页前后各两页',
        async (total, current, expectedNumbers, expectedGaps) => {
            respond(() => ({
                status: 200,
                body: envelope({ ...oneResult, page: null, total: total * 10, nextCursor: 'next-cursor' }),
            }))
            const { wrapper } = await mountSearch({
                q: '治理',
                page: String(current),
                ...(current > 1000 ? { cursor: 'cursor-1' } : {}),
            })

            const numbers = wrapper.findAll('.arc-page-num')
            expect(numbers.map((button) => button.text())).toEqual(expectedNumbers)
            expect(wrapper.findAll('.arc-page-gap')).toHaveLength(expectedGaps)
            numbers.forEach((button) => expect(button.classes()).not.toContain('is-boundary'))
            const currentButton = numbers.find((button) => button.text() === String(current))!
            expect(currentButton.classes()).toContain('is-current')
            expect(currentButton.attributes('disabled')).toBeDefined()
            wrapper.unmount()
        },
    )

    it('深页中超过直接跳转窗口的页码显示但禁用，仅当前页与一万条内页码可操作', async () => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, page: null, total: 1041280, nextCursor: 'next-cursor' }),
        }))
        const { wrapper } = await mountSearch({ q: '治理', page: '1009', cursor: 'cursor-1' })
        const buttons = wrapper.findAll('.arc-page-num')
        expect(buttons.map((button) => button.text())).toEqual(['1', '1007', '1008', '1009', '1010', '1011', '104128'])
        const state = Object.fromEntries(
            buttons.map((button) => [button.text(), button.attributes('disabled') === undefined]),
        )
        expect(state).toEqual({
            '1': true,
            '1007': false,
            '1008': false,
            '1009': false,
            '1010': false,
            '1011': false,
            '104128': false,
        })
        expect(buttons.find((button) => button.text() === '1009')!.classes()).toContain('is-current')
        expect(buttons.find((button) => button.text() === '1')!.attributes('title')).toBeUndefined()
        wrapper.unmount()
    })

    it('跳页输入拒绝零、负数、小数、非数字、越界、深页与当前页，合法页码可跳转', async () => {
        respond(() => ({
            status: 200,
            body: envelope({ ...oneResult, total: 120000, page: 5 }),
        }))
        const { wrapper, router } = await mountSearch({ q: '治理', page: '5' })
        const input = wrapper.get('#page-jump')
        const button = wrapper.get('.arc-page-go')

        expect(input.attributes('min')).toBe('1')
        expect(input.attributes('max')).toBe('1000')
        for (const invalid of ['0', '-1', '1.5', 'abc', '1001', '1200', '999999', '5']) {
            await input.setValue(invalid)
            expect(button.attributes('disabled')).toBeDefined()
            await wrapper.get('.arc-pager-jump').trigger('submit')
            await settle(wrapper)
            expect(router.currentRoute.value.query.page).toBe('5')
        }

        await input.setValue('120')
        expect(button.attributes('disabled')).toBeUndefined()
        await wrapper.get('.arc-pager-jump').trigger('submit')
        await settle(wrapper)
        expect(router.currentRoute.value.query.page).toBe('120')
        expect(router.currentRoute.value.query.cursor).toBeUndefined()
        wrapper.unmount()
    })

    it('仅成功响应到达时替换结果节点并重播一次动画，加载中保持旧节点', async () => {
        let resolveSecond: ((response: Response) => void) | undefined
        let call = 0
        configureForTest({
            base: '',
            fetch: (async () => {
                call += 1
                if (call === 1) return new Response(JSON.stringify(envelope(oneResult)), { status: 200 })
                return await new Promise<Response>((resolve) => { resolveSecond = resolve })
            }) as typeof fetch,
        })
        const { wrapper } = await mountSearch({ q: '治理' })
        const before = wrapper.get('.arc-swap').element

        const sortGroup = wrapper.get('[role="radiogroup"][aria-label="排序方式"]')
        await sortGroup.findAll('[role="radio"]').find((button) => button.text().includes('被引'))!.trigger('click')
        await settle(wrapper)

        expect(resolveSecond).toBeTypeOf('function')
        expect(wrapper.get('.arc-swap').element).toBe(before)
        expect(wrapper.get('.arc-results-body').classes()).toContain('is-updating')

        resolveSecond!(new Response(JSON.stringify(envelope(oneResult)), { status: 200 }))
        await settle(wrapper)
        expect(wrapper.get('.arc-swap').element).not.toBe(before)
        expect(wrapper.findAll('.arc-swap')).toHaveLength(1)
        expect(wrapper.get('.arc-results-body').classes()).not.toContain('is-updating')
        wrapper.unmount()
    })

    it('结果标题与作者含脚本/标签文本时按纯文本渲染，不产生可执行节点', async () => {
        const nasty = '<img src=x onerror=alert(1)><script>window.__xss=1</script>'
        respond(() => ({
            status: 200,
            body: envelope({
                ...oneResult,
                items: [{
                    ...oneResult.items[0]!,
                    title: nasty,
                    authors: [{ id: '1', name: nasty, institutionNames: [nasty], claimState: 'claimed' }],
                }],
            }),
        }))
        const { wrapper } = await mountSearch({ q: 'xss' })

        expect(wrapper.text()).toContain(nasty)
        expect(wrapper.find('.arc-results img').exists()).toBe(false)
        expect(wrapper.find('.arc-results script').exists()).toBe(false)
        expect(wrapper.find('.arc-row-title a').attributes('title')).toBe(nasty)
        wrapper.unmount()
    })

    it('超长关键词（2000 字符）提交后完整保留在 URL 与请求中', async () => {
        const requests: URLSearchParams[] = []
        respond((url) => {
            requests.push(new URL(url, 'https://gateway.invalid').searchParams)
            return { status: 200, body: envelope(emptyResult) }
        })
        const { wrapper, router } = await mountSearch({})
        const longKeyword = '检'.repeat(2000)

        await wrapper.get('#archive-query').setValue(longKeyword)
        await wrapper.get('form.arc-searchbar').trigger('submit')
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBe(longKeyword)
        expect(requests.at(-1)?.get('q')).toBe(longKeyword)
        expect(wrapper.text()).toContain('没有找到匹配的成果')
        expect(wrapper.find('.arc-pager').exists()).toBe(false)
        wrapper.unmount()
    })

    it('500 错误显示 traceId 与重试入口，重试成功恢复结果', async () => {
        let call = 0
        respond(() => {
            call += 1
            if (call === 1) {
                return {
                    status: 500,
                    body: { code: 50001, message: 'internal error', data: null, traceId: 'trace-500' },
                }
            }
            return { status: 200, body: envelope(oneResult) }
        })
        const { wrapper } = await mountSearch({ q: '治理' })

        expect(wrapper.text()).toContain('检索暂时不可用')
        expect(wrapper.text()).toContain('internal error')
        expect(wrapper.text()).toContain('trace-500')
        const retry = wrapper.findAll('button').find((button) => button.text().includes('重试'))!
        await retry.trigger('click')
        await settle(wrapper)

        expect(call).toBe(2)
        expect(wrapper.findAll('.arc-row')).toHaveLength(1)
        wrapper.unmount()
    })

    it('响应缺少 items 或 facets 字段时显示错误态而不是整页崩溃', async () => {
        const brokenResponses = [
            null,
            {},
            { ...oneResult, items: undefined },
            { ...oneResult, facets: undefined },
            { ...oneResult, facets: { ...oneResult.facets, year: null } },
        ]
        for (const data of brokenResponses) {
            resetForTest()
            respond(() => ({ status: 200, body: envelope(data) }))
            const { wrapper } = await mountSearch({ q: '治理' })
            expect(wrapper.text()).toContain('检索暂时不可用')
            expect(wrapper.text()).toContain('检索响应格式异常')
            expect(wrapper.find('.arc-row').exists()).toBe(false)
            wrapper.unmount()
        }
    })

    it('响应 size 为 0 或负数时按默认每页 10 条计算总页数，不产生 Infinity/NaN', async () => {
        for (const size of [0, -5, Number.NaN]) {
            resetForTest()
            respond(() => ({ status: 200, body: envelope({ ...oneResult, total: 25, size }) }))
            const { wrapper } = await mountSearch({ q: '治理' })
            const info = wrapper.get('.arc-pager-info').text()
            expect(info).toContain('第 1 / 3 页')
            expect(info).not.toContain('Infinity')
            expect(info).not.toContain('NaN')
            wrapper.unmount()
        }
    })
})

describe('学者目录攻击性与边界用例', () => {
    it('联想只保留学者实体，成果候选不混入姓名输入', async () => {
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '成果标题候选', entityType: 'output', entityId: 'out-1' },
                    { text: '陈知行', entityType: 'scholar', entityId: 'S002' },
                ]) }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper } = await mountScholars({ q: '陈' })
        const input = wrapper.get('#scholar-query')
        await input.setValue('陈知')
        await wait(260)
        await settle(wrapper)

        expect(wrapper.findAll('.arc-suggest-item')).toHaveLength(1)
        expect(wrapper.get('.arc-suggest-item').text()).toContain('陈知行')
        expect(wrapper.text()).not.toContain('成果标题候选')
        expect(requests.some(isSuggest)).toBe(true)
        wrapper.unmount()
    })

    it('联想只有成果候选时列表保持关闭且不错误展示成果', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '成果标题候选', entityType: 'output', entityId: 'out-1' },
                ]) }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper } = await mountScholars({ q: '陈' })
        const input = wrapper.get('#scholar-query')
        await input.setValue('陈知')
        await wait(260)
        await settle(wrapper)

        expect(wrapper.find('.arc-suggest').exists()).toBe(false)
        expect(input.attributes('aria-expanded')).toBe('false')
        wrapper.unmount()
    })

    it('键盘选中或点击学者联想后更新关键词并只按姓名检索', async () => {
        respond((url) => {
            if (isSuggest(url)) {
                return { status: 200, body: envelope([
                    { text: '陈知行', entityType: 'scholar', entityId: 'S002' },
                ]) }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper, router } = await mountScholars({ q: '陈' })
        const input = wrapper.get('#scholar-query')
        await input.setValue('陈知')
        await wait(260)
        await settle(wrapper)

        await input.trigger('keydown', { key: 'ArrowDown' })
        expect(input.attributes('aria-activedescendant')).toBe('scholar-suggest-0')
        await input.trigger('keydown', { key: 'Enter' })
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBe('陈知行')
        expect(wrapper.find('.arc-suggest').exists()).toBe(false)
        wrapper.unmount()
    })

    it('学者姓名与机构含 HTML 时按纯文本展示，缺失机构时回退为机构未详', async () => {
        const nasty = '<img src=x onerror=alert(1)>'
        respond(() => ({
            status: 200,
            body: envelope({
                ...scholarResult,
                items: [
                    { ...scholarResult.items[0]!, name: nasty, institutionNames: [nasty] },
                    { ...scholarResult.items[0]!, id: 'S003', name: '无机构', institutionNames: undefined as unknown as string[] },
                ],
            }),
        }))
        const { wrapper } = await mountScholars({ q: 'x' })

        expect(wrapper.find('.arc-scholar-grid img').exists()).toBe(false)
        expect(wrapper.findAll('.arc-scholar-name').map((item) => item.text())).toEqual([nasty, '无机构'])
        expect(wrapper.findAll('.arc-scholar-inst')[1]!.text()).toContain('机构未详')
        wrapper.unmount()
    })

    it('学者检索 403/500 分别显示无权限与错误态，不渲染卡片', async () => {
        for (const [status, expected] of [[403, '无权检索学者'], [500, '学者检索暂时不可用']] as const) {
            resetForTest()
            respond(() => ({
                status,
                body: { code: status * 100 + 1, message: '失败', data: null, traceId: `trace-${status}` },
            }))
            const { wrapper } = await mountScholars({ q: '陈' })
            expect(wrapper.text()).toContain(expected)
            expect(wrapper.findAll('.arc-scholar')).toHaveLength(0)
            wrapper.unmount()
        }
    })

    it('学者响应缺少 items 时显示错误态而不是崩溃', async () => {
        respond(() => ({ status: 200, body: envelope({ total: 1 }) }))
        const { wrapper } = await mountScholars({ q: '陈' })
        expect(wrapper.text()).toContain('学者检索暂时不可用')
        expect(wrapper.text()).toContain('学者检索响应格式异常')
        wrapper.unmount()
    })

    it('无关键词且最近成果接口失败时降级为空态，不显示骨架屏', async () => {
        respond(() => ({
            status: 500,
            body: { code: 50001, message: 'recent failed', data: null, traceId: 'trace-recent' },
        }))
        const { wrapper } = await mountScholars({})

        expect(wrapper.text()).toContain('暂时没有可速览的作者')
        expect(wrapper.find('.arc-scholar-grid').exists()).toBe(false)
        expect(wrapper.text()).not.toContain('正在检索学者')
        wrapper.unmount()
    })

    it('无关键词且最近成果作者重复或缺失时去重并最多展示 8 位', async () => {
        const manyAuthors = Array.from({ length: 12 }, (_, index) => ({
            id: `A${index % 10}`,
            name: `作者${index % 10}`,
            institutionNames: [],
            claimState: 'claimed',
        }))
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            if (url.includes('/api/v1/search/outputs')) {
                return {
                    status: 200,
                    body: envelope({
                        ...oneResult,
                        items: [{ ...oneResult.items[0]!, authors: manyAuthors }],
                    }),
                }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper } = await mountScholars({})

        expect(wrapper.findAll('.arc-author-chip')).toHaveLength(8)
        expect(wrapper.findAll('.arc-author-chip-name').map((chip) => chip.text())).toEqual([
            '作者0', '作者1', '作者2', '作者3', '作者4', '作者5', '作者6', '作者7',
        ])
        expect(requests.some((url) => url.includes('/api/v1/search/scholars') && url.includes('q=%E4%BD%9C%E8%80%850'))).toBe(true)
        wrapper.unmount()
    })

    it('清空关键词后输入框保持为空并停在空态，不再自动填回首位作者', async () => {
        const requests: string[] = []
        respond((url) => {
            requests.push(url)
            if (url.includes('/api/v1/search/outputs')) {
                return {
                    status: 200,
                    body: envelope({
                        ...oneResult,
                        items: [{
                            ...oneResult.items[0]!,
                            authors: [
                                { id: 'A0', name: '默认作者', institutionNames: [], claimState: 'claimed' },
                                { id: 'A1', name: '次位作者', institutionNames: [], claimState: 'claimed' },
                            ],
                        }],
                    }),
                }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper, router } = await mountScholars({})
        await settle(wrapper)
        await settle(wrapper)
        const input = wrapper.get('#scholar-query').element as HTMLInputElement
        expect(router.currentRoute.value.query.q).toBe('默认作者')
        expect(input.value).toBe('默认作者')
        expect(wrapper.findAll('.arc-scholar')).toHaveLength(1)
        const searchesBefore = requests.filter((url) => url.includes('/api/v1/search/scholars')).length

        await wrapper.get('.arc-searchbar-clear').trigger('click')
        await settle(wrapper)
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBeUndefined()
        expect(input.value).toBe('')
        expect(wrapper.find('.arc-searchbar-clear').exists()).toBe(false)
        expect(wrapper.findAll('.arc-scholar')).toHaveLength(0)
        expect(wrapper.findAll('.arc-author-chip')).toHaveLength(2)
        expect(wrapper.text()).toContain('输入姓名检索学者')
        expect(wrapper.text()).not.toContain('暂时没有可速览的作者')
        expect(requests.filter((url) => url.includes('/api/v1/search/scholars')).length).toBe(searchesBefore)

        // 清空后仍可点选速览作者重新发起检索。
        await wrapper.findAll('.arc-author-chip')[1]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query.q).toBe('次位作者')
        expect(input.value).toBe('次位作者')
        expect(wrapper.findAll('.arc-scholar')).toHaveLength(1)
        wrapper.unmount()
    })

    it('提交空关键词同样清空并停在空态，不自动填回首位作者', async () => {
        respond((url) => {
            if (url.includes('/api/v1/search/outputs')) {
                return {
                    status: 200,
                    body: envelope({
                        ...oneResult,
                        items: [{
                            ...oneResult.items[0]!,
                            authors: [{ id: 'A0', name: '默认作者', institutionNames: [], claimState: 'claimed' }],
                        }],
                    }),
                }
            }
            return { status: 200, body: envelope(scholarResult) }
        })
        const { wrapper, router } = await mountScholars({ q: '默认作者' })
        const input = wrapper.get('#scholar-query')
        await input.setValue('   ')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBeUndefined()
        expect((input.element as HTMLInputElement).value).toBe('')
        expect(wrapper.findAll('.arc-scholar')).toHaveLength(0)
        expect(wrapper.find('.arc-scholar-grid').exists()).toBe(false)
        wrapper.unmount()
    })
})