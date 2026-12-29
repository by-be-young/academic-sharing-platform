import { RouterLinkStub, mount, flushPromises } from '@vue/test-utils'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { configureForTest, request, resetForTest, session } from '@/api/client'
import { upload, useTask } from '@/api/task'
import { grantPermission, listAuditEvents, revokePermission } from '@/api/workbench'
import GovernanceView from '@/views/GovernanceView.vue'
import ReviewView from '@/views/ReviewView.vue'
import ClaimStatusView from '@/views/ClaimStatusView.vue'
import AuditView from '@/views/AuditView.vue'
import AccessView from '@/views/AccessView.vue'
import LoginView from '@/views/LoginView.vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import CollectionView from '@/views/CollectionView.vue'
import WorkbenchLayout from '@/layouts/WorkbenchLayout.vue'

/** 仅替换网关传输，保留序列化、错误映射、真实组件和按钮交互。 */
function reply(data: unknown, status = 200) {
    return new Response(JSON.stringify({ code: status===200?0:status*100+1, data, message:'失败' }), {status})
}
const global = { stubs: { RouterLink: RouterLinkStub } }
beforeEach(() => {
    session.set('test-token', 'test-csrf', {
        accountId: 'admin-1',
        username: 'admin',
        permissions: ['collection:manage', 'claim:review', 'data:govern', 'permission:configure'],
        scholarId: null,
    })
})
afterEach(resetForTest)

it('驳回显示意见，重新申请保留学者和原申请编号，仍可独立申诉', async () => {
    const rejected = { id: 'old', scholarId: '42', status: 'rejected', reviewReason: '证明不清晰',
        previousApplicationId: 'first', missingConditions: [], selectedOutputIds: [], evidence: [] }
    configureForTest({ fetch: async url => reply(String(url).includes('/mine')
        ? { items: [rejected], total: 1, page: 1 } : rejected) })
    const router = createRouter({ history: createMemoryHistory(), routes: [
        { path: '/claim/status', component: ClaimStatusView }, { path: '/claim', component: { template: '<div />' } },
    ] })
    await router.push('/claim/status')
    const wrapper = mount(ClaimStatusView, { global: { plugins: [router] } })
    await flushPromises()
    await wrapper.findAll('button').find(b => b.text().includes('查看详情'))!.trigger('click')
    await flushPromises()
    for (const label of ['证明不清晰', '上次申请 first', '提交申诉']) expect(wrapper.text()).toContain(label)
    await wrapper.get('a[href*="previous=old"]').trigger('click')
    await flushPromises()
    expect(router.currentRoute.value.query).toEqual({ scholar: '42', previous: 'old' })
})

it('材料按 multipart 上传，支持追加多份，超限、空文件与错误类型不发请求',async()=>{
    const send = vi.fn(async (_url:RequestInfo|URL,_init?:RequestInit)=>reply({id:'doc'}))
    configureForTest({fetch:send})
    const file = (size:number,type='application/pdf')=>new File([new Uint8Array(size)],'a.pdf',{type})
    expect(await upload([file(5000000)])).toEqual(['doc'])
    expect(send.mock.calls[0]?.[1]?.body).toBeInstanceOf(FormData)
    expect(send.mock.calls[0]?.[1]?.headers).not.toHaveProperty('Content-Type')
    expect(await upload([file(10), file(10)])).toEqual(['doc', 'doc'])
    for (const files of [[file(0)],[file(1,'text/html')],[file(5000001)],[file(5000000),file(5000000),file(5000000),file(5000000),file(1)]])
        await expect(upload(files)).rejects.toThrow()
    expect(send).toHaveBeenCalledTimes(3)
})

it('单份材料上传失败后重试复用同一文件对象，成功后不重复上传',async()=>{
    const file = new File([new Uint8Array(10)],'retry.pdf',{type:'application/pdf'})
    const send = vi.fn(async (_url:RequestInfo|URL,_init?:RequestInit)=>reply({id:'doc-retry'}))
        .mockResolvedValueOnce(new Response(JSON.stringify({code:50001,data:null,message:'上传失败'}),{status:500}))
    configureForTest({fetch:send})
    await expect(upload([file])).rejects.toThrow()
    expect(await upload([file])).toEqual(['doc-retry'])
    expect(await upload([file])).toEqual(['doc-retry'])
    expect(send).toHaveBeenCalledTimes(2)
})

