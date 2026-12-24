import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it } from 'vitest'
import type { Component } from 'vue'

import { api, configureForTest, resetForTest } from '@/api/client'
import type { Envelope } from '@/api/contract'
import AccessView from '@/views/AccessView.vue'
import AuditView from '@/views/AuditView.vue'
import ClaimStatusView from '@/views/ClaimStatusView.vue'
import ClaimView from '@/views/ClaimView.vue'
import CollectionView from '@/views/CollectionView.vue'
import GovernanceView from '@/views/GovernanceView.vue'
import ReviewView from '@/views/ReviewView.vue'

interface MockResult {
    status: number
    body: unknown
    headers?: Record<string, string>
    raw?: boolean
}

interface RecordedCall {
    url: string
    method: string
    headers: Record<string, string>
    body: unknown
    contentType: string | null
}

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-c2-09' }
}

/** 可控 fetch：记录 URL、方法、请求头与请求体，按 URL/方法返回固定信封或二进制响应。 */
function respond(handler: (url: string, init?: RequestInit) => MockResult): RecordedCall[] {
    const calls: RecordedCall[] = []
    configureForTest({
        base: '',
        trace: () => 'trace-c2-09',
        fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
            const url = String(input)
            const method = init?.method ?? 'GET'
            const headers = (init?.headers ?? {}) as Record<string, string>
            let body: unknown = init?.body
            if (typeof init?.body === 'string') body = JSON.parse(init.body)
            calls.push({ url, method, headers, body, contentType: headers['Content-Type'] ?? null })
            const result = handler(url, init)
            if (result.raw) {
                // jsdom 的 Blob 缺少 Node Response 所需的 stream 方法，先转为 ArrayBuffer 构造二进制响应。
                const rawBody =
                    result.body instanceof Blob ? await result.body.arrayBuffer() : (result.body as BodyInit)
                return new Response(rawBody, {
                    status: result.status,
                    headers: { ...(result.headers ?? {}) },
                })
            }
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
            { path: '/claim', component: ClaimView },
            { path: '/claim/status', component: ClaimStatusView },
            { path: '/admin/claims', component: ReviewView },
            { path: '/admin/collection', component: CollectionView },
            { path: '/admin/governance', component: GovernanceView },
            { path: '/admin/audit', component: AuditView },
            { path: '/admin/access', component: AccessView },
            { path: '/login', component: { template: '<div />' } },
            { path: '/scholars', component: { template: '<div />' } },
            { path: '/scholars/:id', component: { template: '<div />' } },
            { path: '/outputs/:id', component: { template: '<div />' } },
            { path: '/search', component: { template: '<div />' } },
        ],
    })
    await router.push(path)
    await router.isReady()
    const wrapper = mount(component, { global: { plugins: [router] } })
    await settle(wrapper)
    return { wrapper, router }
}

const claimSummary = {
    id: 'C1',
    scholarId: 'S1',
    status: 'pending_review' as const,
    queueState: 'normal' as const,
    missingConditions: [],
    reviewReason: null,
    version: 2,
    submittedAt: '2026-12-08T06:00:00Z',
    reviewedAt: null,
}

const claimDetail = {
    ...claimSummary,
    applicantId: 'A1',
    evidence: [{ id: 'E1', mediaType: 'application/pdf' as const, sizeBytes: 1024 }],
    previousApplicationId: null,
    applicantName: '示例申请人',
    institution: '示例大学',
    contactEmail: 'applicant@example.org',
    statement: '以公开成果和材料提供身份佐证。',
    selectedOutputIds: ['O1'],
}

const taskPending = {
    id: 'T1',
    status: 'PENDING' as const,
    resultStatus: null,
    processed: 0,
    total: null,
    fetched: 0,
    failed: 0,
    progressUpdatedAt: '2026-12-08T06:00:00Z',
    downstream: { indexState: 'pending' as const, statsState: 'pending' as const },
    failureReasons: [],
    version: 1,
    statusUrl: '/api/v1/admin/collection/tasks/T1',
    attempt: 1,
    operation: null,
}

