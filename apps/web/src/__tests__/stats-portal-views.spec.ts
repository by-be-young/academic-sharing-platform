import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'
import type { Component } from 'vue'

import { api, configureForTest, resetForTest } from '@/api/client'
import type { Envelope } from '@/api/contract'
import ProfileManageView from '@/views/ProfileManageView.vue'
import ScholarView from '@/views/ScholarView.vue'
import StatsView from '@/views/StatsView.vue'

interface MockResult {
    status: number
    body: unknown
    headers?: Record<string, string>
}

interface RecordedCall {
    url: string
    method: string
    headers: Record<string, string>
    body: unknown
}

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-c2-08' }
}

/** 安装可控 fetch：记录请求并按 URL/方法返回固定信封与响应头。 */
function respond(handler: (url: string, init?: RequestInit) => MockResult): RecordedCall[] {
    const calls: RecordedCall[] = []
    configureForTest({
        base: '',
        trace: () => 'trace-c2-08',
        fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
            const url = String(input)
            const method = init?.method ?? 'GET'
            calls.push({
                url,
                method,
                headers: (init?.headers ?? {}) as Record<string, string>,
                body: typeof init?.body === 'string' ? JSON.parse(init.body) : init?.body,
            })
            const result = handler(url, init)
            return new Response(JSON.stringify(result.body), {
                status: result.status,
                headers: { 'Content-Type': 'application/json', ...(result.headers ?? {}) },
            })
        }) as typeof fetch,
    })
    return calls
}

async function settle(wrapper: ReturnType<typeof mount>): Promise<void> {
    await flushPromises()
    await wrapper.vm.$nextTick()
    await flushPromises()
    await wrapper.vm.$nextTick()
}

async function mountAt(component: Component, path: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/stats', component: StatsView },
            { path: '/scholars/:id', component: ScholarView },
            { path: '/profile/manage', component: ProfileManageView },
            { path: '/outputs/:id', component: { template: '<div />' } },
            { path: '/search', component: { template: '<div />' } },
            { path: '/scholars', component: { template: '<div />' } },
            { path: '/claim', component: { template: '<div />' } },
        ],
    })
    await router.push(path)
    await router.isReady()
    const wrapper = mount(component, { global: { plugins: [router] } })
    await settle(wrapper)
    return { wrapper, router }
}

const meta = {
    snapshotId: 'snap-1',
    metricVersion: 'metric-v1',
    dataAsOf: '2026-12-01T00:00:00Z',
    generatedAt: '2026-12-01T01:00:00Z',
    scope: { yearFrom: null, yearTo: null, field: '0812', institutionId: null },
    isMock: false,
}

const overviewReady = {
    state: 'ready',
    snapshot: {
        meta,
        dataStatus: 'available',
        result: {
            effectiveOutputs: 4,
            scholars: 3,
            institutions: 2,
            outputsByType: { paper: 2, patent: 1, project: 1, award: 0 },
            unknownYearOutputs: 1,
            unknownInstitutionOutputs: 1,
        },
    },
}

const rankingsReady = {
    state: 'ready',
    snapshot: {
        meta,
        dataStatus: 'available',
        result: [
            { institutionId: 'I1', name: '示例大学', rank: 1, outputCount: 3, claimedOutputCount: 1 },
            { institutionId: 'I2', name: '示例研究院', rank: 1, outputCount: 3, claimedOutputCount: 0 },
        ],
        page: 1,
        size: 10,
        total: 12,
    },
}

const trendsReady = {
    state: 'ready',
    snapshot: {
        meta,
        dataStatus: 'available',
        result: [
            { year: 2025, outputCount: 2, yearOnYear: null, comparisonStatus: 'no_base_period' },
            { year: 2026, outputCount: 4, yearOnYear: 1, comparisonStatus: 'comparable' },
        ],
    },
}

const forecastReady = {
    state: 'ready',
    history: [{ period: '2025', value: 2 }],
    forecast: [{ period: '2027', value: 5 }],
    method: 'MA3',
    mae: 0.5,
    baselineMae: 0.75,
}