it('补交材料在列表循环内仍能读取所选文件并提交材料引用', async () => {
    const pending = { id: 'c1', scholarId: '42', status: 'pending_conditions', queueState: 'normal',
        missingConditions: ['请上传至少一份认领证明材料'], reviewReason: null, version: 1,
        submittedAt: '2026-12-29T09:28:50Z', reviewedAt: null, applicantId: 'a1', evidence: [],
        previousApplicationId: null, applicantName: '张三', institution: null,
        contactEmail: 'zhangsan@example.org', statement: '', selectedOutputIds: [] }
    const supplementBodies: Array<Record<string, unknown>> = []
    const send = vi.fn(async (url: RequestInfo | URL, init?: RequestInit) => {
        const path = String(url)
        if (path.includes('/claims/mine')) return reply({ items: [pending], total: 1, page: 1 })
        if (path.includes('/claim-evidence')) return reply({ id: 'ev-9', mediaType: 'application/pdf', sizeBytes: 3 })
        if (path.includes('/claims/c1/evidence')) {
            supplementBodies.push(JSON.parse(String(init?.body)) as Record<string, unknown>)
            return reply(pending)
        }
        return reply(pending)
    })
    configureForTest({ fetch: send })
    const router = createRouter({ history: createMemoryHistory(), routes: [
        { path: '/claim/status', component: ClaimStatusView }, { path: '/claim', component: { template: '<div />' } },
    ] })
    await router.push('/claim/status')
    const wrapper = mount(ClaimStatusView, { global: { plugins: [router] } })
    await flushPromises()
    await wrapper.get('article button').trigger('click')
    await flushPromises()
    const input = wrapper.get('input[type="file"]')
    expect(input.attributes('multiple')).toBeUndefined()
    const file = new File(['abc'], '03-需求分析报告.pdf', { type: 'application/pdf' })
    Object.defineProperty(input.element, 'files', { value: [file], configurable: true })
    await input.trigger('change')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(supplementBodies).toEqual([{ version: 1, evidenceIds: ['ev-9'] }])
    expect(send.mock.calls.some(([url]) => String(url).endsWith('/claim-evidence'))).toBe(true)
    expect(wrapper.text()).toContain('已提交，请查看最新进度')
})

it('阻止并发提交并区分无权、冲突与审计筛选分页',async()=>{
    const send = vi.fn().mockResolvedValueOnce(reply(null,403)).mockResolvedValueOnce(reply(null,409))
        .mockResolvedValueOnce(reply({items:[]}))
    configureForTest({fetch:send})
    const task = useTask()
    const change = {permission:'data:govern',reason:'核验'} as const
    const submit = ()=>task.run(async()=>{ await grantPermission('1',change) })
    await Promise.all([submit(),submit()])
    expect(send).toHaveBeenCalledTimes(1)
    expect(task.message.value).toContain('403')
    await task.run(async()=>{await revokePermission('1',change)})
    expect(task.message.value).toContain('409')
    await listAuditEvents({traceId:'test',page:2,size:20})
    expect(send.mock.calls[2][0]).toContain('traceId=test&page=2&size=20')
})

it('治理执行固定预览版本，展示影响对象差异和审计号',async()=>{
    const send = vi.fn().mockResolvedValueOnce(reply({items:[{id:'g',status:'pending',version:2}],total:1,page:1}))
        .mockResolvedValueOnce(reply({previewId:'p',version:2,affectedIds:['a']}))
        .mockResolvedValueOnce(reply({auditId:'audit1',affectedIds:['b']}))
    configureForTest({fetch:send})
    const wrapper = mount(GovernanceView,{global})
    await flushPromises()
    await wrapper.get('article button').trigger('click')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    await wrapper.findAll('button').find(b=>b.text().includes('确认执行'))!.trigger('click')
    await flushPromises()
    expect(JSON.parse(send.mock.calls[2][1].body)).toEqual({previewId:'p',version:2})
    expect(wrapper.text()).toContain('有差异')
    expect(wrapper.text()).toContain('audit1')
})

it('三项全部核对后才允许批准',async()=>{
    const claim = {id:'c',status:'pending_review',queueState:'normal',version:3,missingConditions:[],selectedOutputIds:[],evidence:[]}
    configureForTest({fetch:vi.fn().mockResolvedValueOnce(reply({items:[claim],total:1,page:1})).mockResolvedValueOnce(reply(claim))})
    const wrapper = mount(ReviewView,{global})
    await flushPromises()
    await wrapper.get('article button').trigger('click')
    await flushPromises()
    const approve = wrapper.findAll('button').find(b=>b.text().includes('通过'))!
    await wrapper.get('input:not([type])').setValue('通过核验')
    expect(approve.attributes('disabled')).toBeDefined()
    for(const box of wrapper.findAll('[type=checkbox]')) await box.setValue(true)
    expect(approve.attributes('disabled')).toBeUndefined()
})

