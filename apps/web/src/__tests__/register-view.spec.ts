import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { configureForTest, resetForTest, session } from '@/api/client'
import LoginView from '@/views/LoginView.vue'
import RegisterView from '@/views/RegisterView.vue'

/** 仅替换网关传输，保留真实注册页、会话与错误映射。 */
function reply(data: unknown, status = 200) {
    const body = status >= 200 && status < 300
        ? { code: 0, message: 'ok', data, traceId: 'trace-register' }
        : { code: status * 100 + 1, message: '失败', data: null, traceId: 'trace-register' }
    return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

const created = {
    accessToken: 'token-register',
    expiresIn: 900,
    csrfToken: 'csrf-register',
    identity: { accountId: '2', username: 'new-scholar', permissions: [], scholarId: null },
}

async function memoryRouter(initial: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/login', name: 'login', component: LoginView },
            { path: '/register', name: 'register', component: RegisterView },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' } },
            { path: '/workbench/admin/collection', name: 'admin-collection', component: { template: '<div>admin</div>' } },
        ],
    })
    await router.push(initial)
    return router
}

async function fillAndSubmit(wrapper: ReturnType<typeof mount>, username: string, password: string, confirm = password) {
    await wrapper.get('#register-username').setValue(username)
    await wrapper.get('#register-password').setValue(password)
    await wrapper.get('#register-confirm').setValue(confirm)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
}

afterEach(() => {
    resetForTest()
    session.clear()
})

describe('注册页', () => {
    it('按契约提交账号与密码，201 后自动登录并展示默认零权限说明', async () => {
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => reply(created, 201))
        configureForTest({ fetch: send })
        const router = await memoryRouter('/register')
        const wrapper = mount(RegisterView, { global: { plugins: [router] } })

        await fillAndSubmit(wrapper, 'new-scholar', 'register-pass-123')

        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0][0])).toContain('/api/v1/auth/register')
        expect(send.mock.calls[0][1]?.method).toBe('POST')
        expect(JSON.parse(String(send.mock.calls[0][1]?.body))).toEqual({
            username: 'new-scholar',
            password: 'register-pass-123',
        })
        expect(session.accessToken).toBe('token-register')
        expect(session.csrfToken).toBe('csrf-register')
        expect(wrapper.text()).toContain('注册成功，已自动登录')
        expect(wrapper.text()).toContain('新账号默认没有管理权限')
        expect(wrapper.find('form').exists()).toBe(false)
        expect(wrapper.find('a[href="/workbench/claims"]').exists()).toBe(true)
        wrapper.unmount()
    })

    it('前端按契约拦截不合规账号、短密码、超长字节与不一致确认，不发请求', async () => {
        const send = vi.fn(async () => reply(created, 201))
        configureForTest({ fetch: send })
        const router = await memoryRouter('/register')
        const wrapper = mount(RegisterView, { global: { plugins: [router] } })

        await fillAndSubmit(wrapper, 'ab', 'register-pass-123')
        expect(wrapper.text()).toContain('账号需为 3～64 位字母、数字、下划线、点或连字符')

        await fillAndSubmit(wrapper, 'new-scholar', 'too-short')
        expect(wrapper.text()).toContain('密码至少需要 12 个字符')

        await fillAndSubmit(wrapper, 'new-scholar', '密'.repeat(25))
        expect(wrapper.text()).toContain('密码过长，请控制在 72 字节以内')

        await fillAndSubmit(wrapper, 'new-scholar', 'register-pass-123', 'register-pass-456')
        expect(wrapper.text()).toContain('两次输入的密码不一致')

        expect(send).not.toHaveBeenCalled()
        expect(session.accessToken).toBeNull()
        wrapper.unmount()
    })

    it('用户名为已占用时映射为可读提示，不写会话并保留表单', async () => {
        configureForTest({ fetch: async () => reply(null, 409) })
        const router = await memoryRouter('/register')
        const wrapper = mount(RegisterView, { global: { plugins: [router] } })

        await fillAndSubmit(wrapper, 'sample', 'register-pass-123')

        expect(wrapper.text()).toContain('该账号已被注册')
        expect(session.accessToken).toBeNull()
        expect(wrapper.find('form').exists()).toBe(true)
        expect(wrapper.find('.access-feedback.is-error').exists()).toBe(true)
        wrapper.unmount()
    })

    it('登录页提供注册入口并保留站内回跳，注册成功后按 redirect 返回工作台', async () => {
        const router = await memoryRouter('/login?redirect=/workbench/claims')
        const login = mount(LoginView, { global: { plugins: [router] } })
        const link = login.find('.access-switch a')
        expect(link.text()).toBe('注册账号')
        expect(link.attributes('href')).toBe('/register?redirect=/workbench/claims')
        login.unmount()

        configureForTest({ fetch: async () => reply(created, 201) })
        await router.push('/register?redirect=/workbench/claims')
        const register = mount(RegisterView, { global: { plugins: [router] } })
        await fillAndSubmit(register, 'new-scholar', 'register-pass-123')
        expect(router.currentRoute.value.fullPath).toBe('/workbench/claims')
        register.unmount()
    })

    it('注册页忽略站外与跳回登录自身的 redirect，停留在注册页', async () => {
        configureForTest({ fetch: async () => reply(created, 201) })
        const router = await memoryRouter('/register?redirect=//example.org/phish')
        const wrapper = mount(RegisterView, { global: { plugins: [router] } })
        expect(wrapper.find('.access-switch a').attributes('href')).toBe('/login')
        await fillAndSubmit(wrapper, 'new-scholar', 'register-pass-123')
        expect(router.currentRoute.value.path).toBe('/register')
        expect(session.accessToken).toBe('token-register')
        wrapper.unmount()
    })
})