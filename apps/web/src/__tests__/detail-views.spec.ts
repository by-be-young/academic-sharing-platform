import { mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { configureForTest, resetForTest } from '@/api/client'
import type { Envelope } from '@/api/contract'
import OutputView from '@/views/OutputView.vue'
import ScholarView from '@/views/ScholarView.vue'
import ScholarsView from '@/views/ScholarsView.vue'

function respond(handler: (url: string) => { status: number; body: unknown }): void {
    configureForTest({
        base: '',
        trace: () => 'trace-detail',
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
    return { code: 0, message: 'ok', data, traceId: 'trace-detail' }
}

function routerAt(path: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/scholars/:id', component: ScholarView },
            { path: '/outputs/:id', component: OutputView },
            { path: '/search', component: { template: '<div />' } },
            { path: '/scholars', component: ScholarsView },
        ],
    })
    router.push(path)
    return router
}

async function settle(wrapper: ReturnType<typeof mount>): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, 0))
    await new Promise((resolve) => setTimeout(resolve, 0))
    await wrapper.vm.$nextTick()
}

describe('页面 03 门户：局部失败', () => {
    afterEach(() => resetForTest())

    it('同名学者按机构区分，点击第二张卡进入对应门户', async () => {
        const items = ['样本机构11', '样本机构12'].map((name, i) =>
            ({ id: String(i + 1), name: '林一', institutionNames: [name], claimState: i ? 'unclaimed' : 'claimed' }))
        respond(url => ({ status: 200, body: envelope({
            items: new URL(url, 'https://gateway.invalid').searchParams.get('q') === '林一' ? items : [],
            total: 2, page: 1, size: 20,
        }) }))
        const router = routerAt('/scholars')
        await router.isReady()
        const wrapper = mount(ScholarsView, { global: { plugins: [router] } })
        await wrapper.get('#scholar-query').setValue('林一')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)
        const cards = wrapper.findAll('.scholar-card')
        expect(cards).toHaveLength(2)
        expect(cards[0]!.text()).toContain('样本机构11')
        expect(cards[1]!.text()).toContain('样本机构12')
        await cards[1]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.path).toBe('/scholars/2')
    })

    it('研究领域不可用时仅该板块降级，成果计数照常展示', async () => {
        respond(url => url.includes('/timeline')
            ? { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            : ({
            status: 200,
            body: envelope({
                scholar: { id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed', orcid: null },
                researchFields: null,
                outputCounts: { paper: 3, patent: 1, project: 0, award: 0 },
                panelStatus: {
                    researchFields: { state: 'unavailable', dataAsOf: null },
                    outputCounts: { state: 'ready', dataAsOf: '2026-12-07T10:00:00Z' },
                },
                version: 1,
            }),
        }))
        const router = routerAt('/scholars/900001')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('林一')
        expect(wrapper.text()).toContain('该板块暂时不可用')
        expect(wrapper.text()).toContain('成果计数')
        expect(wrapper.text()).toContain('3')
        expect(wrapper.text()).not.toContain('门户暂时不可用')
    })

    it('门户不存在时显示未找到，不显示空壳档案', async () => {
        respond(() => ({ status: 404, body: { code: 40401, message: 'Scholar not found', details: [], traceId: 'trace-404' } }))
        const router = routerAt('/scholars/9999')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('未找到该学者档案')
    })
})

describe('页面 04 成果详情：权限与局部失败', () => {
    afterEach(() => resetForTest())

    it('非公开成果返回 403 时整页无权限，不渲染正文', async () => {
        respond(() => ({ status: 403, body: { code: 40301, message: 'Output access denied', details: [], traceId: 'trace-403' } }))
        const router = routerAt('/outputs/900005')
        await router.isReady()
        const wrapper = mount(OutputView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('无权查看这项成果')
        expect(wrapper.text()).not.toContain('来源追溯')
    })

    it.each(['成功', '空字段', '失败'])('补充信息%s时正文、引用及来源独立可用', async (scenario) => {
        const writeText = vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
        vi.spyOn(window, 'navigator', 'get').mockReturnValue(
            Object.assign(Object.create(navigator), { clipboard: { writeText } }),
        )
        respond((url) => {
            if (url === '/api/v1/outputs/900001/supplement') {
                if (scenario === '失败') return { status: 500, body: { code: 50001, message: 'failed' } }
                const generated = scenario === '成功'
                return { status: 200, body: envelope({ generated, questions: [],
                    contributions: generated ? ['方法说明'] : [],
                    links: generated ? [{ kind: 'source', url: 'https://example.org/source' },
                        { kind: 'code', url: 'javascript:alert(1)' }] : [] }) }
            }
            if (url.includes('/related')) {
                return { status: 500, body: { code: 50001, message: 'related failed', details: [], traceId: 'trace-500' } }
            }
            if (url.includes('/source-completeness')) {
                return { status: 200, body: envelope({ sourceCount: 1, registeredSourceCount: 0, missingFields: [], ruleVersion: 'SRC-COMP-1' }) }
            }
            return {
                status: 200,
                body: envelope({
                    summary: {
                        id: '900001', type: 'paper', title: 'SYNTHETIC 学术成果平台的数据治理方法研究',
                        authors: [{ id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
                        relatedDate: { value: '2024', precision: 'year' }, citationCount: 12,
                    },
                    abstract: '提出一套可追溯治理方法。',
                    sources: [{ sourceId: '900401', url: 'https://example.org/1', collectedAt: '2026-11-12T02:00:00Z' }],
                    typeDetails: { type: 'paper', doi: null, venue: null, keywords: [], citationCount: 12 },
                    authorships: [{ scholarId: '900001', name: '林一', authorOrder: 1, role: null, institutionIds: ['900101'] }],
                    institutions: [{ id: '900101', name: '示例大学' }],
                    fields: ['0812'],
                    keywords: [],
                    relatedOutputs: [],
                }),
            }
        })
        const router = routerAt('/outputs/900001')
        await router.isReady()
        const wrapper = mount(OutputView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
        expect(wrapper.text()).toContain('来源追溯')
        const notice = wrapper.get('.notice').text().replace(/\s+/g, '')
        for (const label of ['已挂接1条来源', '已准入0条', '缺失字段：无', 'SRC-COMP-1', '不是学术质量评分']) {
            expect(notice).toContain(label)
        }
        expect(wrapper.text()).toContain('相关成果暂时无法读取')
        const panel = wrapper.get('.supplement')
        if (scenario === '成功') {
            expect(panel.text()).toContain('自动生成')
            expect(panel.text()).toContain('方法说明')
            expect(panel.findAll('a')).toHaveLength(1)
            expect(panel.get('a').attributes('href')).toBe('https://example.org/source')
        } else {
            expect(panel.text()).toContain(scenario === '失败' ? '暂时无法读取' : '暂无补充信息')
            expect(panel.text()).not.toContain('自动生成')
        }
        const copy = wrapper.get('.record-body button')
        await copy.trigger('click')
        await settle(wrapper)
        expect(writeText).toHaveBeenCalledWith(expect.stringMatching(/合成样例.*林一.*数据治理方法研究.*2024.*900001/))
        expect(wrapper.text()).toContain('引用已复制')
        await copy.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('复制失败')
    })
})