it('治理预览后修改字段会清空旧预览与执行回执', async () => {
    const send = vi.fn().mockResolvedValueOnce(reply({ items: [{ id: 'g', status: 'pending', version: 2 }], total: 1, page: 1 }))
        .mockResolvedValueOnce(reply({ previewId: 'p', version: 2, affectedIds: ['a'] }))
    configureForTest({ fetch: send })
    const wrapper = mount(GovernanceView, { global })
    await flushPromises()
    await wrapper.get('article button').trigger('click')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('影响预览')
    await wrapper.get('input[aria-label="执行理由"]').setValue('补充依据')
    expect(wrapper.text()).not.toContain('影响预览')
    expect(wrapper.findAll('button').some(button => button.text().includes('确认执行'))).toBe(false)
})

it('治理无数据时只显示一个不矛盾的说明空态', async () => {
    configureForTest({ fetch: vi.fn().mockResolvedValue(reply({ items: [], total: 0, page: 1 })) })
    const wrapper = mount(GovernanceView, { global })
    await flushPromises()
    expect(wrapper.text()).toContain('治理队列为空')
    expect(wrapper.text()).not.toContain('选择一项治理任务')
    expect(wrapper.findAll('.wb-empty-card')).toHaveLength(1)
})

it('工作台外壳精简顶部芯片并保留当前模块与登录态', async () => {
    session.clear()
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [{ path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' } }],
    })
    await router.push('/workbench/claims')
    const wrapper = mount(WorkbenchLayout, { global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } } })
    await flushPromises()
    expect(wrapper.text()).not.toContain('7 个模块')
    expect(wrapper.text()).toContain('我的申请')
    expect(wrapper.text()).toContain('未登录')
    expect(wrapper.findAll('.wb-chip')).toHaveLength(2)
})

it('采集列表显示六态与下游回执', async()=>{
    const items = ['PENDING','RUNNING','SUCCESS','FAILED','RETRYING','STOPPED'].map(status=>({
        id:status,status,downstream:{indexState:'ready',statsState:'processing'},failureReasons:[],
    }))
    configureForTest({fetch:vi.fn().mockResolvedValue(reply({items,total:6,page:1}))})
    const wrapper = mount(CollectionView,{global})
    await flushPromises()
    expect(wrapper.findAll('article')).toHaveLength(6)
    const receipts = wrapper.findAll('.wb-receipt-state').map(node => node.text())
    expect(receipts).toContain('处理中')
    expect(receipts).toContain('就绪')
    expect(receipts).toContain('等待中')
    expect(wrapper.findAll('[role="progressbar"]')).toHaveLength(6)
})

it('采集任务按状态药丸筛选，空结果给出清空条件的入口', async () => {
    const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => reply({ items: [], total: 0, page: 1 }))
    configureForTest({ fetch: send })
    const wrapper = mount(CollectionView, { global })
    await flushPromises()
    expect(wrapper.text()).toContain('还没有采集任务')
    expect(wrapper.find('.work-pager').exists()).toBe(false)
    expect(wrapper.find('.wb-empty-btn').text()).toContain('填写来源编号')

    const running = wrapper.findAll('.wb-status-pill').find(button => button.text().includes('运行中'))!
    await running.trigger('click')
    await flushPromises()
    expect(String(send.mock.calls.at(-1)?.[0])).toContain('status=RUNNING')
    expect(wrapper.text()).toContain('没有「运行中」任务')
    expect(wrapper.find('.work-pager').exists()).toBe(false)

    await wrapper.get('.wb-empty-btn').trigger('click')
    await flushPromises()
    expect(String(send.mock.calls.at(-1)?.[0])).not.toContain('status=RUNNING')
    expect(wrapper.text()).toContain('还没有采集任务')
})

