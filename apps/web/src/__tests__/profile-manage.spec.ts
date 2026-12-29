import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { configureForTest, resetForTest, session } from '@/api/client'
import ProfileManageView from '@/views/ProfileManageView.vue'

const profile = {
    scholar: { id: '10', name: '示例学者', institutionNames: [], claimState: 'claimed', orcid: null },
    researchFields: ['0812'], outputCounts: null,
    panelStatus: { researchFields: { state: 'ready', dataAsOf: '2026-12-16T00:00:00Z' }, outputCounts: { state: 'unavailable', dataAsOf: null } },
    version: 1797379200000000,
}

type Call = { url: string; init?: RequestInit }
function respond(handler: (call: Call) => { status: number; data?: unknown }): Call[] {
    const calls: Call[] = []
    configureForTest({
        base: '',
        fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
            const call = { url: String(input), init }
            calls.push(call)
            const result = handler(call)
            const body = result.status === 200
                ? { code: 0, message: 'ok', data: result.data, traceId: 'profile-test' }
                : { code: result.status * 100 + 1, message: '测试错误', details: [], traceId: 'profile-test' }
            return new Response(JSON.stringify(body), { status: result.status })
        }) as typeof fetch,
    })
    return calls
}

async function open(path = '/profile/manage?scholar=10') {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: { template: '<div />' } },
            { path: '/profile/manage', name: 'profile-manage', component: ProfileManageView },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div />' } },
            { path: '/scholars/:id', name: 'scholar-detail', component: { template: '<div />' } },
            { path: '/archive/scholars', name: 'scholars', component: { template: '<div />' } },
        ],
    })
    await router.push(path)
    const wrapper = mount(ProfileManageView, { global: { plugins: [router] } })
    await flushPromises()
    return wrapper
}

function reads(call: Call) {
    return { status: 200, data: call.url.endsWith('/completeness') ? { missingItems: [] } : profile }
}

