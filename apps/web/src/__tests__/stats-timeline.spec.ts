import { flushPromises, mount } from '@vue/test-utils'
import { computed, defineComponent, h, nextTick, provide, type Component } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'
import { configureForTest, resetForTest } from '@/api/client'
import StatsLayout from '@/layouts/StatsLayout.vue'
import StatsInstitutionsView from '@/views/StatsInstitutionsView.vue'
import StatsNetworkView from '@/views/StatsNetworkView.vue'
import StatsOverviewView from '@/views/StatsOverviewView.vue'
import StatsTrendsView from '@/views/StatsTrendsView.vue'
import ScholarTimeline from '@/components/ScholarTimeline.vue'
import ScholarNetwork from '@/components/ScholarNetwork.vue'
import { parseStatsQuery, STATS_ADVANCED_KEY, STATS_SCOPE_KEY, type StatsState } from '@/composables/useStatsScope'
import { router as appRouter } from '@/router'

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

const stub = { template: '<div />' }

function statsRoutes() {
    return [
        { path: '/stats', redirect: '/stats/overview' },
        { path: '/stats/overview', name: 'stats-overview', component: stub },
        { path: '/stats/institutions', name: 'stats-institutions', component: stub },
        { path: '/stats/trends', name: 'stats-trends', component: stub },
        { path: '/stats/network', name: 'stats-network', component: stub },
        { path: '/archive/scholars/:id', name: 'scholar-detail', component: stub },
        { path: '/archive/outputs/:id', name: 'output-detail', component: stub },
    ]
}

/** 以统计外壳注入的范围挂载单个子页；范围随路由查询变化，模拟地址栏驱动。 */
async function mountView(component: Component, path: string) {
    const router = createRouter({ history: createMemoryHistory(), routes: statsRoutes() })
    await router.push(path)
    const state = computed<StatsState>(() => ({
        ...parseStatsQuery(router.currentRoute.value.query),
        tick: 0,
    }))
    const Harness = defineComponent({
        setup() {
            provide(STATS_SCOPE_KEY, state)
            provide(STATS_ADVANCED_KEY, () => undefined)
            return () => h(component)
        },
    })
    const wrapper = mount(Harness, { global: { plugins: [router] } })
    return { router, wrapper }
}

async function settle() {
    await flushPromises()
    await flushPromises()
}

function snapshot(result: unknown, extra = {}) {
    return { state: 'ready', snapshot: { meta: { snapshotId: 'fixed', isMock: true,
        metricVersion: 'v1', dataAsOf: '2026-12-18T00:00:00Z' }, dataStatus: 'available', result, ...extra } }
}
const network = snapshot({ calculationNodeCount: 2, nodes: [
    { id: '1', name: '甲', degreeCentrality: 1 }, { id: '2', name: '乙', degreeCentrality: 1 },
], edges: [{ source: '1', target: '2', sharedOutputCount: 2 }] })