const taskFailed = {
    ...taskPending,
    id: 'T2',
    status: 'FAILED' as const,
    processed: 40,
    total: 100,
    fetched: 30,
    failed: 10,
    failureReasons: ['源站响应超时'],
    version: 3,
    statusUrl: '/api/v1/admin/collection/tasks/T2',
}

const taskRunning = {
    ...taskPending,
    id: 'T3',
    status: 'RUNNING' as const,
    processed: 30,
    total: 100,
    fetched: 30,
    version: 2,
    statusUrl: '/api/v1/admin/collection/tasks/T3',
}

const governanceItem = {
    id: 'G1',
    kind: 'duplicate',
    status: 'pending' as const,
    objectId: 'O10',
    version: 2,
    evidence: { kind: 'source_record' as const, referenceId: 'R1', summary: '两条记录标题近似，需人工核对。' },
}

const governancePreview = {
    previewId: 'PV1',
    version: 2,
    affectedOutputs: 1,
    affectedScholars: 1,
    affectedSearch: 1,
    affectedIds: ['O10', 'O11'],
}

const auditEvent = {
    id: 'AUD1',
    traceId: 'trace-1',
    actorType: 'account',
    actorId: '9',
    action: 'governance.merge',
    objectType: 'governance',
    objectId: 'G1',
    detail: 'difference=0',
    beforeValue: { password: '[REDACTED]', version: 2 },
    afterValue: { password: '[REDACTED]', version: 3 },
    result: 'success',
    createdAt: '2026-12-07T02:00:00Z',
}

const pdfFile = () => new File(['%PDF-1.4'], 'evidence.pdf', { type: 'application/pdf' })

async function uploadFile(wrapper: ReturnType<typeof mount>, inputIndex = 0): Promise<void> {
    const input = wrapper.findAll('input[type="file"]')[inputIndex]
    const file = pdfFile()
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await settle(wrapper)
}

function findCall(calls: RecordedCall[], predicate: (call: RecordedCall) => boolean): RecordedCall {
    const found = calls.find(predicate)
    expect(found).toBeTruthy()
    return found!
}