it('权限撤销展示变更摘要并使用深色确认按钮', async () => {
    const wrapper = mount(AccessView, { global })
    expect(wrapper.get('.wb-access-summary').text()).toContain('将授予账号')
    await wrapper.get('input[aria-label="账号编号"]').setValue('9000001')
    expect(wrapper.get('.wb-access-summary').text()).toContain('9000001')
    const revoke = wrapper.findAll('.segmented-item').find(button => button.text().includes('撤销'))!
    await revoke.trigger('click')
    expect(wrapper.get('.wb-access-summary').text()).toContain('将撤销账号')
    expect(wrapper.get('.wb-access-summary').text()).toContain('采集管理')
    expect(wrapper.get('.wb-access-submit .btn').classes()).toContain('btn--action--plate')
    expect(wrapper.get('.wb-access-submit .btn').text()).toContain('确认撤销')
})

it('审计筛选显示已筛选计数、重置禁用态与空结果引导', async () => {
    const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => reply({ items: [], total: 0, page: 1 }))
    configureForTest({ fetch: send })
    const wrapper = mount(AuditView, { global })
    await flushPromises()
    expect(wrapper.text()).toContain('暂无审计事件')
    expect(wrapper.get('.wb-filter-head .wb-btn').attributes('disabled')).toBeDefined()
    await wrapper.get('input[aria-label="对象类型"]').setValue('output')
    expect(wrapper.text()).toContain('已筛选 1 项')
    expect(wrapper.get('.wb-filter-head .wb-btn').attributes('disabled')).toBeUndefined()
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(String(send.mock.calls.at(-1)?.[0])).toContain('objectType=output')
    expect(wrapper.text()).toContain('没有符合条件的审计事件')
    await wrapper.get('.wb-empty-btn').trigger('click')
    await flushPromises()
    expect(String(send.mock.calls.at(-1)?.[0])).not.toContain('objectType=output')
    expect(wrapper.text()).toContain('暂无审计事件')
})

it('审计记录按字段并排对比、高亮差异并保留空值', async () => {
    const row = { id: 'a1', traceId: 'trace-1', actorType: 'admin', actorId: 'u-1', action: 'governance.execute',
        objectType: 'output', objectId: 'out-1', detail: '合并重复成果', beforeValue: { title: '旧标题', year: 2024, mergedInto: null },
        afterValue: { title: '新标题', year: 2024, mergedInto: 'out-2' }, result: 'success', createdAt: '2026-12-25T00:00:00Z' }
    configureForTest({fetch:vi.fn().mockResolvedValue(reply({items:[row],total:1,page:1}))})
    const wrapper = mount(AuditView,{global})
    await flushPromises()
    expect(wrapper.get('.wb-audit-event').classes()).toContain('is-success')
    expect(wrapper.findAll('.wb-diff tbody tr')).toHaveLength(3)
    expect(wrapper.findAll('.wb-diff tr.is-changed')).toHaveLength(2)
    const changed = wrapper.findAll('.wb-diff tr.is-changed').map(tr => tr.text())
    expect(changed.join(' ')).toContain('新标题')
    expect(changed.join(' ')).toContain('out-2')
    expect(wrapper.get('.wb-diff tbody tr:not(.is-changed)').text()).toContain('2024')
})

it('访客进入鉴权模块显示访问门禁且不请求私有接口', async () => {
    session.clear()
    const send = vi.fn()
    configureForTest({ fetch: send })
    const collection = mount(CollectionView, { global })
    await flushPromises()
    expect(send).not.toHaveBeenCalled()
    expect(collection.text()).toContain('登录后使用「采集任务」')
    expect(collection.text()).toContain('账号登录')
    expect(collection.text()).not.toContain('请先登录账号')
    expect(collection.find('form').exists()).toBe(false)
    expect(collection.find('.work-pager').exists()).toBe(false)

    const access = mount(AccessView, { global })
    await flushPromises()
    expect(access.text()).toContain('登录后使用「权限管理」')
    expect(access.find('form').exists()).toBe(false)

    const claim = mount(ClaimStatusView, { global })
    await flushPromises()
    expect(claim.text()).toContain('登录后使用「申请反馈」')
    expect(claim.text()).toContain('学者目录')
    expect(send).not.toHaveBeenCalled()
})