const networkReady = {
    state: 'ready',
    snapshot: {
        meta,
        dataStatus: 'available',
        result: {
            nodes: [
                { id: 'S1', name: '林一', degreeCentrality: 0.5 },
                { id: 'S2', name: '周以宁', degreeCentrality: 0.5 },
                { id: 'S3', name: '沈序', degreeCentrality: 0 },
            ],
            edges: [{ source: 'S1', target: 'S2', sharedOutputCount: 1 }],
            calculationNodeCount: 3,
        },
    },
}

const pathNoPath = { state: 'no_path', snapshotId: 'snap-1', scholarIds: [] }
const centralityReady = { state: 'ready', snapshotId: 'snap-1', degreeCentrality: 0.5 }

const portalReady = {
    scholar: { id: 'S1', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed', orcid: null },
    researchFields: ['0812'],
    outputCounts: { paper: 1, patent: 0, project: 0, award: 0 },
    panelStatus: {
        researchFields: { state: 'ready', dataAsOf: '2026-12-01T00:00:00Z' },
        outputCounts: { state: 'ready', dataAsOf: '2026-12-01T00:00:00Z' },
    },
    version: 1,
}

const outputItem = {
    id: 'P1',
    type: 'paper',
    title: '可解释学术网络分析',
    authors: [{ id: 'S1', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
    relatedDate: { value: '2025', precision: 'year' },
    citationCount: 3,
}

function statsHandler(overrides: Record<string, () => MockResult> = {}) {
    return (url: string): MockResult => {
        for (const [key, value] of Object.entries(overrides)) {
            if (url.includes(key)) return value()
        }
        if (url.includes('/api/v1/stats/overview')) return { status: 200, body: envelope(overviewReady) }
        if (url.includes('/api/v1/stats/rankings')) {
            const page = new URL(url, 'http://local').searchParams.get('page') ?? '1'
            return {
                status: 200,
                body: envelope({
                    ...rankingsReady,
                    snapshot: { ...rankingsReady.snapshot, page: Number(page) },
                }),
            }
        }
        if (url.includes('/api/v1/stats/trends')) return { status: 200, body: envelope(trendsReady) }
        if (url.includes('/forecast')) return { status: 200, body: envelope(forecastReady) }
        if (url.includes('/path')) return { status: 200, body: envelope(pathNoPath) }
        if (url.includes('/centrality')) return { status: 200, body: envelope(centralityReady) }
        if (url.includes('/api/v1/stats/network/')) return { status: 200, body: envelope(networkReady) }
        if (url.includes('/related')) return { status: 200, body: envelope({ items: [], basis: 'publicTitleAndKeywords' }) }
        return { status: 200, body: envelope({}) }
    }
}

function scholarHandler(overrides: Record<string, () => MockResult> = {}) {
    return (url: string, init?: RequestInit): MockResult => {
        for (const [key, value] of Object.entries(overrides)) {
            if (url.includes(key)) return value()
        }
        if (url.includes('/completeness')) return { status: 200, body: envelope({ missingItems: [] }) }
        if (url.includes('/coauthors')) {
            return {
                status: 200,
                body: envelope([{ id: 'S2', name: '周以宁', institutionNames: ['示例大学'], claimState: 'unclaimed' }]),
                headers: { 'X-Snapshot-Id': 'snap-co-1', 'X-Page': '1', 'X-Page-Size': '20', 'X-Total-Count': '1' },
            }
        }
        if (url.includes('/timeline')) return { status: 200, body: envelope({ items: [outputItem], total: 1, page: 1, size: 20 }) }
        if (url.includes('/outputs') && (init?.method ?? 'GET') === 'GET') {
            return { status: 200, body: envelope({ items: [outputItem], total: 1, page: 1, size: 20, nextCursor: null }) }
        }
        if (url.includes('/api/v1/scholars/S1')) return { status: 200, body: envelope(portalReady) }
        return { status: 200, body: envelope({}) }
    }
}

function profileHandler(overrides: Record<string, () => MockResult> = {}) {
    return (url: string, init?: RequestInit): MockResult => {
        const method = init?.method ?? 'GET'
        for (const [key, value] of Object.entries(overrides)) {
            const [expectedMethod, keyUrl] = key.includes('::') ? key.split('::') : ['', key]
            if ((!expectedMethod || expectedMethod === method) && url.includes(keyUrl)) return value()
        }
        if (url.includes('/completeness')) return { status: 200, body: envelope({ missingItems: [] }) }
        if (url.includes('/outputs') && method === 'GET') {
            return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 10, nextCursor: null }) }
        }
        if (url.includes('/api/v1/scholars/S1') && method === 'GET') {
            return { status: 200, body: envelope(portalReady) }
        }
        if (url.includes('/api/v1/scholars/S1') && (method === 'PATCH' || method === 'PUT')) {
            return { status: 200, body: envelope({ id: 'S1', version: 2 }) }
        }
        if (url.includes('/api/v1/scholars/S1/outputs') && method === 'POST') {
            return { status: 201, body: envelope({ id: 'P9', version: 1 }) }
        }
        return { status: 200, body: envelope({}) }
    }
}