describe('页面 05 认领申请：材料上传与提交', () => {
    afterEach(() => resetForTest())

    it('真实上传材料并提交申请，携带幂等键与材料引用', async () => {
        const calls = respond((url) => {
            if (url.includes('/api/v1/claim-evidence')) {
                return { status: 201, body: envelope({ id: 'E1', mediaType: 'application/pdf', sizeBytes: 8 }) }
            }
            if (url === '/api/v1/claims') return { status: 201, body: envelope(claimSummary) }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ClaimView, '/claim?scholarId=S1')
        await wrapper.get('form').trigger('submit')
        await uploadFile(wrapper)

        const uploadCall = findCall(calls, (call) => call.url.includes('/api/v1/claim-evidence'))
        expect(uploadCall.headers['Idempotency-Key']).toBeTruthy()
        expect(uploadCall.headers['Content-Type']).toBeUndefined()
        expect(uploadCall.body instanceof FormData).toBe(true)
        expect(wrapper.text()).toContain('#E1')

        await wrapper.get('form').trigger('submit')
        await wrapper.get('#claim-name').setValue('示例申请人')
        await wrapper.get('#claim-email').setValue('applicant@example.org')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        const submitCall = findCall(calls, (call) => call.method === 'POST' && call.url === '/api/v1/claims')
        expect(submitCall.headers['Idempotency-Key']).toBeTruthy()
        expect(submitCall.body).toMatchObject({
            scholarId: 'S1',
            evidenceIds: ['E1'],
            applicantName: '示例申请人',
            contactEmail: 'applicant@example.org',
            institution: null,
            previousApplicationId: null,
        })
        expect(wrapper.text()).toContain('认领申请已提交')
    })

    it('材料超限 413 显示明确错误且不加入材料列表', async () => {
        respond((url) => {
            if (url.includes('/api/v1/claim-evidence')) {
                return {
                    status: 413,
                    body: { code: 41301, message: '材料单件不得超过 5000000 字节', details: [], traceId: 'trace-413' },
                }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ClaimView, '/claim?scholarId=S1')
        await wrapper.get('form').trigger('submit')
        await uploadFile(wrapper)

        expect(wrapper.text()).toContain('材料单件不得超过 5,000,000 字节')
        expect(wrapper.text()).not.toContain('#E1')
    })
})

describe('页面 11 申请反馈：补件与申诉', () => {
    afterEach(() => resetForTest())

    it('待补件申请提交最终材料列表并携带当前版本', async () => {
        let supplemented = false
        const detailPending = {
            ...claimDetail,
            id: 'C1',
            status: 'pending_conditions' as const,
            missingConditions: ['请上传至少一份认领证明材料'],
            version: 2,
        }
        const calls = respond((url, init) => {
            if (url === '/api/v1/claims/C1' && (init?.method ?? 'GET') === 'GET') {
                return {
                    status: 200,
                    body: envelope(
                        supplemented
                            ? { ...detailPending, status: 'pending_review', missingConditions: [], version: 3 }
                            : detailPending,
                    ),
                }
            }
            if (url.includes('/api/v1/claims/C1/evidence') && init?.method === 'POST') {
                supplemented = true
                return {
                    status: 200,
                    body: envelope({ ...claimSummary, status: 'pending_review', version: 3 }),
                }
            }
            if (url.includes('/api/v1/claim-appeals/mine')) {
                return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 100 }) }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ClaimStatusView, '/claim/status?id=C1')

        expect(wrapper.text()).toContain('原单补件')
        expect(wrapper.text()).toContain('#E1')
        await wrapper.get('form.supplement-form').trigger('submit')
        await settle(wrapper)

        const supplementCall = findCall(calls, (call) => call.url.includes('/api/v1/claims/C1/evidence'))
        expect(supplementCall.headers['Idempotency-Key']).toBeTruthy()
        expect(supplementCall.body).toMatchObject({ version: 2, evidenceIds: ['E1'] })
        expect(wrapper.text()).toContain('补件已提交')
    })

    it('已驳回申请可上传新材料并提交申诉', async () => {
        const detailRejected = {
            ...claimDetail,
            id: 'C1',
            status: 'rejected' as const,
            reviewReason: '材料机构信息不一致',
            version: 3,
        }
        const calls = respond((url, init) => {
            if (url === '/api/v1/claims/C1' && (init?.method ?? 'GET') === 'GET') {
                return { status: 200, body: envelope(detailRejected) }
            }
            if (url.includes('/api/v1/claim-evidence') && init?.method === 'POST') {
                return { status: 201, body: envelope({ id: 'E9', mediaType: 'application/pdf', sizeBytes: 8 }) }
            }
            if (url.includes('/api/v1/claims/C1/appeals') && init?.method === 'POST') {
                return {
                    status: 201,
                    body: envelope({
                        id: 'AP1',
                        claimId: 'C1',
                        status: 'pending_review',
                        reason: '补充机构证明',
                        evidenceIds: ['E9'],
                        version: 1,
                        submittedAt: '2026-12-09T06:00:00Z',
                        reviewReason: null,
                    }),
                }
            }
            if (url.includes('/api/v1/claim-appeals/mine')) {
                return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 100 }) }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ClaimStatusView, '/claim/status?id=C1')

        expect(wrapper.text()).toContain('提交申诉')
        await uploadFile(wrapper)
        expect(wrapper.text()).toContain('#E9')
        await wrapper.get('#appeal-reason').setValue('补充机构证明')
        await wrapper.get('form.appeal-form').trigger('submit')
        await settle(wrapper)

        const appealCall = findCall(calls, (call) => call.url.includes('/api/v1/claims/C1/appeals'))
        expect(appealCall.headers['Idempotency-Key']).toBeTruthy()
        expect(appealCall.body).toMatchObject({ version: 3, reason: '补充机构证明', evidenceIds: ['E9'] })
        expect(wrapper.text()).toContain('申诉已提交')
    })
})

describe('页面 08 认领审核：申请与申诉', () => {
    afterEach(() => resetForTest())

    it('通过前必须勾选清晰、有效、一致三项，并带版本提交审核', async () => {
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.startsWith('/api/v1/admin/claims/C1') && method === 'GET') {
                return { status: 200, body: envelope(claimDetail) }
            }
            if (url.includes('/api/v1/admin/claims/C1/review') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({
                        ...claimSummary,
                        status: 'approved',
                        version: 3,
                        reviewReason: '材料清晰、有效并与目标学者一致。',
                        reviewedAt: '2026-12-08T06:30:00Z',
                    }),
                }
            }
            if (url.startsWith('/api/v1/admin/claims') && method === 'GET') {
                return { status: 200, body: envelope({ items: [claimSummary], total: 1, page: 1, size: 20 }) }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ReviewView, '/admin/claims')
        expect(wrapper.text()).toContain('示例申请人的认领申请')

        const approve = wrapper.findAll('button').find((button) => button.text().includes('通过申请'))
        await approve!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('通过前请逐项核对')

        for (const checkbox of wrapper.findAll('input[type="checkbox"]')) {
            await checkbox.setValue(true)
        }
        await wrapper.get('#review-reason').setValue('三项材料核对完成')
        await approve!.trigger('click')
        await settle(wrapper)

        const reviewCall = findCall(calls, (call) => call.url.includes('/api/v1/admin/claims/C1/review'))
        expect(reviewCall.body).toMatchObject({
            decision: 'approve',
            reason: '三项材料核对完成',
            version: 2,
            checkClear: true,
            checkValid: true,
            checkConsistent: true,
        })
        expect(wrapper.text()).toContain('审核已提交：审核通过')
    })

    it('审核版本冲突 409 显示冲突与 traceId', async () => {
        respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/review') && method === 'POST') {
                return {
                    status: 409,
                    body: { code: 40901, message: '申请版本已更新，请刷新后重试', details: [], traceId: 'trace-409' },
                }
            }
            if (url.startsWith('/api/v1/admin/claims/') && method === 'GET') {
                return { status: 200, body: envelope(claimDetail) }
            }
            return { status: 200, body: envelope({ items: [claimSummary], total: 1, page: 1, size: 20 }) }
        })
        const { wrapper } = await mountAt(ReviewView, '/admin/claims')
        for (const checkbox of wrapper.findAll('input[type="checkbox"]')) {
            await checkbox.setValue(true)
        }
        await wrapper.get('#review-reason').setValue('核对完成')
        const reject = wrapper.findAll('button').find((button) => button.text().includes('驳回申请'))
        await reject!.trigger('click')
        await settle(wrapper)

        expect(wrapper.text()).toContain('审核状态或版本已变化')
        expect(wrapper.text()).toContain('trace-409')
    })

    it('申诉审核队列提交审核并携带幂等键', async () => {
        const appeal = {
            id: 'AP1',
            claimId: 'C1',
            status: 'pending_review',
            reason: '补充机构证明',
            evidenceIds: ['E9'],
            version: 1,
            submittedAt: '2026-12-09T06:00:00Z',
            reviewReason: null,
        }
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/api/v1/admin/claim-appeals/AP1/review') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({ ...appeal, status: 'approved', version: 2, reviewReason: '材料核验通过' }),
                }
            }
            if (url.includes('/api/v1/admin/claim-appeals') && method === 'GET') {
                return { status: 200, body: envelope({ items: [appeal], total: 1, page: 1, size: 20 }) }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(ReviewView, '/admin/claims')
        const appealsTab = wrapper.findAll('button').find((button) => button.text().includes('申诉审核'))
        await appealsTab!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('原申请 C1 的申诉')

        for (const checkbox of wrapper.findAll('input[type="checkbox"]')) {
            await checkbox.setValue(true)
        }
        await wrapper.get('#appeal-review-reason').setValue('材料核验通过')
        const approve = wrapper.findAll('button').find((button) => button.text().includes('通过申诉'))
        await approve!.trigger('click')
        await settle(wrapper)

        const appealCall = findCall(calls, (call) => call.url.includes('/api/v1/admin/claim-appeals/AP1/review'))
        expect(appealCall.headers['Idempotency-Key']).toBeTruthy()
        expect(appealCall.body).toMatchObject({
            decision: 'approve',
            version: 1,
            checkClear: true,
            checkValid: true,
            checkConsistent: true,
        })
        expect(wrapper.text()).toContain('申诉审核已提交：审核通过')
    })
})