it('登录后按站内 redirect 回到原页面并忽略站外地址', async () => {
    session.clear()
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: LoginView },
            { path: '/register', name: 'register', component: { template: '<div />' } },
            { path: '/workbench/claims', name: 'claims', component: { template: '<div>claims</div>' } },
            { path: '/workbench/admin/collection', name: 'admin-collection', component: { template: '<div />' } },
        ],
    })
    await router.push('/login?redirect=/workbench/claims')
    configureForTest({
        fetch: async () => reply({ accessToken: 'token-new', csrfToken: 'csrf-new' }),
    })
    const wrapper = mount(LoginView, { global: { plugins: [router] } })
    await wrapper.get('#login-username').setValue('tester')
    await wrapper.get('#login-password').setValue('secret')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(router.currentRoute.value.fullPath).toBe('/workbench/claims')
    expect(session.accessToken).toBe('token-new')
    wrapper.unmount()

    session.clear()
    await router.push('/login?redirect=//example.org/phish')
    const blocked = mount(LoginView, { global: { plugins: [router] } })
    await blocked.get('#login-username').setValue('tester')
    await blocked.get('#login-password').setValue('secret')
    await blocked.get('form').trigger('submit')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/login')
    blocked.unmount()
})

it('登录失败只显示一处凭证错误提示，不再误报登录状态失效', async () => {
    session.clear()
    configureForTest({
        fetch: vi.fn(async () => new Response(JSON.stringify({
            code: 40101, message: 'Invalid credentials', details: [], traceId: 'trace-bad-login',
        }), { status: 401 })),
    })
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: LoginView },
            { path: '/register', name: 'register', component: { template: '<div />' } },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div />' } },
        ],
    })
    await router.push('/login')
    const wrapper = mount(LoginView, { global: { plugins: [router] } })
    await wrapper.get('#login-username').setValue('tester')
    await wrapper.get('#login-password').setValue('wrong-password')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(wrapper.text()).toContain('账号或密码不正确，请检查后重试')
    expect(wrapper.text()).not.toContain('登录状态已失效')
    expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
})

it('限流提示读取 Retry-After 并转成中文剩余秒数', async () => {
    configureForTest({
        fetch: vi.fn(async () => new Response(JSON.stringify({
            code: 42901, message: 'Login rate limited', details: [], traceId: 'trace-429',
        }), { status: 429, headers: { 'Retry-After': '42', 'Content-Type': 'application/json' } })),
    })
    const task = useTask()
    await task.run(async () => {
        await request('/api/v1/auth/login', { method: 'POST', body: { username: 'a', password: 'b' }, retried: true })
    }, 'login')
    expect(task.message.value).toBe('登录尝试过于频繁，请在 42 秒后重试')
})

it('零权限账号隐藏管理入口，直达管理模块立即显示无权限且不渲染表单', async () => {
    session.set('token-zero', 'csrf-zero', { accountId: 'zero-1', username: 'zero', permissions: [], scholarId: null })
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: LoginView },
            { path: '/register', name: 'register', component: { template: '<div />' } },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div />' } },
            { path: '/workbench/admin/collection', name: 'admin-collection', component: { template: '<div />' } },
            { path: '/workbench/admin/claims', name: 'admin-claims', component: { template: '<div />' } },
            { path: '/workbench/admin/governance', name: 'admin-governance', component: { template: '<div />' } },
            { path: '/workbench/admin/audit', name: 'admin-audit', component: { template: '<div />' } },
            { path: '/workbench/admin/access', name: 'admin-access', component: { template: '<div />' } },
        ],
    })
    await router.push('/login')
    await router.isReady()
    const login = mount(LoginView, { global: { plugins: [router] } })
    expect(login.text()).toContain('账号概览')
    expect(login.findAll('a.access-tile')).toHaveLength(1)
    expect(login.get('a.access-tile').text()).toContain('我的申请')
    expect(login.get('a.access-tile').text()).not.toContain('管理工作台')
    login.unmount()

    const send = vi.fn(async () => reply({}))
    configureForTest({ fetch: send })
    await router.push('/workbench/admin/audit')
    const layout = mount(WorkbenchLayout, {
        global: { plugins: [router], stubs: { RouterLink: RouterLinkStub, RouterView: true } },
    })
    expect(layout.get('.subnav').text()).toContain('我的申请')
    expect(layout.get('.subnav').text()).not.toContain('采集任务')
    expect(layout.get('.subnav').text()).not.toContain('审计记录')
    layout.unmount()

    const access = mount(AccessView, { global })
    await flushPromises()
    expect(access.text()).toContain('当前账号无权访问「权限管理」')
    expect(access.find('form').exists()).toBe(false)
    const audit = mount(AuditView, { global })
    await flushPromises()
    expect(audit.text()).toContain('当前账号无权访问「审计记录」')
    expect(audit.find('form').exists()).toBe(false)
    expect(send).not.toHaveBeenCalled()
})