describe('页面 06 统计分析（P3 四个子页）', () => {
    it('总览用指标块、占比环与类型行表达构成，重新查询时保留旧快照', async () => {
        const gate: { release?: () => void } = {}
        const requests: URL[] = []
        configureForTest({ base: '', fetch: async input => {
            const url = new URL(String(input), 'https://gateway.invalid')
            requests.push(url)
            if (url.searchParams.get('field') === 'ML') {
                await new Promise<void>(resolve => { gate.release = resolve })
            }
            const data = url.searchParams.get('field') === 'ML'
                ? snapshot({ effectiveOutputs: 7, scholars: 1, institutions: 1,
                    outputsByType: { paper: 7, patent: 0, project: 0, award: 0 }, unknownYearOutputs: 1, unknownInstitutionOutputs: 0 })
                : snapshot({ effectiveOutputs: 32, scholars: 2, institutions: 1,
                    outputsByType: { paper: 20, patent: 5, project: 4, award: 3 }, unknownYearOutputs: 2, unknownInstitutionOutputs: 1 })
            return new Response(JSON.stringify({ code: 0, data, message: 'ok', traceId: 'ok' }), { status: 200 })
        } })

        const { router, wrapper } = await mountView(StatsOverviewView, '/stats/overview?field=AI')
        expect(wrapper.text()).toContain('正在读取统计总览')
        await settle()
        expect(wrapper.findAll('.st-kpi')).toHaveLength(3)
        expect(wrapper.text()).toContain('有效成果')
        expect(wrapper.get('.st-kpi.is-primary').text()).toContain('32')
        expect(wrapper.findAll('.st-type-row')).toHaveLength(4)
        expect(wrapper.find('.ring-gauge svg').exists()).toBe(true)
        for (const text of ['论文', '专利', '项目', '获奖', '年份未知', '机构未知', '模拟样本', '口径 v1', '快照 fixed']) {
            expect(wrapper.text()).toContain(text)
        }

        await router.replace({ query: { field: 'ML' } })
        await nextTick()
        await nextTick()
        // 重新查询期间保留旧数据并标记更新中，不清空面板
        expect(wrapper.text()).toContain('32')
        expect(wrapper.text()).toContain('更新中')
        expect(wrapper.find('.st-panel-body.is-refreshing').exists()).toBe(true)
        gate.release?.()
        await settle()
        expect(wrapper.get('.st-kpi.is-primary').text()).toContain('7')
        expect(wrapper.text()).not.toContain('更新中')
        expect(requests).toHaveLength(2)
        expect(requests[1].searchParams.get('field')).toBe('ML')
    })

    it('机构排名以条形榜为主视图，保留表格、类型筛选与固定快照翻页', async () => {
        const requests = respond(url => {
            const page = Number(url.searchParams.get('page'))
            const type = url.searchParams.get('type')
            const snapshotId = type ? 'typed' : 'fixed'
            return snapshot(page === 2
                ? [{ rank: 3, institutionId: 'c', name: '第三大学', outputCount: 5, claimedOutputCount: 1 }]
                : [
                    { rank: 1, institutionId: 'a', name: '示例大学', outputCount: 1200, claimedOutputCount: 860 },
                    { rank: 2, institutionId: 'b', name: '第二大学', outputCount: 16, claimedOutputCount: 2 },
                ], {
                meta: { snapshotId, isMock: true, metricVersion: 'v1', dataAsOf: '2026-12-18T00:00:00Z' },
                total: 3, page, size: 2,
            })
        })

        const { router, wrapper } = await mountView(StatsInstitutionsView, '/stats/institutions?field=AI')
        await settle()
        expect(wrapper.findAll('.st-bar-row')).toHaveLength(2)
        expect(wrapper.text()).toContain('示例大学')
        expect(wrapper.text()).toContain('快照 fixed')
        expect(wrapper.get('.st-bar-row .st-bar-track').attributes('aria-label')).toContain('示例大学：1,200 项成果')
        expect(wrapper.get('.st-bar-row').text()).toContain('1,200')
        expect(wrapper.get('.st-bar-row').text()).toContain('860')
        expect(wrapper.findAll('.st-bar-fill')[0].attributes('style')).toContain('width: 100%')

        const segmentedButton = (label: string) =>
            wrapper.findAll('.segmented-item').find(button => button.text().includes(label))!
        await segmentedButton('表格').trigger('click')
        expect(wrapper.findAll('.st-bar-row')).toHaveLength(0)
        expect(wrapper.findAll('.st-table tbody tr')).toHaveLength(2)
        expect(wrapper.get('.st-table thead').text()).toContain('已认领')
        expect(wrapper.get('.st-table tbody tr').text().replace(/\s+/g, ' ')).toContain('成果 1,200')
        expect(wrapper.get('.st-table tbody tr').text().replace(/\s+/g, ' ')).toContain('已认领 860')
        expect(wrapper.findAll('.st-table .st-cell-label')).toHaveLength(4)
        await segmentedButton('条形').trigger('click')
        expect(wrapper.findAll('.st-bar-row')).toHaveLength(2)

        const next = () => wrapper.findAll('button').find(button => button.text().includes('下一页'))!
        await next().trigger('click')
        await settle()
        expect(wrapper.text()).toContain('第三大学')
        const paged = requests.at(-1)!
        expect(paged.searchParams.get('page')).toBe('2')
        expect(paged.searchParams.get('snapshotId')).toBe('fixed')
        expect(wrapper.text()).toContain('2 / 2')

        const paperChip = wrapper.findAll('.st-rank-types .chip-main').find(button => button.text() === '论文')!
        await paperChip.trigger('click')
        await settle()
        expect(router.currentRoute.value.path).toBe('/stats/institutions')
        expect(router.currentRoute.value.query.type).toBe('paper')
        const typed = requests.at(-1)!
        expect(typed.searchParams.get('page')).toBe('1')
        expect(typed.searchParams.get('type')).toBe('paper')
        expect(typed.searchParams.get('snapshotId')).toBeNull()
        expect(wrapper.text()).toContain('快照 typed')
        expect(wrapper.text()).toContain('示例大学')

        await next().trigger('click')
        await settle()
        for (const url of requests) expect(url.searchParams.get('size')).toBe('20')
        expect(requests.filter(url => url.searchParams.get('snapshotId') === 'fixed')).toHaveLength(1)
        expect(requests.filter(url => url.searchParams.get('snapshotId') === 'typed')).toHaveLength(1)
    })

    it('换领域后趋势超时、预测失败均不展示上一次的图表', async () => {
        respond(url => {
            if (url.pathname.endsWith('/trends')) return url.searchParams.get('field') === 'AI'
                ? snapshot([{ year: 2025, outputCount: 12, yearOnYear: null, comparisonStatus: 'no_base_period' }])
                : 504
            return url.pathname.includes('/AI/') ? {
                state: 'ready', history: [{ period: '2025', value: 12 }], snapshotId: 'old',
                forecast: [{ period: '2026', value: 10 }, { period: '2027', value: 11 }],
                method: 'moving_average_3', mae: 1, baselineMae: 2,
            } : 500
        })
        const { wrapper, router } = await mountView(StatsTrendsView, '/stats/trends?field=AI')
        await settle()
        expect(wrapper.find('.st-forecast').exists()).toBe(true)
        expect(wrapper.find('.st-trend-row').exists()).toBe(true)
        await router.push('/stats/trends?field=OA-SOC')
        await settle()
        expect(wrapper.findAll('[role="alert"]')).toHaveLength(2)
        expect(wrapper.find('.st-forecast').exists()).toBe(false)
        expect(wrapper.find('.st-trend-row').exists()).toBe(false)
    })

    it('趋势给出同比箭头与无基期说明，预测用斜纹柱并锁定网络快照', async () => {
        const requests = respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'trends': return snapshot([
                    { year: 2024, outputCount: 20, yearOnYear: null, comparisonStatus: 'no_base_period' },
                    { year: 2025, outputCount: 25, yearOnYear: 0.25, comparisonStatus: 'comparable' },
                ])
                case 'forecast': return { state: 'ready', history: [{ period: '2025', value: 32 }],
                    forecast: [{ period: '2026', value: 40 }, { period: '2027', value: 44 }], method: 'moving_average_3', mae: 1, baselineMae: 2, snapshotId: 'fixed' }
                default: return network
            }
        })

        const { wrapper } = await mountView(StatsTrendsView, '/stats/trends?field=AI&scholar=1&institutionId=inst-1')
        await settle()
        await settle()
        expect(wrapper.text()).toContain('无同比基期')
        expect(wrapper.text()).toContain('+25.0%')
        expect(wrapper.findAll('.st-trend-row')).toHaveLength(2)
        for (const text of ['历史截至 2025', '预测起于 2026', '口径 v1', '预测快照 fixed',
            '预测值 · moving_average_3', '平均绝对误差 1 · 基线 2']) {
            expect(wrapper.text()).toContain(text)
        }
        expect(wrapper.get('.st-legend').text()).toContain('历史观测')
        expect(wrapper.get('.st-legend').text()).toContain('预测值')
        expect(wrapper.findAll('.st-forecast .st-bar-rect.is-history')).toHaveLength(1)
        expect(wrapper.findAll('rect[fill="url(#st-forecast-hatch)"]')).toHaveLength(2)
        expect(wrapper.findAll('.st-forecast-target')[1].text()).toContain('+10.0%')
        const rows = wrapper.findAll('.st-mini-table tbody tr')
        expect(rows).toHaveLength(3)
        expect(rows[2].text()).toContain('2027')
        expect(rows[1].text()).toContain('2026')
        expect(rows[1].text()).toContain('40')
        expect(rows[1].text()).toContain('预测')
        // 数据表默认折叠，趋势摘要先给出四项概览
        expect(wrapper.get('.st-data-details').attributes('open')).toBeUndefined()
        expect(wrapper.findAll('.st-summary-tile')).toHaveLength(4)
        expect(wrapper.get('.st-summary-strip').text()).toContain('2024–2025')
        expect(wrapper.get('.st-summary-strip').text()).toContain('45')
        expect(wrapper.get('.st-summary-strip').text()).toContain('+25.0%')

        const forecastUrl = requests.find(url => url.pathname.endsWith('/forecast'))!
        const networkUrl = requests.find(url => url.pathname.includes('/network/'))!
        expect(requests.indexOf(networkUrl)).toBeLessThan(requests.indexOf(forecastUrl))
        expect(forecastUrl.searchParams.get('snapshotId')).toBe('fixed')
        expect(networkUrl.searchParams.get('institutionId')).toBe('inst-1')
    })

    it('四位数千分位刻度在趋势与预测图中完整留出左侧空间', async () => {
        respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'trends': return snapshot([
                    { year: 2027, outputCount: 1507, yearOnYear: null, comparisonStatus: 'no_base_period' },
                ])
                case 'forecast': return { state: 'insufficient_data', snapshotId: 'fixed',
                    history: [{ period: '2027', value: 1507 }], forecast: [], method: null, mae: null, baselineMae: null }
                default: return network
            }
        })
        const { wrapper } = await mountView(StatsTrendsView, '/stats/trends?field=OA-HEALTH')
        await settle()
        await settle()
        for (const selector of ['.st-trend', '.st-forecast']) {
            const ticks = wrapper.get(selector).findAll('.st-axis-tick')
            expect(ticks.map(tick => tick.text())).toContain('1,507')
            expect(Number(ticks[ticks.length - 1].attributes('x'))).toBeGreaterThanOrEqual(40)
        }
    })

    it('趋势与预测分别降级：趋势失败与历史不足仍可读历史数值，机构范围缺学者时不发预测请求', async () => {
        const requests = respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'trends': return 503
                case 'forecast': return { state: 'insufficient_data', snapshotId: 'fixed',
                    history: [{ period: '2025', value: 12 }], forecast: [], method: null, mae: null, baselineMae: null }
                default: return network
            }
        })
        const first = await mountView(StatsTrendsView, '/stats/trends?field=AI')
        await settle()
        await settle()
        expect(first.wrapper.text()).toContain('服务不可用')
        expect(first.wrapper.text()).toContain('预测不可用 · 历史数据不足')
        expect(first.wrapper.findAll('.st-forecast .st-bar-rect.is-forecast')).toHaveLength(0)
        expect(first.wrapper.findAll('.st-forecast .st-bar-rect.is-history')).toHaveLength(1)
        expect(first.wrapper.text()).toContain('预测快照 fixed')
        expect(first.wrapper.text()).not.toContain('预测起于')
        expect(first.wrapper.get('.st-mini-table tbody').text()).toContain('12')
        first.wrapper.unmount()

        const before = requests.length
        const second = await mountView(StatsTrendsView, '/stats/trends?field=AI&institutionId=inst-1')
        await settle()
        await settle()
        expect(second.wrapper.text()).toContain('预测不可用 · 机构范围需选择学者并取得网络快照。')
        const extra = requests.slice(before).map(url => url.pathname)
        expect(extra.some(path => path.includes('/network/'))).toBe(false)
        expect(extra.some(path => path.endsWith('/forecast'))).toBe(false)
    })

    it('逐年区分模型预测与基线参考并展示回测依据', async () => {
        respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'trends': return snapshot([])
                case 'forecast': return {
                    state: 'ready', snapshotId: 'fixed', methodVersion: 'rolling_annual_models-v2',
                    history: [{ period: '2025', value: 100 }], forecast: [{ period: '2026', value: 110 }],
                    method: 'linear_trend', mae: 1, baselineMae: 2,
                    horizons: [
                        { period: '2026', steps: 1, kind: 'model', method: 'linear_trend',
                            bestModel: 'linear_trend', value: 110, mae: 1, baselineMae: 2,
                            validationYears: [2022, 2023, 2024, 2025], reason: 'lowest_mae_within_baseline' },
                        { period: '2027', steps: 2, kind: 'baseline', method: 'last_observation',
                            bestModel: 'median_increment', value: 100, mae: 5, baselineMae: 4,
                            validationYears: [2023, 2024, 2025], reason: 'all_models_worse_than_baseline' },
                    ],
                }
                default: return network
            }
        })
        const { wrapper } = await mountView(StatsTrendsView, '/stats/trends?field=AI')
        await settle()
        const cards = wrapper.findAll('[aria-label="分年度预测评估"] section')
        expect(cards).toHaveLength(2)
        for (const text of ['2026 年 · 1 步', '预测值 · 线性趋势', '回测 4 期', '模型 MAE 1 · 基线 MAE 2']) {
            expect(cards[0].text()).toContain(text)
        }
        for (const text of ['2027 年 · 2 步', '基线参考值 · 沿用末年实绩', '中位数增量', '模型 MAE 5 · 基线 MAE 4']) {
            expect(cards[1].text()).toContain(text)
        }
        expect(wrapper.get('.st-bar-rect.is-baseline').attributes('stroke-dasharray')).toBe('3 2')
        expect(wrapper.get('.st-mini-table tr.is-baseline').text()).toContain('基线参考值')
    })

    it('合作网络以同一快照计算中心度与路径，路径节点可回到学者门户', async () => {
        const requests = respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'centrality': return { state: 'ready', snapshotId: 'fixed', degreeCentrality: 1 }
                case 'path': return { state: 'ready', snapshotId: 'fixed', scholarIds: ['1', '2'] }
                default: return network
            }
        })

        const { wrapper } = await mountView(StatsNetworkView, '/stats/network?field=AI&scholar=1')
        await settle()
        await settle()
        expect(wrapper.text()).toContain('合作网络 · 1')
        expect(wrapper.get('.st-net-degree').text()).toBe('1')
        expect(wrapper.findAll('.st-network-svg line')).toHaveLength(1)
        expect(wrapper.find('.st-node.is-focus').exists()).toBe(true)
        expect(wrapper.get('.st-node-list summary').text()).toContain('节点与度中心度')

        await wrapper.get('[name="target"]').setValue('2')
        await wrapper.get('.st-net-path').trigger('submit')
        await settle()
        expect(wrapper.text()).toContain('1 → 2')
        const nodes = wrapper.findAll('.st-path-node')
        expect(nodes).toHaveLength(2)
        expect(nodes[0].attributes('href')).toBe('/archive/scholars/1')
        expect(nodes[1].attributes('href')).toBe('/archive/scholars/2')
        const pathUrl = requests.find(url => url.pathname.endsWith('/path'))!
        expect(pathUrl.searchParams.get('targetScholarId')).toBe('2')
        expect(pathUrl.searchParams.get('snapshotId')).toBe('fixed')
        const centralityUrl = requests.find(url => url.pathname.endsWith('/centrality'))!
        expect(centralityUrl.searchParams.get('snapshotId')).toBe('fixed')
        expect(requests.filter(url => url.searchParams.get('snapshotId') === 'fixed')).toHaveLength(2)
    })

    it('合作网络默认只显示焦点邻域，切到完整网络后恢复全部节点与关系', async () => {
        const graph = {
            calculationNodeCount: 5,
            nodes: [
                { id: '1', name: '甲', degreeCentrality: 0.07112970711297072 },
                { id: '2', name: '乙', degreeCentrality: 0.4 },
                { id: '3', name: '丙', degreeCentrality: 0.2 },
                { id: '4', name: '丁', degreeCentrality: 0.2 },
                { id: '5', name: '戊', degreeCentrality: 0.1 },
            ],
            edges: [
                { source: '1', target: '2', sharedOutputCount: 3 },
                { source: '1', target: '3', sharedOutputCount: 2 },
                { source: '2', target: '3', sharedOutputCount: 1 },
                { source: '4', target: '5', sharedOutputCount: 1 },
            ],
        }
        const wrapper = mount(ScholarNetwork, { props: { graph, focus: '1', path: [] } })
        expect(wrapper.findAll('.st-network-svg line')).toHaveLength(2)
        expect(wrapper.findAll('.st-node')).toHaveLength(3)
        expect(wrapper.get('.st-node.is-focus .st-node-dot').attributes('cx')).toBe('320')
        expect(wrapper.get('.plot figcaption').text()).toContain('度中心度 0.0711')
        expect(wrapper.get('.plot figcaption').text()).not.toContain('0.0711297')
        expect(wrapper.get('.st-net-scope-btn.is-active').text()).toContain('焦点邻域')
        expect(wrapper.text()).toContain('完整网络共 5 个节点、4 条关系')

        const full = wrapper.findAll('.st-net-scope-btn').find(button => button.text().includes('完整网络'))!
        await full.trigger('click')
        await nextTick()
        expect(wrapper.findAll('.st-network-svg line')).toHaveLength(4)
        expect(wrapper.findAll('.st-node')).toHaveLength(5)
        expect(wrapper.get('.st-net-scope-btn.is-active').text()).toContain('完整网络')
        expect(wrapper.get('.st-node-list summary').text()).toContain('5')
    })

    it('合作网络区分未指定学者、403 与路径快照不可用', async () => {
        const requests = respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'centrality': return 403
                case 'path': return { state: 'not_generated', snapshotId: null, scholarIds: [] }
                default: return network
            }
        })
        const empty = await mountView(StatsNetworkView, '/stats/network?field=AI')
        await settle()
        expect(empty.wrapper.text()).toContain('尚未指定学者')
        expect(empty.wrapper.findAll('button').some(button => button.text().includes('选择学者'))).toBe(true)
        expect(requests).toHaveLength(0)

        const { wrapper } = await mountView(StatsNetworkView, '/stats/network?field=AI&scholar=1')
        await settle()
        await settle()
        expect(wrapper.text()).toContain('403')
        await wrapper.get('[name="target"]').setValue('9')
        await wrapper.get('.st-net-path').trigger('submit')
        await settle()
        expect(wrapper.text()).toContain('路径快照不可用')
    })

    it('范围条写入地址栏并跨子页携带，年份非法时不提交', async () => {
        const memory = createRouter({ history: createMemoryHistory(), routes: appRouter.options.routes })
        await memory.push('/stats/overview?field=AI&scholar=1')
        const wrapper = mount(StatsLayout, { global: { plugins: [memory], stubs: { RouterView: true } } })
        const links = wrapper.findAll('.subnav a')
        expect(links.map(link => link.attributes('href'))).toEqual([
            '/stats/overview?field=AI&scholar=1',
            '/stats/institutions?field=AI&scholar=1',
            '/stats/trends?field=AI&scholar=1',
            '/stats/network?field=AI&scholar=1',
        ])
        expect(links[0].attributes('aria-current')).toBe('page')
        // 默认范围由输入框表达，不再渲染重复的“学科方向 + 不限–不限”已应用芯片
        expect(wrapper.text()).not.toContain('不限–不限')
        expect(wrapper.find('.st-head').exists()).toBe(true)
        expect(wrapper.find('.st-subnav').exists()).toBe(true)
        expect(wrapper.text()).toContain('学者 1')
        const crumbs = wrapper.findAll('.breadcrumb-item')
        expect(crumbs).toHaveLength(2)
        expect(crumbs[0].text()).toContain('统计')
        expect(crumbs[1].text()).toBe('总览')

        const filterButton = wrapper.get('.st-advanced')
        expect(filterButton.text()).toContain('筛选')
        expect(filterButton.attributes('aria-expanded')).toBe('false')
        await filterButton.trigger('click')
        await nextTick()
        expect(filterButton.attributes('aria-expanded')).toBe('true')
        expect(wrapper.get('.drawer-title').text()).toBe('筛选条件')

        await wrapper.get('select[name="field"]').setValue('OA-SOC')
        await wrapper.get('[name="yearFrom"]').setValue('2026')
        await wrapper.get('[name="yearTo"]').setValue('2020')
        await wrapper.get('form.st-scope').trigger('submit')
        await nextTick()
        expect(wrapper.text()).toContain('起始年应早于或等于结束年。')
        expect(memory.currentRoute.value.path).toBe('/stats/overview')
        expect(memory.currentRoute.value.query.field).toBe('AI')

        await wrapper.get('[name="yearFrom"]').setValue('2020')
        await wrapper.get('[name="yearTo"]').setValue('2024')
        await wrapper.get('form.st-scope').trigger('submit')
        await flushPromises()
        expect(memory.currentRoute.value.path).toBe('/stats/overview')
        expect(memory.currentRoute.value.query).toEqual({ field: 'OA-SOC', yearFrom: '2020', yearTo: '2024', scholar: '1' })
        expect(wrapper.text()).toContain('2020–2024')
        expect(wrapper.find('.st-applied').text()).not.toContain('社会学')
        wrapper.unmount()
    })

    it('空快照与 403 在各自子页独立呈现', async () => {
        respond(url => {
            if (url.pathname.endsWith('/overview')) return { state: 'not_generated', snapshot: null }
            if (url.pathname.endsWith('/rankings')) return 403
            return network
        })
        const overview = await mountView(StatsOverviewView, '/stats/overview?field=AI')
        await settle()
        expect(overview.wrapper.text()).toContain('空快照')
        expect(overview.wrapper.text()).toContain('尚未生成统计结果')

        const institutions = await mountView(StatsInstitutionsView, '/stats/institutions?field=AI')
        await settle()
        expect(institutions.wrapper.text()).toContain('403')
        expect(institutions.wrapper.text()).toContain('无权查看此项')
    })

    it('刷新失败但旧快照可用时只显示中性“沿用上次快照”，长快照编号缩写并保留完整 title', async () => {
        const longId = 'snapshot-0123456789abcdefghijklmnopqrstuvwxyz-ABCDE'
        respond(() => ({
            state: 'refresh_failed',
            snapshot: {
                meta: { snapshotId: longId, isMock: true, metricVersion: 'v1', dataAsOf: '2026-12-18T00:00:00Z' },
                dataStatus: 'available',
                result: { effectiveOutputs: 12, scholars: 2, institutions: 1,
                    outputsByType: { paper: 5, patent: 3, project: 2, award: 2 }, unknownYearOutputs: 0, unknownInstitutionOutputs: 0 },
            },
        }))
        const { wrapper } = await mountView(StatsOverviewView, '/stats/overview?field=AI')
        await settle()
        expect(wrapper.text()).toContain('沿用上次快照')
        expect(wrapper.text()).not.toContain('快照刷新失败')
        expect(wrapper.find('.st-alert').exists()).toBe(false)
        expect(wrapper.text()).not.toContain(longId)
        const idChip = wrapper.get('.st-meta .mono[title]')
        expect(idChip.attributes('title')).toBe(longId)
        expect(idChip.text()).toBe('snaps…ABCDE')
        expect(wrapper.text()).toContain('有效成果')
    })

    it('预测小数统一保留 1 位并支持折叠数据表，误差卡不再溢出', async () => {
        respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'trends': return snapshot([
                    { year: 2024, outputCount: 120, yearOnYear: null, comparisonStatus: 'no_base_period' },
                    { year: 2025, outputCount: 160, yearOnYear: 0.333333, comparisonStatus: 'comparable' },
                ])
                case 'forecast': return { state: 'ready', history: [{ period: '2024', value: 120 }, { period: '2025', value: 160 }],
                    forecast: [{ period: '2026', value: 170.33333333333334 }], method: 'moving_average_3',
                    mae: 13.333333333333334, baselineMae: 15.666666666666666, snapshotId: 'snapshot-0123456789abcdef' }
                default: return network
            }
        })
        const { wrapper } = await mountView(StatsTrendsView, '/stats/trends?field=AI')
        await settle()
        await settle()
        const text = wrapper.text()
        expect(text).toContain('170.3')
        expect(text).toContain('13.3')
        expect(text).toContain('15.7')
        expect(text).not.toContain('170.33333333333334')
        expect(text).not.toContain('13.333333333333334')
        expect(wrapper.findAll('.st-forecast .st-bar-val').map(node => node.text())).toContain('170.3')
        expect(wrapper.get('.st-forecast-target').text()).toContain('2026')
        expect(wrapper.get('.st-forecast-target').text()).toContain('+6.5%')
        expect(wrapper.findAll('.st-error-card')).toHaveLength(2)
        expect(wrapper.get('.st-mini-table').text()).toContain('170.3')
        expect(wrapper.text()).toContain('预测快照 snaps…bcdef')
        expect(wrapper.text()).not.toContain('snapshot-0123456789abcdef')
    })

    it('度中心度按 4 位精度展示并附 0–1 比例刻度条', async () => {
        respond(url => {
            switch (url.pathname.split('/').pop()) {
                case 'centrality': return { state: 'ready', snapshotId: 'fixed', degreeCentrality: 0.02510460251046025 }
                case 'path': return { state: 'ready', snapshotId: 'fixed', scholarIds: [] }
                default: return network
            }
        })
        const { wrapper } = await mountView(StatsNetworkView, '/stats/network?field=AI&scholar=1')
        await settle()
        await settle()
        expect(wrapper.get('.st-net-degree').text()).toBe('0.0251')
        expect(wrapper.text()).not.toContain('0.02510460251046025')
        expect(wrapper.find('.st-net-degree-meter').exists()).toBe(true)
        expect(wrapper.get('.st-net-card').text()).toContain('基于 2 人网络快照')
    })

    it('合作网络超出规模上限时在告警下给出缩小范围指引', async () => {
        configureForTest({ base: '', fetch: async () => new Response(JSON.stringify({
            code: 42201,
            message: '网络规模超过 500 节点或 5000 边，请缩小筛选范围',
            details: [],
            traceId: 'error',
        }), { status: 422 }) })
        const { wrapper } = await mountView(StatsNetworkView, '/stats/network?field=OA-HEALTH&scholar=1')
        await settle()
        expect(wrapper.find('.st-alert').text()).toContain('网络规模超过 500 节点或 5000 边')
        expect(wrapper.find('.st-error-help').exists()).toBe(true)
        expect(wrapper.get('.st-net-error-help').text()).toContain('缩小上方年份范围')
        expect(wrapper.find('.st-net-error-help .st-empty-link').exists()).toBe(true)
    })

    it('机构排名空态使用空柱阵图形与一句原因，不再堆叠长段解释', async () => {
        respond(() => snapshot([], { total: 0, page: 1, size: 20 }))
        const { wrapper } = await mountView(StatsInstitutionsView, '/stats/institutions?field=AI')
        await settle()
        expect(wrapper.find('.st-empty-art').exists()).toBe(true)
        expect(wrapper.findAll('.st-empty-bars i')).toHaveLength(4)
        expect(wrapper.text()).toContain('机构维度 · 暂无排行')
        expect(wrapper.text()).toContain('机构排名只统计已知机构')
        expect(wrapper.text()).not.toContain('这不是筛选出错')
        expect(wrapper.findAll('.st-empty-link')).toHaveLength(2)
    })

    it('未带学科进入统计页时读取分面并默认首个学科，网络子页同时补示例学者并写回地址栏', async () => {
        const requests = respond(url => {
            if (url.pathname === '/api/v1/search/outputs') {
                return {
                    items: [{
                        id: 'o1',
                        type: 'paper',
                        title: '样本成果',
                        authors: [{ id: 's1', name: '样本作者', institutionNames: [], claimState: 'unclaimed' }],
                        relatedDate: { value: null, precision: 'unknown' },
                        citationCount: null,
                    }],
                    total: 1, page: 1, size: 6,
                    facets: { field: [
                        { value: 'SYN-F02', count: 12 },
                        { value: 'SYN-F01', count: 30 },
                        { value: 'OA-HEALTH', count: 7 },
                    ] },
                }
            }
            return snapshot({})
        })
        const memory = createRouter({ history: createMemoryHistory(), routes: statsRoutes() })
        await memory.push('/stats/network')
        const wrapper = mount(StatsLayout, { global: { plugins: [memory], stubs: { RouterView: true } } })
        await settle()

        expect(memory.currentRoute.value.query).toMatchObject({ field: 'SYN-F02', scholar: 's1' })
        expect((wrapper.get('select[name="field"]').element as HTMLSelectElement).value).toBe('SYN-F02')
        const fieldOptions = wrapper.findAll('select[name="field"] option').map(option => option.text())
        expect(fieldOptions).toContain('学科方向 02 · SYN-F02（12）')
        expect(fieldOptions).toContain('健康科学（大类） · OA-HEALTH（7）')
        expect(fieldOptions.join('|')).not.toContain('OA-HEALTH · OA-HEALTH')
        expect(wrapper.text()).toContain('学者 样本作者')
        expect(wrapper.text()).not.toContain('等待领域条件')
        expect(requests.some(url => url.pathname === '/api/v1/search/outputs')).toBe(true)
        wrapper.unmount()
    })

    it('筛选抽屉用学科图标选项、年份柱、机构名称列表与学者姓名搜索替代记忆式 ID 输入', async () => {
        const requests = respond(url => {
            if (url.pathname === '/api/v1/search/outputs') {
                return {
                    items: [{
                        id: 'o1', type: 'paper', title: '样本成果',
                        authors: [{ id: 's1', name: '样本作者', institutionNames: ['示例大学'], claimState: 'unclaimed' }],
                        relatedDate: { value: null, precision: 'unknown' }, citationCount: null,
                    }],
                    total: 1, page: 1, size: 6,
                    facets: { field: [{ value: 'SYN-F01', count: 30 }, { value: 'OA-HEALTH', count: 7 }] },
                }
            }
            if (url.pathname === '/api/v1/stats/trends') {
                const field = url.searchParams.get('field')
                return snapshot(field === 'OA-HEALTH'
                    ? [{ year: 2025, outputCount: 40, yearOnYear: null, comparisonStatus: 'comparable' }]
                    : [
                        { year: 2024, outputCount: 120, yearOnYear: null, comparisonStatus: 'no_base_period' },
                        { year: 2025, outputCount: 180, yearOnYear: 0.5, comparisonStatus: 'comparable' },
                        { year: 2026, outputCount: 90, yearOnYear: -0.5, comparisonStatus: 'comparable' },
                    ])
            }
            if (url.pathname === '/api/v1/stats/rankings') {
                return snapshot([
                    { rank: 1, institutionId: 'inst-1', name: '首尔大学', outputCount: 46, claimedOutputCount: 12 },
                    { rank: 2, institutionId: 'inst-2', name: '延世大学', outputCount: 34, claimedOutputCount: 8 },
                ], { page: 1, size: 20, total: 2 })
            }
            if (url.pathname === '/api/v1/search/scholars') {
                return {
                    items: [{ id: 's2', name: 'Prieto, Sarah', institutionNames: ['Brown University'], claimState: 'claimed' }],
                    total: 1, page: 1, size: 6, nextCursor: null,
                }
            }
            return snapshot({})
        })
        const memory = createRouter({ history: createMemoryHistory(), routes: statsRoutes() })
        await memory.push('/stats/overview')
        const wrapper = mount(StatsLayout, { global: { plugins: [memory], stubs: { RouterView: true } } })
        await settle()
        expect(memory.currentRoute.value.query.field).toBe('SYN-F01')
        expect(wrapper.get('.st-year-trigger').text()).toContain('不限')

        await wrapper.get('.st-year-trigger').trigger('click')
        await settle()
        expect(wrapper.get('.drawer-title').text()).toBe('筛选条件')
        expect(wrapper.findAll('.st-field-option').map(item => item.text()).join('|')).toContain('学科方向 01')
        expect(wrapper.findAll('.st-field-option').map(item => item.text()).join('|')).toContain('30')
        expect(requests.some(url => url.pathname === '/api/v1/stats/trends' && url.searchParams.get('field') === 'SYN-F01')).toBe(true)
        expect(requests.some(url => url.pathname === '/api/v1/stats/rankings')).toBe(true)

        // 年份柱：三条真实趋势可点选单年，再点一次清除；预设恢复近三年范围
        const bars = wrapper.findAll('.st-year-col')
        expect(bars.map(bar => bar.text())).toEqual(['2024', '2025', '2026'])
        const bar2025 = bars.find(bar => bar.text() === '2025')!
        await bar2025.trigger('click')
        expect((wrapper.get('select[name="yearFrom"]').element as HTMLSelectElement).value).toBe('2025')
        expect((wrapper.get('select[name="yearTo"]').element as HTMLSelectElement).value).toBe('2025')
        expect(wrapper.text()).toContain('2025 年')
        await bar2025.trigger('click')
        expect((wrapper.get('select[name="yearFrom"]').element as HTMLSelectElement).value).toBe('')
        const preset = wrapper.findAll('.st-preset').find(button => button.text().includes('近 3 年'))!
        await preset.trigger('click')
        expect((wrapper.get('select[name="yearFrom"]').element as HTMLSelectElement).value).toBe('2024')
        expect((wrapper.get('select[name="yearTo"]').element as HTMLSelectElement).value).toBe('2026')
        expect(preset.classes()).toContain('is-active')

        // 机构名称列表：可搜索、点选后回填到折叠的手动 ID 输入
        expect(wrapper.text()).toContain('首尔大学')
        expect(wrapper.text()).toContain('46 项成果')
        const instSearch = wrapper.get('input[name="institutionQuery"]')
        await instSearch.setValue('延世')
        expect(wrapper.findAll('.st-picker-list .st-picker-row').some(row => row.text().includes('延世大学'))).toBe(true)
        expect(wrapper.findAll('.st-picker-list .st-picker-row').some(row => row.text().includes('首尔大学'))).toBe(false)
        await instSearch.setValue('不存在')
        expect(wrapper.text()).toContain('没有匹配的机构')
        await instSearch.setValue('')
        const seoul = wrapper.findAll('.st-picker-list .st-picker-row').find(row => row.text().includes('首尔大学'))!
        await seoul.trigger('click')
        expect((wrapper.get('input[name="institutionId"]').element as HTMLInputElement).value).toBe('inst-1')
        expect(wrapper.text()).toContain('已选：首尔大学')

        // 学者：最近成果作者快捷选择 + 按姓名搜索公开学者接口
        const recent = wrapper.findAll('.st-quick-scholar').find(button => button.text().includes('样本作者'))!
        await recent.trigger('click')
        expect(wrapper.get('.st-picked-card').text()).toContain('样本作者')
        expect((wrapper.get('input[name="scholar"]').element as HTMLInputElement).value).toBe('s1')
        await wrapper.get('input[name="scholarQuery"]').setValue('Prieto')
        await wrapper.get('input[name="scholarQuery"]').trigger('keydown.enter')
        await settle()
        expect(requests.some(url => url.pathname === '/api/v1/search/scholars' && url.searchParams.get('q') === 'Prieto')).toBe(true)
        const found = wrapper.findAll('.st-scholar-results .st-picker-row').find(row => row.text().includes('Prieto, Sarah'))!
        expect(found.text()).toContain('Brown University')
        await found.trigger('click')
        expect(wrapper.get('.st-picked-card').text()).toContain('Prieto, Sarah')
        expect((wrapper.get('input[name="scholar"]').element as HTMLInputElement).value).toBe('s2')

        // 手动 ID 兜底折叠在 details 中但输入仍可访问
        expect(wrapper.findAll('details.st-manual')).toHaveLength(2)
        expect(wrapper.findAll('details.st-manual summary').map(item => item.text()).join('|')).toContain('手动输入机构 ID')
        expect(wrapper.findAll('details.st-manual summary').map(item => item.text()).join('|')).toContain('手动输入学者 ID')

        // 确认应用：条件写入地址栏，顶部筛选计数为 3（年份/机构/学者）
        await wrapper.get('.drawer-foot .st-search').trigger('click')
        await settle()
        expect(memory.currentRoute.value.query).toMatchObject({
            field: 'SYN-F01', yearFrom: '2024', yearTo: '2026', institutionId: 'inst-1', scholar: 's2',
        })
        expect(wrapper.get('.st-year-trigger').text()).toContain('2024–2026')
        expect(wrapper.get('.st-advanced-count').text()).toBe('3')
        expect(wrapper.get('.st-applied').text()).toContain('机构 首尔大学')
        expect(wrapper.get('.st-applied').text()).toContain('学者 Prieto, Sarah')

        // 已应用芯片右侧移除后立即应用，不再展示旧年份
        const yearChip = wrapper.findAll('.st-applied-list .chip').find(chip => chip.text().includes('2024–2026'))!
        await yearChip.get('.chip-remove').trigger('click')
        await settle()
        expect(memory.currentRoute.value.query).not.toHaveProperty('yearFrom')
        expect(memory.currentRoute.value.query).not.toHaveProperty('yearTo')
        expect(memory.currentRoute.value.query.institutionId).toBe('inst-1')
        expect(wrapper.get('.st-advanced-count').text()).toBe('2')
        wrapper.unmount()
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
        const router = createRouter({ history: createMemoryHistory(), routes: statsRoutes() })
        await router.push('/stats/overview')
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
        const router = createRouter({ history: createMemoryHistory(), routes: statsRoutes() })
        await router.push('/stats/overview')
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