describe('页面 07 采集任务：六态、回执与动作', () => {
    afterEach(() => resetForTest())

    it('展示任务状态与下游，并提交带版本与幂等键的停止动作', async () => {
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/collection/sources') && method === 'GET') {
                return {
                    status: 200,
                    body: envelope({
                        items: [
                            {
                                id: 'SRC1',
                                name: '示例公开源',
                                robotsAllowed: true,
                                license: 'CC-BY',
                                rateLimit: 1,
                                configVersion: 'cfg-1',
                                status: 'active',
                                permissionStatus: 'approved',
                            },
                        ],
                        total: 1,
                        page: 1,
                        size: 100,
                    }),
                }
            }
            if (url.includes('/collection/tasks/T1/actions') && method === 'POST') {
                return {
                    status: 202,
                    body: envelope({
                        ...taskPending,
                        version: 2,
                        operation: { action: 'stop', state: 'accepted' },
                    }),
                }
            }
            if (url.includes('/collection/tasks/T1') && method === 'GET') {
                return { status: 200, body: envelope(taskPending) }
            }
            if (url.includes('/collection/tasks?') && method === 'GET') {
                return {
                    status: 200,
                    body: envelope({ items: [taskPending, taskFailed, taskRunning], total: 3, page: 1, size: 20 }),
                }
            }
            return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 20 }) }
        })
        const { wrapper } = await mountAt(CollectionView, '/admin/collection')
        expect(wrapper.text()).toContain('待执行')
        expect(wrapper.text()).toContain('当前页任务')

        await wrapper.get('#collection-action-reason').setValue('人工停止重复采集')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        const actionCall = findCall(calls, (call) => call.url.includes('/collection/tasks/T1/actions'))
        expect(actionCall.headers['Idempotency-Key']).toBeTruthy()
        expect(actionCall.body).toMatchObject({ action: 'stop', version: 1, reason: '人工停止重复采集' })
        expect(wrapper.text()).toContain('停止动作已受理')
    })

    it('新建任务提交数据源与幂等键，返回 202 受理回执', async () => {
        const created = { ...taskPending, id: 'T9', statusUrl: '/api/v1/admin/collection/tasks/T9' }
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/collection/sources') && method === 'GET') {
                return {
                    status: 200,
                    body: envelope({
                        items: [
                            {
                                id: 'SRC1',
                                name: '示例公开源',
                                robotsAllowed: true,
                                license: 'CC-BY',
                                rateLimit: 1,
                                configVersion: 'cfg-1',
                                status: 'active',
                                permissionStatus: 'approved',
                            },
                        ],
                        total: 1,
                        page: 1,
                        size: 100,
                    }),
                }
            }
            if (url.includes('/collection/sources/SRC1/validate') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({ sourceId: 'SRC1', configVersion: 'cfg-1', eligible: true, reasons: [] }),
                }
            }
            if (url === '/api/v1/admin/collection/tasks' && method === 'POST') {
                return { status: 202, body: envelope(created) }
            }
            if (url.includes('/collection/tasks/T9') && method === 'GET') {
                return { status: 200, body: envelope(created) }
            }
            if (/\/collection\/tasks\/[^/?]+$/.test(url) && method === 'GET') {
                return { status: 200, body: envelope(taskPending) }
            }
            if (url.includes('/collection/tasks?') && method === 'GET') {
                return { status: 200, body: envelope({ items: [taskPending], total: 1, page: 1, size: 20 }) }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(CollectionView, '/admin/collection')
        const openForm = wrapper.findAll('button').find((button) => button.text().includes('新建采集任务'))
        await openForm!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('校验数据源准入')
        const validate = wrapper.findAll('button').find((button) => button.text().includes('校验数据源准入'))
        await validate!.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('符合准入条件')

        await wrapper.get('.inline-form form').trigger('submit')
        await settle(wrapper)

        const createCall = findCall(calls, (call) => call.method === 'POST' && call.url === '/api/v1/admin/collection/tasks')
        expect(createCall.headers['Idempotency-Key']).toBeTruthy()
        expect(createCall.body).toEqual({
            sourceId: 'SRC1',
            mode: 'full',
            windowStart: null,
            windowEnd: null,
        })
        expect(wrapper.text()).toContain('采集任务已受理：T9')
    })
})

