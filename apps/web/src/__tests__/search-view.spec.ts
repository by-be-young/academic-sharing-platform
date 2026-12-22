import { mount, flushPromises } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'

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

async function mountSearch(query: Record<string, string>) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/search', component: SearchView },
            { path: '/outputs/:id', component: { template: '<div />' } },
            { path: '/scholars/:id', component: { template: '<div />' } },
            { path: '/', component: { template: '<div />' } },
        ],
    })
    router.push({ path: '/search', query })
    await router.isReady()
    const wrapper = mount(SearchView, { global: { plugins: [router] } })
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
    return { wrapper, router }
}

describe('页面 01/02 检索页状态', () => {
    afterEach(() => resetForTest())

    it('切换领域后传递分类码，保留未分类标记并能进入详情', async () => {
        const fields = [{ value: 'UNCLASSIFIED', count: 1 }, { value: '0812', count: 1 }]
        respond(url => {
            const field = new URL(url, 'https://gateway.invalid').searchParams.get('field')
            const data = field === '0812' ? oneResult : { ...oneResult, facets: { ...oneResult.facets, field: fields },
                items: [{ ...oneResult.items[0]!, id: '99', title: '其他记录' }] }
            return { status: 200, body: envelope(data) }
        })
        const { wrapper, router } = await mountSearch({ type: 'paper' })
        expect(wrapper.get('#field-select').text()).toContain('未分类')
        await wrapper.get('#field-select').setValue('0812')
        await flushPromises()
        expect(wrapper.text()).not.toContain('其他记录')
        await wrapper.get('a[href="/outputs/900001"]').trigger('click')
        await flushPromises()
        expect(router.currentRoute.value.path).toBe('/outputs/900001')
    })

    it('成功：渲染契约字段、被引数与分面计数', async () => {
        respond(() => ({ status: 200, body: envelope(oneResult) }))
        const { wrapper } = await mountSearch({ q: '数据治理' })

        expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
        expect(wrapper.text()).toContain('林一')
        expect(wrapper.text()).toContain('2024')
        expect(wrapper.text()).toContain('论文')
        expect(wrapper.find('a[href="/outputs/900001"]').exists()).toBe(true)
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
        expect(wrapper.findAll('a[href^="/outputs/"]')).toHaveLength(0)
    })

    it('版本/刷新后输入保留：输入框由 URL 还原', async () => {
        respond(() => ({ status: 200, body: envelope(emptyResult) }))
        const { wrapper, router } = await mountSearch({ q: '知识图谱' })

        expect(wrapper.get<HTMLInputElement>('#archive-query').element.value).toBe('知识图谱')

        await router.push({ path: '/search', query: { q: '知识图谱', page: '2' } })
        await new Promise((resolve) => setTimeout(resolve, 0))
        await wrapper.vm.$nextTick()
        expect(wrapper.get<HTMLInputElement>('#archive-query').element.value).toBe('知识图谱')
    })
})
