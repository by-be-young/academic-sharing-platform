import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'
import { configureForTest, resetForTest } from '@/api/client'
import StatsView from '@/views/StatsView.vue'
import ScholarTimeline from '@/components/ScholarTimeline.vue'

afterEach(resetForTest)

function respond(handler: (url: URL) => unknown) {
    const requests: URL[] = []
    configureForTest({ base: '', fetch: async input => {
        const url = new URL(String(input), 'https://gateway.invalid')
        requests.push(url)
        const data = handler(url)
        const status = typeof data === 'number' ? data : 200
        return new Response(JSON.stringify(status === 200 ? { code: 0, data, message: 'ok', traceId: 'ok' }
            : { code: status * 100 + 1, message: '服务不可用', details: [], traceId: 'error' }), { status })
    } })
    return requests
}

async function routerAt(path: string) {
    const router = createRouter({ history: createMemoryHistory(), routes: [
        { path: '/stats', component: StatsView },
        { path: '/archive/outputs/:id', name: 'output-detail', component: { template: '<div />' } },
    ] })
    await router.push(path)
    return router
}

function snapshot(result: unknown, extra = {}) {
    return { state: 'ready', snapshot: { meta: { snapshotId: 'fixed', isMock: true,
        metricVersion: 'v1', dataAsOf: '2026-12-18T00:00:00Z' }, dataStatus: 'available', result, ...extra } }
}
const network = snapshot({ calculationNodeCount: 2, nodes: [
    { id: '1', name: '甲', degreeCentrality: 1 }, { id: '2', name: '乙', degreeCentrality: 1 },
], edges: [{ source: '1', target: '2', sharedOutputCount: 2 }] })

describe('页面 06 统计分析', () => {
    it('展示各板块，翻页、路径、中心度和预测锁定快照', async () => {
        const requests = respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'overview': return snapshot({ effectiveOutputs: 32, scholars: 2, institutions: 1,
                    outputsByType: { paper: 32, project: 0, patent: 0, award: 0 }, unknownYearOutputs: 0, unknownInstitutionOutputs: 0 })
                case 'rankings': return snapshot([{ rank: 1, institutionId: 'i', name: '示例大学', outputCount: 32,
                    claimedOutputCount: 1 }], { total: 21, page: Number(url.searchParams.get('page')), size: 20 })
                case 'trends': return snapshot([{ year: 2025, outputCount: 32, yearOnYear: 0.25, comparisonStatus: 'comparable' }])
                case 'centrality': return { state: 'ready', snapshotId: 'fixed', degreeCentrality: 1 }
                case 'path': return { state: 'ready', snapshotId: 'fixed', scholarIds: ['1', '2'] }
                case 'forecast': return { state: 'ready', history: [{ period: '2025', value: 32 }],
                    forecast: [{ period: '2026', value: 40 }], method: 'moving_average_3', mae: 1, baselineMae: 2, snapshotId: 'fixed' }
                default: return network
            }
        })
        const router = await routerAt('/stats?field=AI&scholar=1')
        const wrapper = mount(StatsView, { global: { plugins: [router] } })
        expect(wrapper.text()).toContain('正在读取')
        await flushPromises()
        expect(wrapper.text()).toContain('示例大学')
        expect(wrapper.text()).toContain('25.0%')
        expect(wrapper.text()).toContain('预测值')
        for (const label of ['历史截至 2025', '预测起于 2026', '口径 v1', '预测快照 fixed', '2026 · 40']) {
            expect(wrapper.text()).toContain(label)
        }
        expect(wrapper.findAll('svg line')).toHaveLength(1)
        await wrapper.get('[name="target"]').setValue('2')
        await wrapper.findAll('form')[1].trigger('submit')
        await wrapper.findAll('button').find(button => button.text().includes('下一页'))!.trigger('click')
        await flushPromises()
        expect(wrapper.text()).toContain('1 → 2')
        expect(requests.filter(url => url.searchParams.get('snapshotId') === 'fixed')).toHaveLength(4)
        expect(requests.some(url => url.searchParams.get('page') === '2')).toBe(true)
    })

    it('区分空快照、403、服务失败、无路径和预测不可用', async () => {
        respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'overview': return { state: 'not_generated', snapshot: null }
                case 'rankings': return 403
                case 'trends': return 503
                case 'centrality': return { state: 'ready', degreeCentrality: 0, snapshotId: 'fixed' }
                case 'path': return { state: 'no_path', scholarIds: [], snapshotId: 'fixed' }
                case 'forecast': return { state: 'insufficient_data', history: [], forecast: [], snapshotId: 'fixed' }
                default: return network
            }
        })
        const router = await routerAt('/stats?field=AI&scholar=1')
        const wrapper = mount(StatsView, { global: { plugins: [router] } })
        await flushPromises()
        await wrapper.get('[name="target"]').setValue('9')
        await wrapper.findAll('form')[1].trigger('submit')
        await flushPromises()
        for (const text of ['空快照', '403', '服务不可用', '预测不可用', '无路径']) expect(wrapper.text()).toContain(text)
    })
})

