import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'

import { configureForTest, resetForTest, session } from '@/api/client'
import type { Envelope } from '@/api/contract'
import RingGauge from '@/components/RingGauge.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import StepRail from '@/components/StepRail.vue'
import TypeSeal from '@/components/TypeSeal.vue'
import YearHistogram from '@/components/YearHistogram.vue'
import ClaimView from '@/views/ClaimView.vue'

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-widget' }
}

async function pause(ms = 40): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, ms))
    await flushPromises()
}

describe('P2 图形组件', () => {
    it('TypeSeal：紧凑模式只留方章并保留辅助标签，完整模式显示类型名', () => {
        const compact = mount(TypeSeal, { props: { type: 'patent', compact: true } })
        expect(compact.text()).toBe('专利')
        expect(compact.get('.type-seal').attributes('title')).toBe('专利')
        expect(compact.get('.type-seal-label').classes()).toContain('sr-only')
        const full = mount(TypeSeal, { props: { type: 'award' } })
        expect(full.text()).toBe('获奖')
        expect(full.get('.type-seal-label').classes()).not.toContain('sr-only')
    })

    it('StatusBadge：语义色调进入类名，文字始终保留', () => {
        const wrapper = mount(StatusBadge, { props: { label: '已认领', tone: 'success', icon: 'claim', size: 'md' } })
        const badge = wrapper.get('.status-badge')
        expect(badge.classes()).toEqual(expect.arrayContaining(['is-success', 'is-md']))
        expect(wrapper.text()).toBe('已认领')
        expect(wrapper.find('svg').exists()).toBe(true)
    })

    it('ScholarAvatar：中文取首字、拉丁取缩写，装饰用途默认隐藏', () => {
        expect(mount(ScholarAvatar, { props: { name: '林一' } }).text()).toBe('林')
        expect(mount(ScholarAvatar, { props: { name: 'ada lovelace', size: 'sm' } }).text()).toBe('AL')
        const wrapper = mount(ScholarAvatar, { props: { name: '   ' } })
        expect(wrapper.text()).toBe('—')
        expect(wrapper.get('.avatar-circle').attributes('aria-hidden')).toBe('true')
    })

    it('RingGauge：弧段按占比计算，图例给出数值与百分比，无数据时显示空轨', () => {
        const wrapper = mount(RingGauge, {
            props: {
                label: '四类成果构成',
                unit: ' 项',
                caption: '项公开成果',
                segments: [
                    { label: '论文', value: 3, tone: 'ink' },
                    { label: '专利', value: 1, tone: 'coast' },
                    { label: '项目', value: 0, tone: 'muted' },
                    { label: '获奖', value: 0, tone: 'soft' },
                ],
            },
        })
        expect(wrapper.get('.ring-figure').attributes('aria-label')).toContain('论文 3 项')
        expect(wrapper.findAll('.ring-arc')).toHaveLength(4)
        expect(wrapper.get('.ring-center strong').text()).toBe('4')
        expect(wrapper.get('.ring-center span').text()).toBe('项公开成果')
        expect(wrapper.text()).toContain('75%')
        expect(wrapper.text()).toContain('25%')
        const empty = mount(RingGauge, { props: { label: '构成', segments: [] } })
        expect(empty.get('.ring-figure').attributes('aria-label')).toContain('暂无数据')
        expect(empty.get('.ring-track').classes()).toContain('is-empty')
    })

    it('YearHistogram：只把四位年份且计数为正的分面画成柱，点击单年即选中', async () => {
        const wrapper = mount(YearHistogram, {
            props: {
                buckets: [
                    { value: '2022', count: 2 },
                    { value: '2023', count: 0 },
                    { value: '2024', count: 4 },
                    { value: 'abcd', count: 5 },
                ],
            },
        })
        const bars = wrapper.findAll('.year-hist-bar')
        expect(bars).toHaveLength(2)
        expect(bars[0]!.attributes('aria-label')).toBe('2022 年 2 项')
        expect(bars[0]!.attributes('tabindex')).toBe('0')
        expect(bars[1]!.attributes('tabindex')).toBe('-1')
        await bars[1]!.trigger('click')
        expect(wrapper.emitted('select')).toEqual([[{ from: '2024', to: '2024' }]])
        await wrapper.get('.year-hist-track').trigger('dblclick')
        expect(wrapper.emitted('select')).toHaveLength(1)
        const ranged = mount(YearHistogram, {
            props: { buckets: [{ value: '2022', count: 2 }], from: '2022', to: '2022' },
        })
        await ranged.get('.year-hist-track').trigger('dblclick')
        expect(ranged.emitted('select')).toEqual([[{ from: '', to: '' }]])
        expect(mount(YearHistogram, { props: { buckets: [] } }).get('.year-hist').classes()).toContain('is-empty')
    })

    it('StepRail：已完成步骤可点击回退，未来步骤禁用', async () => {
        const wrapper = mount(StepRail, {
            props: {
                current: 1,
                steps: [
                    { key: 'a', label: '核对档案', icon: 'id-card' },
                    { key: 'b', label: '证明材料', icon: 'upload' },
                    { key: 'c', label: '确认提交', icon: 'check' },
                ],
            },
        })
        const buttons = wrapper.findAll('.step-button')
        expect(buttons).toHaveLength(3)
        expect(buttons[0]!.attributes('disabled')).toBeUndefined()
        expect(buttons[1]!.attributes('aria-current')).toBe('step')
        expect(buttons[2]!.attributes('disabled')).toBeDefined()
        await buttons[0]!.trigger('click')
        await buttons[2]!.trigger('click')
        expect(wrapper.emitted('go')).toEqual([[0]])
        expect(wrapper.findAll('.step-item.is-done')).toHaveLength(1)
    })
})

