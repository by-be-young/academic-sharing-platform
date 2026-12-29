import { RouterLinkStub, flushPromises, mount } from '@vue/test-utils'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { configureForTest, resetForTest, session, type SessionIdentity } from '@/api/client'
import {
    ADMIN_MODULE_PERMISSION,
    firstAdminPath,
    hasAnyAdminPermission,
    hasPermission,
} from '@/api/permissions'
import WorkPanel from '@/components/WorkPanel.vue'
import WorkbenchLayout from '@/layouts/WorkbenchLayout.vue'
import AccessView from '@/views/AccessView.vue'
import AuditView from '@/views/AuditView.vue'
import ClaimStatusView from '@/views/ClaimStatusView.vue'
import CollectionView from '@/views/CollectionView.vue'
import GovernanceView from '@/views/GovernanceView.vue'
import ReviewView from '@/views/ReviewView.vue'

function envelope(data: unknown, status = 200, headers: Record<string, string> = {}) {
    const body = status >= 200 && status < 300
        ? { code: 0, message: 'ok', data, traceId: 'trace-attack-wb' }
        : { code: status * 100 + 1, message: '失败', data: null, traceId: 'trace-attack-wb' }
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json', ...headers },
    })
}

function identity(permissions: string[] | null): SessionIdentity {
    return {
        accountId: 'acc-1',
        username: 'tester',
        permissions: permissions as string[],
        scholarId: null,
    }
}

function signIn(permissions: string[] | null): void {
    session.set('token-1', 'csrf-1', identity(permissions))
}

async function mountLayout(initial: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: { template: '<div>login</div>' } },
            { path: '/archive/scholars', name: 'scholars', component: { template: '<div>scholars</div>' } },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' } },
            { path: '/workbench/profile', name: 'profile-manage', component: { template: '<div>profile</div>' } },
            { path: '/workbench/admin/collection', name: 'admin-collection', component: { template: '<div>collection</div>' } },
            { path: '/workbench/admin/claims', name: 'admin-claims', component: { template: '<div>admin-claims</div>' } },
            { path: '/workbench/admin/governance', name: 'admin-governance', component: { template: '<div>governance</div>' } },
            { path: '/workbench/admin/audit', name: 'admin-audit', component: { template: '<div>audit</div>' } },
            { path: '/workbench/admin/access', name: 'admin-access', component: { template: '<div>access</div>' } },
        ],
    })
    await router.push(initial)
    await router.isReady()
    const wrapper = mount(WorkbenchLayout, {
        global: { plugins: [router], stubs: { RouterLink: RouterLinkStub, RouterView: true } },
    })
    await flushPromises()
    return { wrapper, router }
}

async function mountWithRouter(component: object, initial = '/workbench/claims') {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: { template: '<div>login</div>' } },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' } },
        ],
    })
    await router.push(initial)
    await router.isReady()
    const wrapper = mount(component as never, { global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } } })
    await flushPromises()
    return wrapper
}

beforeEach(() => signIn(['collection:manage', 'claim:review', 'data:govern', 'permission:configure']))
afterEach(() => resetForTest())