describe('页面 09 数据治理：预览与执行对照', () => {
    afterEach(() => resetForTest())

    it('预览影响后执行，并展示执行与预览影响范围对照', async () => {
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/governance/G1/preview') && method === 'POST') {
                return { status: 200, body: envelope(governancePreview) }
            }
            if (url.includes('/governance/G1/execute') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({ id: 'G1', version: 3, auditId: 'AU1', affectedIds: ['O10', 'O11'] }),
                }
            }
            if (url.includes('/governance?') && method === 'GET') {
                return {
                    status: 200,
                    body: envelope({ items: [governanceItem], total: 1, page: 1, size: 20 }),
                }
            }
            return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 20 }) }
        })
        const { wrapper } = await mountAt(GovernanceView, '/admin/governance')
        expect(wrapper.text()).toContain('两条记录标题近似，需人工核对。')

        await wrapper.get('#governance-target').setValue('O11')
        await wrapper.get('#governance-reason').setValue('重复记录合并')
        const previewButton = wrapper.findAll('button').find((button) => button.text().includes('预览影响'))
        await previewButton!.trigger('click')
        await settle(wrapper)

        const previewCall = findCall(calls, (call) => call.url.includes('/governance/G1/preview'))
        expect(previewCall.body).toEqual({
            version: 2,
            action: 'merge',
            reason: '重复记录合并',
            targetId: 'O11',
        })
        expect(wrapper.text()).toContain('PV1')
        expect(wrapper.text()).toContain('受影响标识')

        const executeButton = wrapper.findAll('button').find((button) => button.text().includes('执行治理'))
        await executeButton!.trigger('click')
        await settle(wrapper)

        const executeCall = findCall(calls, (call) => call.url.includes('/governance/G1/execute'))
        expect(executeCall.headers['Idempotency-Key']).toBeTruthy()
        expect(executeCall.body).toEqual({ previewId: 'PV1', version: 2 })
        expect(wrapper.text()).toContain('执行受影响 ID 与预览一致')
        expect(wrapper.text()).toContain('AU1')
    })

    it('预览失效 409 时提示重新预览', async () => {
        respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/governance/G1/preview') && method === 'POST') {
                return { status: 200, body: envelope(governancePreview) }
            }
            if (url.includes('/governance/G1/execute') && method === 'POST') {
                return {
                    status: 409,
                    body: { code: 40901, message: '预览已失效，请重新预览', details: [], traceId: 'trace-409' },
                }
            }
            if (url.includes('/governance?') && method === 'GET') {
                return {
                    status: 200,
                    body: envelope({ items: [governanceItem], total: 1, page: 1, size: 20 }),
                }
            }
            return { status: 200, body: envelope({ items: [], total: 0, page: 1, size: 20 }) }
        })
        const { wrapper } = await mountAt(GovernanceView, '/admin/governance')
        await wrapper.get('#governance-reason').setValue('重复记录合并')
        const previewButton = wrapper.findAll('button').find((button) => button.text().includes('预览影响'))
        await previewButton!.trigger('click')
        await settle(wrapper)
        const executeButton = wrapper.findAll('button').find((button) => button.text().includes('执行治理'))
        await executeButton!.trigger('click')
        await settle(wrapper)

        expect(wrapper.text()).toContain('治理状态、版本或预览已失效')
        expect(wrapper.text()).toContain('trace-409')
    })
})