describe('页面 06 统计：真实接口接入与状态', () => {
    afterEach(() => resetForTest())

    it('未填写必填领域时显示引导，不发起任何统计请求', async () => {
        const calls = respond(statsHandler())
        const { wrapper } = await mountAt(StatsView, '/stats')

        expect(calls).toHaveLength(0)
        expect(wrapper.text()).toContain('请先选择领域')
        expect(wrapper.text()).not.toContain('项有效成果')
    })

    it('按 URL 范围加载总览、排名、趋势、预测、网络与中心度', async () => {
        respond(statsHandler())
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812&scholarId=S1&targetScholarId=S2')

        expect(wrapper.text()).toContain('统计总览')
        expect(wrapper.text()).toContain('项有效成果')
        expect(wrapper.text()).toContain('示例大学')
        expect(wrapper.text()).toContain('无基期')
        expect(wrapper.text()).toContain('预测方法')
        expect(wrapper.text()).toContain('MA3')
        expect(wrapper.text()).toContain('林一')
        expect(wrapper.text()).toContain('度中心度')
        expect(wrapper.text()).toContain('0.500')

        const pathButton = wrapper.findAll('button').find((button) => button.text().includes('查询路径'))
        await pathButton!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('当前范围内未找到合作路径（no_path）')
    })

    it('总览失败只降级该面板，其他面板保持可用并展示 traceId', async () => {
        respond(
            statsHandler({
                '/api/v1/stats/overview': () => ({
                    status: 500,
                    body: { code: 50001, message: 'overview failed', details: [], traceId: 'trace-500' },
                }),
            }),
        )
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812')

        expect(wrapper.text()).toContain('统计总览暂时不可用')
        expect(wrapper.text()).toContain('trace-500')
        expect(wrapper.text()).toContain('示例大学')
        expect(wrapper.text()).toContain('领域趋势')
    })

    it('空快照 not_generated 给出明确文案且不显示伪造零值', async () => {
        respond(
            statsHandler({
                '/api/v1/stats/overview': () => ({
                    status: 200,
                    body: envelope({ state: 'not_generated', snapshot: null }),
                }),
            }),
        )
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812')

        expect(wrapper.text()).toContain('统计快照尚未生成')
        expect(wrapper.text()).toContain('缺失结果不显示为 0')
        expect(wrapper.text()).not.toContain('项有效成果')
    })

    it('403 面板显示无权限状态', async () => {
        respond(
            statsHandler({
                '/api/v1/stats/overview': () => ({
                    status: 403,
                    body: { code: 40301, message: 'Forbidden', details: [], traceId: 'trace-403' },
                }),
            }),
        )
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812')

        expect(wrapper.text()).toContain('无权查看统计总览')
        expect(wrapper.text()).not.toContain('项有效成果')
    })

    it('机构排名翻页携带首响应快照标识，避免跨快照合并', async () => {
        const calls = respond(statsHandler())
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812')

        const nextButton = wrapper.get('button[aria-label="下一页"]')
        await nextButton.trigger('click')
        await settle(wrapper)

        const rankingCalls = calls.filter((call) => call.url.includes('/api/v1/stats/rankings'))
        expect(rankingCalls).toHaveLength(2)
        expect(rankingCalls[1].url).toContain('snapshotId=snap-1')
        expect(rankingCalls[1].url).toContain('page=2')
    })

    it('预测不可用状态有独立文案', async () => {
        respond(
            statsHandler({
                '/forecast': () => ({
                    status: 200,
                    body: envelope({
                        state: 'prediction_unavailable',
                        history: [{ period: '2025', value: 2 }],
                        forecast: [],
                        method: null,
                        mae: null,
                        baselineMae: null,
                    }),
                }),
            }),
        )
        const { wrapper } = await mountAt(StatsView, '/stats?field=0812')

        expect(wrapper.text()).toContain('预测未通过质量门槛')
        expect(wrapper.text()).not.toContain('预测方法')
    })
})