describe('权限工具函数攻击性与边界用例', () => {
    it('缺少身份、permissions 缺失/null/非数组或未知权限码时一律返回无权限', () => {
        session.clear()
        expect(hasPermission('collection:manage')).toBe(false)
        expect(hasAnyAdminPermission()).toBe(false)
        expect(firstAdminPath()).toBeNull()

        session.set('t', 'c', { accountId: '1', username: 'u', permissions: undefined as unknown as string[], scholarId: null })
        expect(hasPermission('collection:manage')).toBe(false)
        session.set('t', 'c', { accountId: '1', username: 'u', permissions: null as unknown as string[], scholarId: null })
        expect(hasPermission('collection:manage')).toBe(false)
        session.set('t', 'c', { accountId: '1', username: 'u', permissions: 'collection:manage' as unknown as string[], scholarId: null })
        expect(hasPermission('collection:manage')).toBe(false)
        session.set('t', 'c', identity(['unknown:permission', '', 'COLLECTION:MANAGE']))
        expect(hasPermission('collection:manage')).toBe(false)
        expect(hasAnyAdminPermission()).toBe(false)
        expect(firstAdminPath()).toBeNull()
    })

    it.each([
        [['collection:manage', 'claim:review', 'data:govern', 'permission:configure'], '/workbench/admin/collection'],
        [['claim:review', 'data:govern'], '/workbench/admin/claims'],
        [['data:govern'], '/workbench/admin/governance'],
        [['permission:configure'], '/workbench/admin/access'],
        [['unknown', 'data:govern'], '/workbench/admin/governance'],
        [[], null],
    ])('firstAdminPath 按固定顺序解析权限 %j', (permissions, expected) => {
        signIn(permissions)
        expect(firstAdminPath()).toBe(expected)
        expect(hasAnyAdminPermission()).toBe(expected !== null)
    })

    it('映射表与四类管理模块一一对应，审计与治理共用 data:govern', () => {
        expect(ADMIN_MODULE_PERMISSION).toEqual({
            'admin-collection': 'collection:manage',
            'admin-claims': 'claim:review',
            'admin-governance': 'data:govern',
            'admin-audit': 'data:govern',
            'admin-access': 'permission:configure',
        })
    })
})

describe('工作台导航权限矩阵攻击性用例', () => {
    it('访客只保留个人入口，显示访客说明与带回跳的登录链接', async () => {
        session.clear()
        const { wrapper } = await mountLayout('/workbench/admin/collection')

        expect(wrapper.findAll('.wb-nav-label').map((item) => item.text())).toEqual([
            '我的申请', '门户维护',
        ])
        expect(wrapper.text()).not.toContain('管理模块')
        expect(wrapper.get('.wb-guest').text()).toContain('访客模式')
        expect(wrapper.text()).toContain('未登录')
        const loginLinks = wrapper.findAllComponents(RouterLinkStub)
            .filter((link) => {
                const to = link.props('to') as { name?: string } | string
                return typeof to === 'string' ? to.includes('/login') : to?.name === 'login'
            })
        expect(loginLinks.length).toBeGreaterThan(0)
        expect(loginLinks.some((link) => (link.props('to') as { query?: { redirect?: string } }).query?.redirect === '/workbench/admin/collection')).toBe(true)
        wrapper.unmount()
    })

    it('已登录未绑定学者只保留申请入口，隐藏管理分组与访客条', async () => {
        signIn([])
        const { wrapper } = await mountLayout('/workbench/admin/collection')

        expect(wrapper.findAll('.wb-nav-label').map((item) => item.text())).toEqual(['我的申请'])
        expect(wrapper.text()).not.toContain('管理模块')
        expect(wrapper.find('.wb-guest').exists()).toBe(false)
        expect(wrapper.text()).toContain('已登录')
        expect(wrapper.text()).toContain('账号登录 / 退出')
        wrapper.unmount()
    })

    it.each([
        [[], []],
        [['collection:manage'], ['采集任务']],
        [['claim:review'], ['认领审核']],
        [['data:govern'], ['数据治理', '审计记录']],
        [['permission:configure'], ['权限范围']],
        [['data:govern', 'permission:configure'], ['数据治理', '审计记录', '权限范围']],
        [['collection:manage', 'claim:review', 'data:govern', 'permission:configure'], ['采集任务', '认领审核', '数据治理', '审计记录', '权限范围']],
        [['unknown:perm'], []],
    ])('权限 %j 只展示对应的管理模块', async (permissions, expectedAdmin) => {
        signIn(permissions)
        const { wrapper } = await mountLayout('/workbench/claims')

        expect(wrapper.findAll('.wb-nav-label').map((item) => item.text())).toEqual([
            '我的申请', ...expectedAdmin,
        ])
        expect(wrapper.text().includes('管理模块')).toBe(expectedAdmin.length > 0)
        wrapper.unmount()
    })

    it('permissions 为 null 的畸形身份按零权限处理，不崩溃', async () => {
        signIn(null)
        const { wrapper } = await mountLayout('/workbench/admin/claims')
        expect(wrapper.findAll('.wb-nav-label').map((item) => item.text())).toEqual(['我的申请'])
        wrapper.unmount()
    })

    it('会话清空后立即切换访客模式，隐藏所有管理入口', async () => {
        const { wrapper, router } = await mountLayout('/workbench/claims')
        expect(wrapper.find('.wb-guest').exists()).toBe(false)

        session.clear()
        await flushPromises()
        expect(wrapper.findAll('.wb-nav-label').map(item => item.text())).toEqual(['我的申请', '门户维护'])
        await router.push('/workbench/admin/claims')
        await flushPromises()

        expect(wrapper.find('.wb-guest').exists()).toBe(true)
        expect(wrapper.findAll('.wb-nav-label')).toHaveLength(2)
        expect(wrapper.text()).toContain('未登录')
        wrapper.unmount()
    })

    it('绑定学者可以维护自己的门户，管理权限不替代门户授权', async () => {
        signIn(['data:govern'])
        const { wrapper } = await mountLayout('/workbench/claims')
        expect(wrapper.text()).not.toContain('门户维护')
        session.set('token', 'csrf', { ...identity(['data:govern']), scholarId: '123' })
        await flushPromises()
        expect(wrapper.findAll('.wb-nav-label').map(item => item.text()))
            .toEqual(['我的申请', '门户维护', '数据治理', '审计记录'])
        const link = wrapper.findAllComponents(RouterLinkStub).find(item => item.text().includes('门户维护'))
        expect(link?.props('to')).toEqual({ name: 'profile-manage', query: { scholar: '123' } })
        wrapper.unmount()
    })

    it('当前高亮模块与实际路由名一致，切换路由后标记跟随', async () => {
        const { wrapper, router } = await mountLayout('/workbench/claims')
        expect(wrapper.get('.wb-nav-item.is-active').text()).toContain('我的申请')

        await router.push('/workbench/admin/governance')
        await flushPromises()
        expect(wrapper.get('.wb-nav-item.is-active').text()).toContain('数据治理')
        expect(wrapper.get('.wb-nav-item.is-active').attributes('aria-current')).toBe('page')
        wrapper.unmount()
    })
})