describe('页面 03 门户维护', () => {
    beforeEach(() => {
        session.set('test-token', 'test-csrf', { accountId: '1', username: 'owner', scholarId: '10', permissions: [] })
    })
    afterEach(resetForTest)

    it('按当前版本与幂等键提交，后续可见性提交使用新版本', async () => {
        const calls = respond(call => call.init?.method === 'GET' ? reads(call)
            : { status: 200, data: { id: '10', version: profile.version + 1 } })
        const wrapper = await open()
        expect(wrapper.text()).toContain('当前维护清单为空')
        await wrapper.get('#profile-name').setValue('更新姓名')
        await wrapper.findAll('form')[0].trigger('submit')
        await flushPromises()
        const patch = calls.find(call => call.init?.method === 'PATCH')!
        expect(JSON.parse(String(patch.init?.body))).toEqual({ version: profile.version, name: '更新姓名', orcid: null, researchFields: ['0812'] })
        expect(new Headers(patch.init?.headers).get('Idempotency-Key')).toBeTruthy()
        expect(wrapper.text()).toContain('已保存')
        await wrapper.get('#portal-visibility').setValue('restricted')
        await wrapper.findAll('form')[1].trigger('submit')
        await flushPromises()
        const put = calls.find(call => call.init?.method === 'PUT')!
        expect(JSON.parse(String(put.init?.body))).toEqual({ version: profile.version + 1, portalInformation: 'restricted', claimEvidence: 'authorized_only' })
        wrapper.unmount()
    })

    it('409 保留输入并阻止旧版本继续提交', async () => {
        respond(call => call.init?.method === 'GET' ? reads(call) : { status: 409 })
        const wrapper = await open()
        await wrapper.get('#profile-name').setValue('保留输入')
        await wrapper.findAll('form')[0].trigger('submit')
        await flushPromises()
        expect((wrapper.get('#profile-name').element as HTMLInputElement).value).toBe('保留输入')
        expect(wrapper.text()).toContain('对象版本已变化')
        expect(wrapper.findAll('button[type="submit"]').every(button => button.attributes('disabled') !== undefined)).toBe(true)
        wrapper.unmount()
    })

    it('403 显示维护权限态并停止读取门户内容', async () => {
        const calls = respond(() => ({ status: 403 }))
        const wrapper = await open()
        expect(wrapper.text()).toContain('无权维护此门户')
        expect(wrapper.find('form').exists()).toBe(false)
        expect(calls).toHaveLength(1)
        wrapper.unmount()
    })

    it('冲突后重读使用最新版本，保存后撤权切换为权限态', async () => {
        let version = profile.version
        let writes = 0
        const calls = respond(call => {
            if (call.init?.method === 'GET') {
                return call.url.endsWith('/completeness')
                    ? { status: 200, data: { missingItems: [] } }
                    : { status: 200, data: { ...profile, version } }
            }
            writes++
            if (writes === 1) { version++; return { status: 409 } }
            return { status: 403 }
        })
        const wrapper = await open()
        await wrapper.get('#profile-name').setValue('冲突输入')
        await wrapper.findAll('form')[0].trigger('submit')
        await flushPromises()
        await wrapper.findAll('button').find(button => button.text().includes('重新读取门户'))!.trigger('click')
        await flushPromises()
        expect(wrapper.findAll('button[type="submit"]').every(button => button.attributes('disabled') === undefined)).toBe(true)
        await wrapper.findAll('form')[0].trigger('submit')
        await flushPromises()
        const patches = calls.filter(call => call.init?.method === 'PATCH')
        expect(JSON.parse(String(patches[1].init?.body)).version).toBe(profile.version + 1)
        expect(wrapper.text()).toContain('无权维护此门户')
        expect(wrapper.find('form').exists()).toBe(false)
        wrapper.unmount()
    })

    it('资料面板不可用时保留领域并显示保存后的提示刷新失败', async () => {
        let saved = false
        const calls = respond(call => {
            if (call.init?.method !== 'GET') { saved = true; return { status: 200, data: { id: '10', version: profile.version + 1 } } }
            if (saved && call.url.endsWith('/completeness')) return { status: 503 }
            return call.url.endsWith('/completeness') ? { status: 200, data: { missingItems: [] } }
                : { status: 200, data: { ...profile, researchFields: null } }
        })
        const wrapper = await open()
        expect(wrapper.get('#profile-researchFields').attributes('disabled')).toBeDefined()
        await wrapper.findAll('form')[0].trigger('submit')
        await flushPromises()
        expect(JSON.parse(String(calls.find(call => call.init?.method === 'PATCH')!.init?.body))).not.toHaveProperty('researchFields')
        expect(wrapper.text()).toContain('已保存，完善提示刷新失败')
        wrapper.unmount()
    })

    it('完善度提供可跳转列表，读取失败提供重试入口', async () => {
        respond(call => call.url.endsWith('/completeness') ? { status: 200, data: { missingItems: [
            { kind: 'missingField', field: 'orcid', targetId: '10' },
            { kind: 'missingSource', field: null, targetId: '101' },
        ] } } : { status: 200, data: profile })
        const wrapper = await open()
        expect(wrapper.get('a[href="#profile-orcid"]').text()).toBe('补充ORCID')
        expect(wrapper.get('a[href="/outputs/101"]').text()).toContain('补齐成果来源')
        expect(wrapper.text()).not.toMatch(/排名|评分/)
        wrapper.unmount()

        respond(() => ({ status: 503 }))
        const failed = await open()
        expect(failed.text()).toContain('门户维护暂时不可用')
        expect(failed.text()).toContain('重新读取')
        failed.unmount()
    })

    it('未绑定的管理员和其他学者不能从深链接打开维护表单', async () => {
        const calls = respond(() => ({ status: 200 }))
        for (const scholarId of [null, '11']) {
            session.set('token', 'csrf', { accountId: '1', username: 'admin', scholarId, permissions: ['data:govern'] })
            const page = await open()
            expect(page.text()).toContain('无权维护此门户')
            expect(page.find('form').exists()).toBe(false)
            page.unmount()
        }
        expect(calls).toHaveLength(0)
    })

    it('访客显示登录门禁且不请求接口，已登录未选学者显示选人引导', async () => {
        session.clear()
        const guestCalls = respond(() => ({ status: 503 }))
        const guest = await open('/profile/manage?scholar=10')
        expect(guestCalls).toHaveLength(0)
        expect(guest.text()).toContain('登录后维护学者门户')
        expect(guest.text()).not.toContain('门户维护暂时不可用')
        expect(guest.get('.wb-gate-btn.is-primary').attributes('href')).toContain('/login?redirect=')
        expect(guest.get('.wb-gate-btn.is-primary').attributes('href')).toContain('scholar')
        expect(guest.find('form').exists()).toBe(false)
        guest.unmount()

        session.set('test-token', 'test-csrf', { accountId: '1', username: 'owner', scholarId: '10', permissions: [] })
        const pickCalls = respond(() => ({ status: 503 }))
        const pick = await open('/profile/manage')
        expect(pickCalls).toHaveLength(0)
        expect(pick.text()).toContain('选择要维护的学者门户')
        expect(pick.text()).toContain('去学者目录')
        expect(pick.text()).not.toContain('门户维护暂时不可用')
        expect(pick.find('#wb-pick-query').exists()).toBe(true)
        expect(pick.find('#profile-name').exists()).toBe(false)
        pick.unmount()
    })

    it('选人态按关键词搜索学者并携带 scholar 进入维护', async () => {
        const calls = respond(call => call.url.includes('/search/scholars')
            ? {
                status: 200,
                data: {
                    items: [{ id: '10', name: '示例学者', institutionNames: ['示例大学'], claimState: 'claimed' }],
                    total: 1,
                    page: 1,
                    size: 6,
                    nextCursor: null,
                },
            }
            : { status: 503 })
        const wrapper = await open('/profile/manage')
        expect(calls).toHaveLength(0)
        await wrapper.get('#wb-pick-query').setValue('示例')
        await wrapper.get('form.wb-pick-search').trigger('submit')
        await flushPromises()
        expect(calls).toHaveLength(1)
        expect(decodeURIComponent(calls[0].url)).toContain('/search/scholars?')
        expect(decodeURIComponent(calls[0].url)).toContain('q=示例')
        expect(wrapper.text()).toContain('示例大学')
        expect(wrapper.text()).toContain('已认领')
        expect(wrapper.get('.wb-pick-item').attributes('href')).toContain('scholar=10')
        wrapper.unmount()
    })
})