describe('页面 10 审计日志：过滤、分页与脱敏前后值', () => {
    afterEach(() => resetForTest())

    it('按过滤条件查询并展示分页与脱敏前后值', async () => {
        const calls = respond((url) => {
            const page = new URL(url, 'http://local').searchParams.get('page') ?? '1'
            return {
                status: 200,
                body: envelope({ items: [auditEvent], total: 25, page: Number(page), size: 20 }),
            }
        })
        const { wrapper } = await mountAt(AuditView, '/admin/audit')
        expect(wrapper.text()).toContain('governance.merge')
        expect(wrapper.text()).toContain('[REDACTED]')

        await wrapper.get('#audit-trace').setValue('trace-1')
        await wrapper.get('#audit-actor').setValue('9')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)
        const filteredCall = calls[calls.length - 1]
        expect(filteredCall.url).toContain('traceId=trace-1')
        expect(filteredCall.url).toContain('actorId=9')
        expect(filteredCall.url).toContain('page=1')

        const nextButton = wrapper.get('button[aria-label="下一页"]')
        await nextButton.trigger('click')
        await settle(wrapper)
        const pageCall = calls[calls.length - 1]
        expect(pageCall.url).toContain('page=2')
        expect(pageCall.url).toContain('traceId=trace-1')
    })
})