describe('工作台模块门禁与写入边界用例', () => {
    it('零权限直达采集、治理、审计、权限、审核页均不发请求、不渲染表单', async () => {
        signIn([])
        const send = vi.fn(async () => envelope({ items: [], total: 0, page: 1 }))
        configureForTest({ fetch: send })

        const collection = await mountWithRouter(CollectionView)
        expect(collection.text()).toContain('当前账号无权访问「采集任务」')
        expect(collection.text()).toContain('collection:manage')
        expect(collection.find('form').exists()).toBe(false)
        expect(collection.find('.wb-toolbar').exists()).toBe(false)
        expect(collection.find('.work-pager').exists()).toBe(false)
        collection.unmount()

        const governance = await mountWithRouter(GovernanceView)
        expect(governance.text()).toContain('当前账号无权访问「数据治理」')
        expect(governance.text()).toContain('data:govern')
        expect(governance.find('form').exists()).toBe(false)
        expect(governance.find('article').exists()).toBe(false)
        governance.unmount()

        const audit = await mountWithRouter(AuditView)
        expect(audit.text()).toContain('当前账号无权访问「审计记录」')
        expect(audit.find('form').exists()).toBe(false)
        expect(audit.find('.wb-filter-head').exists()).toBe(false)
        audit.unmount()

        const access = await mountWithRouter(AccessView)
        expect(access.text()).toContain('当前账号无权访问「权限管理」')
        expect(access.find('form').exists()).toBe(false)
        access.unmount()

        const review = await mountWithRouter(ReviewView)
        expect(review.text()).toContain('当前账号无权访问「认领审核」')
        expect(review.text()).toContain('claim:review')
        expect(review.find('form').exists()).toBe(false)
        review.unmount()

        expect(send).not.toHaveBeenCalled()
    })

    it('仅有认领审核权限的账号可读审核队列，但打开采集与权限页仍被本地拦截', async () => {
        signIn(['claim:review'])
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope({ items: [], total: 0, page: 1 }))
        configureForTest({ fetch: send })

        const review = await mountWithRouter(ReviewView)
        expect(review.text()).not.toContain('当前账号无权访问')
        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0]?.[0])).toContain('/claims')

        const collection = await mountWithRouter(CollectionView)
        expect(collection.text()).toContain('当前账号无权访问「采集任务」')
        const access = await mountWithRouter(AccessView)
        expect(access.text()).toContain('当前账号无权访问「权限管理」')
        expect(send).toHaveBeenCalledTimes(1)
    })

    it('已登录普通用户仍可进入我的申请页并请求个人申请，不误判为无权限', async () => {
        signIn([])
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope({ items: [], total: 0, page: 1 }))
        configureForTest({ fetch: send })

        const status = await mountWithRouter(ClaimStatusView, '/workbench/claims')

        expect(status.text()).not.toContain('当前账号无权访问')
        expect(status.text()).not.toContain('登录后使用')
        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0]?.[0])).toContain('/claims/mine')
        status.unmount()
    })

    it.each([
        ['采集', CollectionView, '采集任务', '/collection/tasks'],
        ['治理', GovernanceView, '数据治理', '/governance'],
        ['审计', AuditView, '审计记录', '/audit'],
    ])('界面有权限但后端返回 403 时，%s页立即切为无权限门禁并隐藏内容', async (_label, component, title, pathPart) => {
        signIn(['collection:manage', 'claim:review', 'data:govern', 'permission:configure'])
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope(null, 403))
        configureForTest({ fetch: send })

        const wrapper = await mountWithRouter(component)
        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0]?.[0])).toContain(pathPart)
        expect(wrapper.text()).toContain(`当前账号无权访问「${title}」`)
        expect(wrapper.find('form').exists()).toBe(false)
        expect(wrapper.find('.wb-msg').exists()).toBe(false)
        expect(wrapper.find('article').exists()).toBe(false)
        wrapper.unmount()
    })

    it('权限页提交空账号或空理由时本地拦截，不发请求并保持表单可用', async () => {
        signIn(['permission:configure'])
        const send = vi.fn(async () => envelope(null))
        configureForTest({ fetch: send })
        const wrapper = await mountWithRouter(AccessView)

        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).not.toHaveBeenCalled()
        expect(wrapper.text()).toContain('请填写账号编号与变更理由')

        await wrapper.get('input[aria-label="账号编号"]').setValue('  ')
        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).not.toHaveBeenCalled()

        await wrapper.get('input[aria-label="账号编号"]').setValue('9001')
        await wrapper.get('input[aria-label="变更理由"]').setValue('   ')
        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).not.toHaveBeenCalled()
        expect(wrapper.find('form').exists()).toBe(true)
        wrapper.unmount()
    })

    it('权限页提交遇到后端 403 后立即切换为无权限门禁并移除表单与回执区', async () => {
        signIn(['permission:configure'])
        const send = vi.fn(async () => envelope(null, 403))
        configureForTest({ fetch: send })
        const wrapper = await mountWithRouter(AccessView)

        await wrapper.get('input[aria-label="账号编号"]').setValue('9001')
        await wrapper.get('input[aria-label="变更理由"]').setValue('核验权限')
        await wrapper.get('form').trigger('submit')
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.text()).toContain('当前账号无权访问「权限管理」')
        expect(wrapper.find('form').exists()).toBe(false)
        expect(wrapper.find('.wb-access-receipt').exists()).toBe(false)
        expect(wrapper.find('.wb-msg').exists()).toBe(false)
        wrapper.unmount()
    })

    it('权限页 429 限流保留表单并显示剩余秒数，不误切无权限', async () => {
        signIn(['permission:configure'])
        const send = vi.fn(async () => envelope(null, 429, { 'Retry-After': '30' }))
        configureForTest({ fetch: send })
        const wrapper = await mountWithRouter(AccessView)

        await wrapper.get('input[aria-label="账号编号"]').setValue('9001')
        await wrapper.get('input[aria-label="变更理由"]').setValue('核验权限')
        await wrapper.get('form').trigger('submit')
        await flushPromises()

        expect(wrapper.find('form').exists()).toBe(true)
        expect(wrapper.get('.wb-msg').text()).toContain('操作过于频繁，请在 30 秒后重试')
        expect(wrapper.text()).not.toContain('当前账号无权访问')
        wrapper.unmount()
    })

    it('权限页提交进行中重复点击只发送一次请求，完成后按回执展示并清空理由', async () => {
        signIn(['permission:configure'])
        let resolveFetch: ((response: Response) => void) | undefined
        const send = vi.fn(() => new Promise<Response>((resolve) => { resolveFetch = resolve }))
        configureForTest({ fetch: send as unknown as typeof fetch })
        const wrapper = await mountWithRouter(AccessView)

        await wrapper.get('input[aria-label="账号编号"]').setValue('9001')
        await wrapper.get('input[aria-label="变更理由"]').setValue('核验权限')
        const first = wrapper.get('form').trigger('submit')
        const second = wrapper.get('form').trigger('submit')
        await vi.waitFor(() => expect(resolveFetch).toBeTypeOf('function'))
        resolveFetch!(envelope({ accountId: '9001', permission: 'collection:manage', granted: true, traceId: 't' }))
        await Promise.all([first, second])
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.get('.wb-access-receipt').text()).toContain('9001')
        expect(wrapper.get('.wb-access-receipt').text()).toContain('已授予')
        expect((wrapper.get('input[aria-label="变更理由"]').element as HTMLInputElement).value).toBe('')
        wrapper.unmount()
    })

    it('权限页特殊字符账号与超长理由原样提交，回执文本转义不注入 HTML', async () => {
        signIn(['permission:configure'])
        const nasty = '<img src=x onerror=alert(1)>'
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope({ accountId: nasty, permission: 'claim:review', granted: false }))
        configureForTest({ fetch: send })
        const wrapper = await mountWithRouter(AccessView)

        await wrapper.get('input[aria-label="账号编号"]').setValue(nasty)
        await wrapper.get('input[aria-label="变更理由"]').setValue('r'.repeat(5000))
        await wrapper.get('form').trigger('submit')
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        const body = JSON.parse(String(send.mock.calls[0]?.[1]?.body)) as { reason: string }
        expect(body.reason).toHaveLength(5000)
        expect(wrapper.find('.wb-access-receipt img').exists()).toBe(false)
        expect(wrapper.get('.wb-access-receipt').text()).toContain(nasty)
        wrapper.unmount()
    })

    it('审核队列界面有权限但接口 403 时显示无权限门禁与特定提示', async () => {
        signIn(['claim:review'])
        const send = vi.fn(async () => envelope(null, 403))
        configureForTest({ fetch: send })
        const wrapper = await mountWithRouter(ReviewView)

        expect(wrapper.text()).toContain('当前账号无权访问「认领审核」')
        expect(wrapper.text()).toContain('claim:review')
        expect(wrapper.find('form').exists()).toBe(false)
        wrapper.unmount()
    })

    it('WorkPanel 门禁优先级：访客优先于无权限，且两者都不渲染工具栏、消息与插槽', async () => {
        const router = createRouter({
            history: createMemoryHistory(),
            routes: [{ path: '/workbench/admin/collection', name: 'claim-status', component: { template: '<div />' } }],
        })
        await router.push('/workbench/admin/collection')
        await router.isReady()
        const baseProps = { title: '采集任务', message: '不应展示的消息', failed: true, busy: true }

        const guest = mount(WorkPanel, {
            props: { ...baseProps, admin: true, guest: true, forbidden: true },
            slots: { default: '<form id="hidden-form">x</form>', toolbar: '<div id="hidden-toolbar">t</div>' },
            global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } },
        })
        expect(guest.text()).toContain('登录后使用「采集任务」')
        expect(guest.text()).not.toContain('当前账号无权访问')
        expect(guest.find('#hidden-form').exists()).toBe(false)
        expect(guest.find('#hidden-toolbar').exists()).toBe(false)
        expect(guest.find('.wb-msg').exists()).toBe(false)
        expect(guest.find('.wb-busy').exists()).toBe(false)
        guest.unmount()

        const forbidden = mount(WorkPanel, {
            props: { ...baseProps, admin: true, forbidden: true, forbiddenText: '缺少采集权限' },
            slots: { default: '<form id="hidden-form">x</form>', toolbar: '<div id="hidden-toolbar">t</div>' },
            global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } },
        })
        expect(forbidden.text()).toContain('当前账号无权访问「采集任务」')
        expect(forbidden.text()).toContain('缺少采集权限')
        expect(forbidden.find('#hidden-form').exists()).toBe(false)
        expect(forbidden.find('#hidden-toolbar').exists()).toBe(false)
        expect(forbidden.find('.wb-msg').exists()).toBe(false)
        forbidden.unmount()

        const normal = mount(WorkPanel, {
            props: { ...baseProps, admin: true },
            slots: { default: '<form id="shown-form">x</form>', toolbar: '<div id="shown-toolbar">t</div>' },
            global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } },
        })
        expect(normal.find('#shown-form').exists()).toBe(true)
        expect(normal.find('#shown-toolbar').exists()).toBe(true)
        expect(normal.get('.wb-msg').text()).toContain('不应展示的消息')
        expect(normal.get('.wb-msg').classes()).toContain('is-error')
        expect(normal.find('.wb-busy').exists()).toBe(true)
        expect(normal.get('fieldset').attributes('disabled')).toBeDefined()
        normal.unmount()
    })

    it('WorkPanel 分页在边界页正确禁用上一页/下一页，无数据时不渲染分页', async () => {
        const router = createRouter({
            history: createMemoryHistory(),
            routes: [{ path: '/workbench/claims', name: 'claim-status', component: { template: '<div />' } }],
        })
        await router.push('/workbench/claims')
        await router.isReady()
        const mountPanel = (page?: number, total?: number) => mount(WorkPanel, {
            props: { title: '采集任务', message: '', failed: false, busy: false, page, total },
            global: { plugins: [router], stubs: { RouterLink: RouterLinkStub } },
        })

        const empty = mountPanel(1, 0)
        expect(empty.find('.work-pager').exists()).toBe(false)
        empty.unmount()

        const noPage = mountPanel(undefined, 30)
        expect(noPage.find('.work-pager').exists()).toBe(false)
        noPage.unmount()

        const first = mountPanel(1, 20)
        const buttons = first.findAll('.wb-pager-btn')
        expect(buttons[0]!.attributes('disabled')).toBeUndefined()
        expect(buttons[1]!.attributes('disabled')).toBeDefined()
        expect(buttons[2]!.attributes('disabled')).toBeDefined()
        first.unmount()

        const middle = mountPanel(2, 41)
        const middleButtons = middle.findAll('.wb-pager-btn')
        expect(middleButtons[1]!.attributes('disabled')).toBeUndefined()
        expect(middleButtons[2]!.attributes('disabled')).toBeUndefined()
        await middleButtons[2]!.trigger('click')
        expect(middle.emitted('load')?.[0]).toEqual([3])
        middle.unmount()
    })
})