describe('页面 03 成果时间线', () => {
    it('四类均有结果，切换芯片后不串入前一类，也不补造月日', async () => {
        const samples = [
            ['paper', '论文', 'year', '2024'],
            ['patent', '专利', 'month', '2024-05'],
            ['project', '项目', 'day', '2024-05-08'],
            ['award', '获奖', 'unknown', null],
        ] as const
        respond(url => {
            const type = url.searchParams.get('type')
            const items = samples.filter(row => !type || row[0] === type).map(([kind, title, precision, value]) =>
                ({ id: kind, type: kind, title: '示例' + title, relatedDate: { precision, value } }))
            return { items, total: items.length, page: 1, size: 20 }
        })
        const router = await routerAt('/stats')
        const wrapper = mount(ScholarTimeline, { props: { id: '1' }, global: { plugins: [router] } })
        await flushPromises()
        expect(wrapper.findAll('.arc-timeline-link')).toHaveLength(4)
        expect(wrapper.findAll('.arc-timeline-filter .chip-main').map(chip => chip.text())).toEqual(['全部', '论文', '专利', '项目', '获奖'])
        for (const [kind, title, , value] of samples) {
            const chip = wrapper.findAll('.arc-timeline-filter .chip-main').find(button => button.text() === title)!
            await chip.trigger('click')
            await flushPromises()
            expect(wrapper.findAll('.arc-timeline-link')).toHaveLength(1)
            expect(wrapper.get('.arc-timeline-link').attributes('href')).toBe('/archive/outputs/' + kind)
            expect(wrapper.get('.arc-timeline-link .type-seal').attributes('title')).toBe(title)
            expect(wrapper.get('.arc-timeline-year').text()).toBe(value ? value.slice(0, 4) : '—')
            expect(wrapper.text()).toContain(value ?? '日期未知')
        }
    })

    it('按类型重新读取，保留日期精度，区分空态和权限', async () => {
        const requests = respond(url => {
            const type = url.searchParams.get('type')
            if (type === 'award') return 403
            if (type === 'patent') return { items: [], total: 0, page: 1, size: 20 }
            return { items: [{ id: 'a', type: 'paper', title: '示例论文', relatedDate: { precision: 'year', value: '2025' } },
                { id: 'b', type: 'project', title: '示例项目', relatedDate: { precision: 'unknown', value: null } }],
                total: 2, page: 1, size: 20 }
        })
        const router = await routerAt('/stats')
        const wrapper = mount(ScholarTimeline, { props: { id: '1' }, global: { plugins: [router] } })
        await flushPromises()
        expect(wrapper.get('.arc-timeline-year').text()).toBe('2025')
        expect(wrapper.get('.arc-timeline-row.is-unknown').text()).toContain('日期未知')
        expect(wrapper.find('.arc-timeline-divider').exists()).toBe(true)
        expect(wrapper.get('.arc-timeline-link').attributes('href')).toBe('/archive/outputs/a')
        const chip = (label: string) => wrapper.findAll('.arc-timeline-filter .chip-main').find(button => button.text() === label)!
        await chip('专利').trigger('click')
        await flushPromises()
        expect(wrapper.text()).toContain('暂无符合条件的成果')
        await chip('获奖').trigger('click')
        await flushPromises()
        expect(wrapper.text()).toContain('403')
        expect(requests[2].pathname).toBe('/api/v1/scholars/1/timeline')
    })
})