describe('页面 03 门户：成果、时间线与完善提示', () => {
    afterEach(() => resetForTest())

    it('成果列表与时间线分别调用契约接口，切换后显示时间线', async () => {
        const calls = respond(scholarHandler())
        const { wrapper } = await mountAt(ScholarView, '/scholars/S1')

        expect(wrapper.text()).toContain('可解释学术网络分析')
        expect(calls.some((call) => call.url.includes('/api/v1/scholars/S1/outputs'))).toBe(true)
        expect(calls.some((call) => call.url.includes('/coauthors'))).toBe(true)

        const timelineButton = wrapper.findAll('button').find((button) => button.text() === '时间线')
        await timelineButton!.trigger('click')
        await settle(wrapper)

        expect(calls.some((call) => call.url.includes('/api/v1/scholars/S1/timeline'))).toBe(true)
        expect(wrapper.text()).toContain('可解释学术网络分析')
    })

    it('完善提示 403 只影响该区域，公开档案与计数仍可用', async () => {
        respond(
            scholarHandler({
                '/completeness': () => ({
                    status: 403,
                    body: { code: 40301, message: 'Forbidden', details: [], traceId: 'trace-comp-403' },
                }),
            }),
        )
        const { wrapper } = await mountAt(ScholarView, '/scholars/S1')

        const completenessButton = wrapper.findAll('button').find((button) => button.text().includes('查看资料完善提示'))
        await completenessButton!.trigger('click')
        await settle(wrapper)

        expect(wrapper.text()).toContain('无权查看该门户完善度')
        expect(wrapper.text()).toContain('成果计数')
        expect(wrapper.text()).toContain('可解释学术网络分析')
    })
})