describe('页面 05 认领申请三步向导', () => {
    afterEach(() => {
        session.accessToken = ''
        resetForTest()
    })

    async function mountClaim(path: string, handler: (url: string, init?: RequestInit) => { status: number; body: unknown }) {
        session.accessToken = 'test-token'
        configureForTest({
            base: '',
            trace: () => 'trace-claim',
            fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
                const { status, body } = handler(String(input), init)
                return new Response(JSON.stringify(body), {
                    status,
                    headers: { 'Content-Type': 'application/json' },
                })
            }) as typeof fetch,
        })
        const router = createRouter({
            history: createMemoryHistory(),
            routes: [
                { path: '/archive/scholars/:id/claim', name: 'claim', component: ClaimView },
                { path: '/login', name: 'login', component: { template: '<div />' } },
                { path: '/archive/scholars/:id', name: 'scholar-detail', component: { template: '<div />' } },
                { path: '/archive/scholars', name: 'scholars', component: { template: '<div />' } },
                { path: '/workbench/claims', name: 'claim-status', component: { template: '<div />' } },
            ],
        })
        await router.push(path)
        await router.isReady()
        const wrapper = mount(ClaimView, { global: { plugins: [router] } })
        await flushPromises()
        return wrapper
    }

    it('核对档案 → 证明材料 → 确认提交，提交后展示申请编号与进度时间轴', async () => {
        const submitted: Array<Record<string, unknown>> = []
        let evidenceUploads = 0
        const wrapper = await mountClaim('/archive/scholars/42/claim?previous=OLD-1', (url, init) => {
            if (url === '/api/v1/scholars/42') {
                return {
                    status: 200,
                    body: envelope({
                        scholar: { id: '42', name: '林一', institutionNames: ['示例大学'], claimState: 'unclaimed', orcid: null },
                        researchFields: null,
                        outputCounts: null,
                        panelStatus: {
                            researchFields: { state: 'unavailable', dataAsOf: null },
                            outputCounts: { state: 'unavailable', dataAsOf: null },
                        },
                        version: 1,
                    }),
                }
            }
            if (url.startsWith('/api/v1/scholars/42/outputs')) {
                return {
                    status: 200,
                    body: envelope({
                        items: [
                            { id: '900001', title: '目标学者论文 A', type: 'paper', relatedDate: '2025-01-01', authors: [] },
                            { id: '900002', title: '目标学者专利 B', type: 'patent', relatedDate: '2024-05-01', authors: [] },
                            { id: '999999', title: '其他学者成果', type: 'paper', relatedDate: '2023-01-01', authors: [] },
                        ],
                        page: 1,
                        size: 100,
                        total: 3,
                    }),
                }
            }
            if (url === '/api/v1/claim-evidence') {
                evidenceUploads += 1
                return { status: 200, body: envelope({ id: `ev-${evidenceUploads}`, mediaType: 'application/pdf', sizeBytes: 3 }) }
            }
            if (url === '/api/v1/claims') {
                submitted.push(JSON.parse(String(init?.body)) as Record<string, unknown>)
                return {
                    status: 200,
                    body: envelope({ id: 'CLM-2026-001', scholarId: '42', status: 'submitted', queueState: 'normal',
                        missingConditions: [], reviewReason: null, version: 1, submittedAt: '2026-12-25T00:00:00Z', reviewedAt: null }),
                }
            }
            return { status: 404, body: { code: 40401, message: 'not found', details: [], traceId: 'x' } }
        })

        // 第一步：首输入框同步预填学者编号，重新申请标记来自查询参数
        expect(wrapper.get('input').element.value).toBe('42')
        expect(wrapper.text()).toContain('重新申请 · 上一次 OLD-1')
        expect(wrapper.findAll('.step-button')).toHaveLength(3)
        await pause(400)
        expect(wrapper.find('.arc-portal-mini').exists()).toBe(true)
        expect(wrapper.text()).toContain('未认领')

        const verifyInputs = wrapper.findAll('.arc-step-panel input')
        await verifyInputs[1]!.setValue('张三')
        await verifyInputs[2]!.setValue('示例大学')
        await verifyInputs[3]!.setValue('zhangsan@example.org')
        await wrapper.get('form.arc-step-panel').trigger('submit')
        await pause()
        expect(wrapper.findAll('.step-item.is-done')).toHaveLength(1)

        // 第二步：只能勾选目标学者返回的关联成果；材料可追加、可一键清空并即时校验
        await pause()
        const outputBoxes = wrapper.findAll('.arc-output-option input[type="checkbox"]')
        expect(outputBoxes).toHaveLength(3)
        await outputBoxes[0]!.setValue(true)
        await outputBoxes[1]!.setValue(true)
        await wrapper.get('textarea').setValue('本人为该学者，申请认领门户。')
        const fileInput = wrapper.get('input[type="file"]')
        expect(fileInput.attributes('multiple')).toBeDefined()
        const firstFile = new File(['abc'], 'proof.pdf', { type: 'application/pdf' })
        const secondFile = new File(['def'], 'id-card.png', { type: 'image/png' })
        Object.defineProperty(fileInput.element, 'files', { value: [firstFile], configurable: true })
        await fileInput.trigger('change')
        Object.defineProperty(fileInput.element, 'files', { value: [secondFile], configurable: true })
        await fileInput.trigger('change')
        expect(wrapper.findAll('.arc-file')).toHaveLength(2)
        expect(wrapper.get('.arc-file').text()).toContain('proof.pdf')
        expect(wrapper.get('.arc-file').text()).toContain('3 B')
        expect(wrapper.text()).toContain('已选 2 份材料')
        expect(wrapper.get('.arc-dropzone').text()).toContain('拖放证明材料到此处')
        expect(wrapper.find('.arc-capacity .meter-track').exists()).toBe(true)
        // 非法格式在选择阶段立即提示且不进入列表
        const badFile = new File(['x'], 'bad.exe', { type: 'application/octet-stream' })
        Object.defineProperty(fileInput.element, 'files', { value: [badFile], configurable: true })
        await fileInput.trigger('change')
        expect(wrapper.findAll('.arc-file')).toHaveLength(2)
        expect(wrapper.get('[role="alert"]').text()).toContain('仅支持非空 PDF、JPG 或 PNG')
        await wrapper.get('form.arc-step-panel').trigger('submit')
        await pause()

        // 第三步：复核信息后提交
        const confirm = wrapper.get('.arc-step-panel').text()
        expect(wrapper.get('.arc-step-panel').attributes('aria-label')).toBe('确认提交')
        expect(confirm).toContain('张三')
        expect(confirm).toContain('zhangsan@example.org')
        expect(confirm).toContain('2 项')
        expect(confirm).toContain('2 份')
        await wrapper.findAll('button').find((button) => button.text().includes('提交认领'))!.trigger('click')
        await pause()

        expect(evidenceUploads).toBe(2)
        expect(submitted).toHaveLength(1)
        expect(submitted[0]).toMatchObject({
            scholarId: '42',
            applicantName: '张三',
            contactEmail: 'zhangsan@example.org',
            institution: '示例大学',
            statement: '本人为该学者，申请认领门户。',
            previousApplicationId: 'OLD-1',
            selectedOutputIds: ['900001', '900002'],
            evidenceIds: ['ev-1', 'ev-2'],
        })
        expect(wrapper.text()).toContain('申请已提交')
        expect(wrapper.text()).toContain('CLM-2026-001')
        expect(wrapper.text()).toContain('已提交')
        expect(wrapper.get('.arc-claim-done .timeline-rail').text()).toContain('申请已提交')
        const feedback = wrapper.findAll('a').find((anchor) => anchor.text().includes('查看申请反馈'))
        expect(feedback?.attributes('href')).toBe('/workbench/claims')
    })
})