describe('页面 14 权限范围：授予与撤销', () => {
    afterEach(() => resetForTest())

    it('授予与撤销分别调用真实接口并携带幂等键', async () => {
        const calls = respond((url, init) => {
            const method = init?.method ?? 'GET'
            if (url.includes('/permissions/grant') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({ accountId: 'ACC1', permission: 'collection:manage', granted: true }),
                }
            }
            if (url.includes('/permissions/revoke') && method === 'POST') {
                return {
                    status: 200,
                    body: envelope({ accountId: 'ACC1', permission: 'collection:manage', granted: false }),
                }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(AccessView, '/admin/access')
        await wrapper.get('#access-account').setValue('ACC1')
        await wrapper.get('#access-reason').setValue('职责调整')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        const grantCall = findCall(calls, (call) => call.url.includes('/permissions/grant'))
        expect(grantCall.headers['Idempotency-Key']).toBeTruthy()
        expect(grantCall.body).toEqual({ permission: 'collection:manage', reason: '职责调整' })
        expect(wrapper.text()).toContain('授予成功')

        await wrapper.get('#access-action').setValue('revoke')
        await wrapper.get('#access-reason').setValue('离岗撤销')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)
        const revokeCall = findCall(calls, (call) => call.url.includes('/permissions/revoke'))
        expect(revokeCall.headers['Idempotency-Key']).toBeTruthy()
        expect(revokeCall.body).toEqual({ permission: 'collection:manage', reason: '离岗撤销' })
        expect(wrapper.text()).toContain('撤销成功')
    })

    it('403 时显示无权限且不显示成功回执', async () => {
        respond((url, init) => {
            if (url.includes('/permissions/grant') && init?.method === 'POST') {
                return {
                    status: 403,
                    body: { code: 40301, message: '权限不足', details: [], traceId: 'trace-403' },
                }
            }
            return { status: 200, body: envelope({}) }
        })
        const { wrapper } = await mountAt(AccessView, '/admin/access')
        await wrapper.get('#access-account').setValue('ACC1')
        await wrapper.get('#access-reason').setValue('职责调整')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)

        expect(wrapper.text()).toContain('无权执行权限变更')
        expect(wrapper.text()).toContain('trace-403')
    })
})

describe('C2-09 类型化客户端：上传与材料读取', () => {
    afterEach(() => resetForTest())

    it('上传材料使用 multipart 且携带幂等键', async () => {
        const calls = respond(() => ({
            status: 201,
            body: envelope({ id: 'E1', mediaType: 'application/pdf', sizeBytes: 8 }),
        }))
        await api.uploadClaimEvidence(pdfFile(), 'idem-upload')
        expect(calls[0].method).toBe('POST')
        expect(calls[0].headers['Idempotency-Key']).toBe('idem-upload')
        expect(calls[0].headers['Content-Type']).toBeUndefined()
        expect(calls[0].body instanceof FormData).toBe(true)
    })

    it('受控读取材料返回文件流，403 时抛出 ApiError', async () => {
        respond(() => ({
            status: 200,
            raw: true,
            body: new Blob(['%PDF-1.4'], { type: 'application/pdf' }),
            headers: { 'Content-Type': 'application/pdf', 'X-Trace-Id': 'trace-file' },
        }))
        const file = await api.downloadClaimEvidence('E1')
        expect(file.contentType).toBe('application/pdf')
        expect(file.blob.size).toBeGreaterThan(0)

        respond(() => ({
            status: 403,
            body: { code: 40301, message: 'Material access denied', details: [], traceId: 'trace-403' },
        }))
        const error = await api.downloadClaimEvidence('E1').catch((value: unknown) => value)
        expect((error as { status: number }).status).toBe(403)
        expect((error as { traceId: string }).traceId).toBe('trace-403')
    })
})