describe('门户维护页：版本、幂等与状态处理', () => {
    afterEach(() => resetForTest())

    it('保存门户资料携带幂等键与当前版本，409 时提示冲突', async () => {
        const calls = respond(
            profileHandler({
                'PATCH::/api/v1/scholars/S1': () => ({
                    status: 409,
                    body: { code: 40901, message: 'version conflict', details: [], traceId: 'trace-409' },
                }),
            }),
        )
        const { wrapper } = await mountAt(ProfileManageView, '/profile/manage?scholarId=S1')

        const nameInput = wrapper.get('#profile-name')
        await nameInput.setValue('林二')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        const patchCall = calls.find((call) => call.method === 'PATCH')
        expect(patchCall).toBeTruthy()
        expect(patchCall!.headers['Idempotency-Key']).toBeTruthy()
        expect(patchCall!.body).toMatchObject({ version: 1, name: '林二' })
        expect(wrapper.text()).toContain('版本冲突或重复提交')
        expect(wrapper.text()).toContain('trace-409')
    })

    it('可见性提交固定 authorized_only 并带幂等键', async () => {
        const calls = respond(profileHandler())
        const { wrapper } = await mountAt(ProfileManageView, '/profile/manage?scholarId=S1')

        const visibilityTab = wrapper.findAll('button').find((button) => button.text() === '可见性')
        await visibilityTab!.trigger('click')
        await wrapper.get('#portal-visibility').setValue('restricted')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        const putCall = calls.find((call) => call.method === 'PUT')
        expect(putCall).toBeTruthy()
        expect(putCall!.headers['Idempotency-Key']).toBeTruthy()
        expect(putCall!.body).toMatchObject({
            version: 1,
            portalInformation: 'restricted',
            claimEvidence: 'authorized_only',
        })
        expect(wrapper.text()).toContain('可见性已更新为 restricted')
    })

    it('完善提示 403 显示无权限且页面可继续使用', async () => {
        respond(
            profileHandler({
                '/completeness': () => ({
                    status: 403,
                    body: { code: 40301, message: 'Forbidden', details: [], traceId: 'trace-comp-403' },
                }),
            }),
        )
        const { wrapper } = await mountAt(ProfileManageView, '/profile/manage?scholarId=S1')

        expect(wrapper.text()).toContain('无权查看该门户完善度')
        expect(wrapper.text()).toContain('门户信息')
        expect(wrapper.text()).toContain('可见性')
    })

    it('新增成果缺少来源时前端校验，不发起写请求', async () => {
        const calls = respond(profileHandler())
        const { wrapper } = await mountAt(ProfileManageView, '/profile/manage?scholarId=S1')

        const outputsTab = wrapper.findAll('button').find((button) => button.text() === '关联成果')
        await outputsTab!.trigger('click')
        await wrapper.get('#create-title').setValue('新成果')
        await wrapper.get('#create-date').setValue('2025')
        await wrapper.get('.manage-form').trigger('submit')
        await settle(wrapper)

        expect(wrapper.text()).toContain('至少填写 1 条来源 URL')
        expect(calls.some((call) => call.method === 'POST')).toBe(false)
    })
})

describe('类型化客户端：统计参数与写操作幂等头', () => {
    afterEach(() => resetForTest())

    it('统计查询按契约传递 field/yearFrom/yearTo/institutionId', async () => {
        const calls = respond(() => ({ status: 200, body: envelope(overviewReady) }))
        await api.getStatsOverview({ field: '0812', yearFrom: 2025, yearTo: 2026, institutionId: 'I1' })

        expect(calls[0].url).toContain('/api/v1/stats/overview')
        expect(calls[0].url).toContain('field=0812')
        expect(calls[0].url).toContain('yearFrom=2025')
        expect(calls[0].url).toContain('yearTo=2026')
        expect(calls[0].url).toContain('institutionId=I1')
    })

    it('写操作携带 Idempotency-Key，合作者读取响应头快照', async () => {
        const calls = respond((url) => {
            if (url.includes('/coauthors')) {
                return {
                    status: 200,
                    body: envelope([{ id: 'S2', name: '周以宁', institutionNames: [], claimState: 'unclaimed' }]),
                    headers: { 'X-Snapshot-Id': 'snap-co-9', 'X-Page': '2', 'X-Page-Size': '5', 'X-Total-Count': '7' },
                }
            }
            return { status: 200, body: envelope({ id: 'S1', version: 2 }) }
        })
        await api.updateScholarPortal('S1', { version: 1, name: '林一' }, 'idem-fixed')
        expect(calls[0].method).toBe('PATCH')
        expect(calls[0].headers['Idempotency-Key']).toBe('idem-fixed')

        const coauthors = await api.listScholarCoauthors('S1', { page: 2, size: 5 })
        expect(coauthors.snapshotId).toBe('snap-co-9')
        expect(coauthors.page).toBe(2)
        expect(coauthors.size).toBe(5)
        expect(coauthors.total).toBe(7)
    })
})
