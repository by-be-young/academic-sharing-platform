import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { configureForTest, resetForTest, session } from '@/api/client'
import LoginView from '@/views/LoginView.vue'
import RegisterView from '@/views/RegisterView.vue'

/** 构造统一信封响应，可按需附加响应头（如 Retry-After）。 */
function envelope(data: unknown, status = 200, headers: Record<string, string> = {}, message = 'ok') {
    const body = status >= 200 && status < 300
        ? { code: 0, message: 'ok', data, traceId: 'trace-attack' }
        : { code: status * 100 + 1, message, data: null, traceId: 'trace-attack' }
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json', ...headers },
    })
}

function identity(username: string, permissions: string[] = [], scholarId: string | null = null) {
    return { accountId: '9', username, permissions, scholarId }
}

function loginPayload(perms: string[] = [], username = 'attack-user') {
    return {
        accessToken: 'token-attack',
        expiresIn: 900,
        csrfToken: 'csrf-attack',
        identity: identity(username, perms),
    }
}

const created = {
    accessToken: 'token-register-attack',
    expiresIn: 900,
    csrfToken: 'csrf-register-attack',
    identity: identity('new-scholar', []),
}

async function memoryRouter(initial: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/', component: { template: '<div>home</div>' } },
            { path: '/login', name: 'login', component: LoginView },
            { path: '/register', name: 'register', component: RegisterView },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' } },
            { path: '/workbench/admin/collection', name: 'admin-collection', component: { template: '<div>collection</div>' } },
            { path: '/workbench/admin/claims', name: 'admin-claims', component: { template: '<div>admin-claims</div>' } },
            { path: '/workbench/admin/governance', name: 'admin-governance', component: { template: '<div>governance</div>' } },
            { path: '/workbench/admin/access', name: 'admin-access', component: { template: '<div>access</div>' } },
        ],
    })
    await router.push(initial)
    return router
}

async function mountLogin(initial = '/login') {
    const router = await memoryRouter(initial)
    const wrapper = mount(LoginView, { global: { plugins: [router] } })
    return { wrapper, router }
}

async function submitLogin(wrapper: ReturnType<typeof mount>, username: string, password: string) {
    await wrapper.get('#login-username').setValue(username)
    await wrapper.get('#login-password').setValue(password)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
}

async function mountRegister(initial = '/register') {
    const router = await memoryRouter(initial)
    const wrapper = mount(RegisterView, { global: { plugins: [router] } })
    return { wrapper, router }
}

async function fillRegister(
    wrapper: ReturnType<typeof mount>,
    username: string,
    password: string,
    confirm = password,
) {
    await wrapper.get('#register-username').setValue(username)
    await wrapper.get('#register-password').setValue(password)
    await wrapper.get('#register-confirm').setValue(confirm)
    await wrapper.get('form').trigger('submit')
    await flushPromises()
}

afterEach(() => {
    resetForTest()
    session.clear()
    document.body.innerHTML = ''
})

describe('登录页攻击性与边界用例', () => {
    it('空账号、空密码或仅空白账号不发请求，只显示一处提示', async () => {
        const send = vi.fn(async () => envelope(loginPayload()))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).not.toHaveBeenCalled()
        expect(wrapper.text()).toContain('请输入账号和密码')
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)

        await wrapper.get('#login-username').setValue('    ')
        await wrapper.get('#login-password').setValue('some-password')
        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).not.toHaveBeenCalled()
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        wrapper.unmount()
    })

    it('超长账号、注入式密码按原样提交，服务端拒绝后不注入 HTML', async () => {
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope(null, 400, {}, 'bad credentials'))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()
        const longUser = 'u'.repeat(2000)
        const nasty = `<img src=x onerror="alert(1)">' OR 1=1 --\n\u0000`

        await submitLogin(wrapper, longUser, nasty)

        expect(send).toHaveBeenCalledTimes(1)
        const body = JSON.parse(String(send.mock.calls[0][1]?.body)) as { username: string; password: string }
        expect(body.username).toBe(longUser)
        // 单行输入框会丢弃换行符与控制字符，注入内容其余部分必须原样到达服务端。
        expect(body.password).toContain('<img src=x onerror="alert(1)">')
        expect(body.password).toContain("' OR 1=1 --")
        expect(body.password).not.toContain('\n')
        expect(JSON.stringify(body)).not.toContain('alert(1)<')
        expect(wrapper.text()).toContain('请输入正确的账号和密码')
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect(wrapper.find('img').exists()).toBe(false)
        expect((wrapper.get('#login-password').element as HTMLInputElement).value).toBe('')
        expect((wrapper.get('#login-username').element as HTMLInputElement).value).toBe(longUser)
        wrapper.unmount()
    })

    it('401 凭证错误只请求一次、不尝试刷新会话，并保留账号清空密码', async () => {
        const send = vi.fn(async (_url: RequestInfo | URL) =>
            String(_url).includes('/auth/refresh')
                ? envelope({ accessToken: 'should-not-refresh', csrfToken: 'x' })
                : envelope(null, 401, {}, 'unauthorized'),
        )
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'wrong-user', 'wrong-password')

        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0][0])).toContain('/api/v1/auth/login')
        expect(wrapper.text()).toContain('账号或密码不正确，请检查后重试')
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect((wrapper.get('#login-password').element as HTMLInputElement).value).toBe('')
        expect((wrapper.get('#login-username').element as HTMLInputElement).value).toBe('wrong-user')
        wrapper.unmount()
    })

    it.each([
        [403, '当前账号不可用，请联系管理员'],
        [500, '网关暂时不可用'],
    ])('状态 %s 映射为单处中文错误提示', async (status, expected) => {
        const send = vi.fn(async () => envelope(null, status, {}, '网关暂时不可用'))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'someone', 'password-123456')

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect(wrapper.get('.access-feedback').text()).toContain(expected)
        wrapper.unmount()
    })

    it.each([
        [{ 'Retry-After': '45' }, '登录尝试过于频繁，请在 45 秒后重试'],
        [{ 'Retry-After': ' 12 ' }, '登录尝试过于频繁，请在 12 秒后重试'],
        [{ 'Retry-After': '0' }, '登录尝试过于频繁，请稍后重试'],
        [{ 'Retry-After': '-3' }, '登录尝试过于频繁，请稍后重试'],
        [{ 'Retry-After': 'abc' }, '登录尝试过于频繁，请稍后重试'],
        [{ 'Retry-After': 'Wed, 21 Oct 2026 07:28:00 GMT' }, '登录尝试过于频繁，请稍后重试'],
        [{}, '登录尝试过于频繁，请稍后重试'],
    ])('429 限流头 %j 转为中文剩余秒数或回退文案', async (headers, expected) => {
        const send = vi.fn(async () => envelope(null, 429, headers as Record<string, string>))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'busy-user', 'password-123456')

        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect(wrapper.get('.access-feedback').text()).toContain(expected)
        wrapper.unmount()
    })

    it('429 携带超大 Retry-After 数值时不崩溃', async () => {
        const send = vi.fn(async () => envelope(null, 429, { 'Retry-After': '999999999999999999999999' }))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'busy-user', 'password-123456')

        expect(wrapper.get('.access-feedback').text()).toContain('登录尝试过于频繁，请在')
        expect(wrapper.find('form').exists()).toBe(true)
        wrapper.unmount()
    })

    it.each([
        [[], ['/workbench/claims']],
        [['claim:review'], ['/workbench/claims', '/workbench/admin/claims']],
        [['collection:manage'], ['/workbench/claims', '/workbench/admin/collection']],
        [['data:govern'], ['/workbench/claims', '/workbench/admin/governance']],
        [['permission:configure'], ['/workbench/claims', '/workbench/admin/access']],
        [['unknown:permission'], ['/workbench/claims']],
        [['data:govern', 'claim:review'], ['/workbench/claims', '/workbench/admin/claims']],
        [['collection:manage', 'claim:review'], ['/workbench/claims', '/workbench/admin/collection']],
    ])('登录成功按权限 %j 裁剪工作入口', async (permissions, expectedHrefs) => {
        const payload = loginPayload(permissions)
        const send = vi.fn(async () => envelope(payload))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'admin', 'password-123456')

        expect(session.accessToken).toBe('token-attack')
        expect(session.csrfToken).toBe('csrf-attack')
        expect(session.identity).toEqual(payload.identity)
        expect(wrapper.get('h1').text()).toBe('账号概览')
        expect(wrapper.text()).toContain('登录成功')
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect(wrapper.findAll('.access-tile').map((tile) => tile.attributes('href'))).toEqual(expectedHrefs)
        wrapper.unmount()
    })

    it('登录响应缺少 identity 时按零权限处理且不显示管理入口', async () => {
        const send = vi.fn(async () => envelope({ accessToken: 'token-only', csrfToken: 'csrf-only' }))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'legacy', 'password-123456')

        expect(session.identity).toBeNull()
        expect(wrapper.get('h1').text()).toBe('账号概览')
        expect(wrapper.findAll('.access-tile').map((tile) => tile.attributes('href'))).toEqual(['/workbench/claims'])
        wrapper.unmount()
    })

    it('登录成功后的账号名优先显示身份用户名，而非输入框大小写变体', async () => {
        const send = vi.fn(async () => envelope(loginPayload([], 'server-name')))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await submitLogin(wrapper, 'TypedName', 'password-123456')

        expect(wrapper.get('.access-user').text()).toContain('server-name')
        expect(wrapper.get('.access-user').text()).not.toContain('TypedName')
        wrapper.unmount()
    })

    it('登录请求进行中重复提交只发送一次请求', async () => {
        let resolveFetch: ((response: Response) => void) | undefined
        const send = vi.fn((_url: RequestInfo | URL, _init?: RequestInit) =>
            new Promise<Response>((resolve) => { resolveFetch = resolve }),
        )
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        await wrapper.get('#login-username').setValue('double-user')
        await wrapper.get('#login-password').setValue('password-123456')
        const first = wrapper.get('form').trigger('submit')
        const second = wrapper.get('form').trigger('submit')
        await vi.waitFor(() => expect(resolveFetch).toBeTypeOf('function'))
        resolveFetch!(envelope(loginPayload()))
        await Promise.all([first, second])
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.get('h1').text()).toBe('账号概览')
        wrapper.unmount()
    })

    it('退出登录清空令牌与身份并恢复登录表单', async () => {
        session.set('token-attack', 'csrf-attack', identity('admin', ['collection:manage']))
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope(null))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        expect(wrapper.get('h1').text()).toBe('账号概览')
        const logout = wrapper.findAll('button').find((button) => button.text().includes('退出登录'))
        expect(logout).toBeTruthy()
        await logout!.trigger('click')
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0][0])).toContain('/api/v1/auth/logout')
        expect(session.accessToken).toBeNull()
        expect(session.csrfToken).toBeNull()
        expect(session.identity).toBeNull()
        expect(wrapper.get('h1').text()).toBe('账号登录')
        expect(wrapper.find('form').exists()).toBe(true)
        expect(wrapper.text()).toContain('已退出登录')
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        wrapper.unmount()
    })

    it('退出登录失败时保留登录态且提示错误', async () => {
        session.set('token-attack', 'csrf-attack', identity('admin', ['collection:manage']))
        // 退出接口 500；会话有效，不应误判为会话失效。
        const send = vi.fn(async () => envelope(null, 500, {}, 'logout failed'))
        configureForTest({ fetch: send })
        const { wrapper } = await mountLogin()

        const logout = wrapper.findAll('button').find((button) => button.text().includes('退出登录'))
        await logout!.trigger('click')
        await flushPromises()

        expect(session.accessToken).toBe('token-attack')
        expect(session.identity).not.toBeNull()
        expect(wrapper.get('h1').text()).toBe('账号概览')
        expect(wrapper.get('.access-feedback').text()).toContain('logout failed')
        wrapper.unmount()
    })

    it('redirect 指向站内工作台时登录后跳转，指向外部或登录自身时不跳转', async () => {
        const send = vi.fn(async () => envelope(loginPayload()))
        configureForTest({ fetch: send })
        const { wrapper, router } = await mountLogin('/login?redirect=/workbench/claims')

        await submitLogin(wrapper, 'admin', 'password-123456')

        expect(router.currentRoute.value.path).toBe('/workbench/claims')
        wrapper.unmount()

        for (const target of ['//evil.example', 'https://evil.example', '/login?x=1', '/register']) {
            resetForTest()
            session.clear()
            const nextSend = vi.fn(async () => envelope(loginPayload()))
            configureForTest({ fetch: nextSend })
            const mounted = await mountLogin(`/login?redirect=${encodeURIComponent(target)}`)
            await submitLogin(mounted.wrapper, 'admin', 'password-123456')
            expect(mounted.router.currentRoute.value.path).toBe('/login')
            mounted.wrapper.unmount()
        }
    })
})

describe('注册页攻击性与边界用例', () => {
    it.each([
        ['ab', false],
        ['abc', true],
        ['a'.repeat(64), true],
        ['a'.repeat(65), false],
    ])('账号长度 %#：%s 的提交拦截符合契约', async (username, shouldSend) => {
        const send = vi.fn(async () => envelope(created, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, username, 'register-pass-123')

        expect(send).toHaveBeenCalledTimes(shouldSend ? 1 : 0)
        if (!shouldSend) expect(wrapper.get('.access-feedback').text()).toContain('3～64')
        wrapper.unmount()
    })

    it('账号含空白、中文、斜杠、@、控制字符或 HTML 时全部在本地拦截且无 DOM 注入', async () => {
        const send = vi.fn(async () => envelope(created, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()
        const invalidNames = [
            'a b', '中文账号', 'a/b', 'a@b', '<img src=x onerror=alert(1)>', 'a\tb',
        ]
        for (const name of invalidNames) {
            await fillRegister(wrapper, name, 'register-pass-123')
            expect(send).not.toHaveBeenCalled()
            expect(wrapper.find('img').exists()).toBe(false)
            expect(wrapper.find('.access-feedback').exists()).toBe(true)
        }
        wrapper.unmount()
    })

    it('边界密码按长度与 UTF-8 72 字节双重规则拦截或放行', async () => {
        const cases: Array<{ password: string; shouldSend: boolean }> = [
            { password: 'a'.repeat(11), shouldSend: false },
            { password: 'a'.repeat(12), shouldSend: true },
            { password: 'a'.repeat(72), shouldSend: true },
            { password: 'a'.repeat(73), shouldSend: false },
            { password: '密'.repeat(24), shouldSend: true },
            { password: '密'.repeat(25), shouldSend: false },
            { password: '😀'.repeat(18), shouldSend: true },
            { password: '😀'.repeat(19), shouldSend: false },
        ]
        for (const item of cases) {
            resetForTest()
            session.clear()
            const send = vi.fn(async () => envelope(created, 201))
            configureForTest({ fetch: send })
            const { wrapper } = await mountRegister()
            await fillRegister(wrapper, 'valid-user', item.password)
            expect(send).toHaveBeenCalledTimes(item.shouldSend ? 1 : 0)
            wrapper.unmount()
        }
    })

    it('账号首尾空白被裁剪后提交，确认密码不进入请求体', async () => {
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => envelope(created, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, '  trimmed-user  ', 'register-pass-123', 'register-pass-123')

        expect(send).toHaveBeenCalledTimes(1)
        const body = JSON.parse(String(send.mock.calls[0][1]?.body))
        expect(body).toEqual({ username: 'trimmed-user', password: 'register-pass-123' })
        expect(Object.keys(body)).not.toContain('confirm')
        wrapper.unmount()
    })

    it('确认密码不一致时本地拦截，且在密码相同时不会误报', async () => {
        const send = vi.fn(async () => envelope(created, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'valid-user', 'register-pass-123', 'register-pass-124')
        expect(send).not.toHaveBeenCalled()
        expect(wrapper.get('.access-feedback').text()).toContain('两次输入的密码不一致')

        await wrapper.get('#register-confirm').setValue('register-pass-123')
        await wrapper.get('form').trigger('submit')
        await flushPromises()
        expect(send).toHaveBeenCalledTimes(1)
        wrapper.unmount()
    })

    it.each([
        [400, {}, '账号或密码不符合要求，请按提示修改后重试'],
        [403, {}, '当前未开放自助注册'],
        [409, {}, '该账号已被注册，换一个账号名或直接登录'],
        [429, { 'Retry-After': '12' }, '注册尝试过于频繁，请在 12 秒后重试'],
        [429, {}, '注册尝试过于频繁，请稍后重试'],
        [500, {}, '服务暂时不可用'],
    ])('注册状态 %s 映射单处中文提示', async (status, headers, expected) => {
        const send = vi.fn(async () => envelope(null, status, headers as Record<string, string>, '服务暂时不可用'))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'valid-user', 'register-pass-123')

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.findAll('.access-feedback')).toHaveLength(1)
        expect(wrapper.get('.access-feedback').text()).toContain(expected)
        wrapper.unmount()
    })

    it('注册失败后保留已填写的密码与确认密码，方便修正', async () => {
        const send = vi.fn(async () => envelope(null, 409))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'valid-user', 'register-pass-123')

        expect((wrapper.get('#register-password').element as HTMLInputElement).value).toBe('register-pass-123')
        expect((wrapper.get('#register-confirm').element as HTMLInputElement).value).toBe('register-pass-123')
        expect((wrapper.get('#register-username').element as HTMLInputElement).value).toBe('valid-user')
        wrapper.unmount()
    })

    it('注册成功后自动登录，零权限仅显示我的申请入口', async () => {
        const send = vi.fn(async () => envelope(created, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'new-scholar', 'register-pass-123')

        expect(session.accessToken).toBe('token-register-attack')
        expect(session.identity).toEqual(created.identity)
        expect(wrapper.get('h1').text()).toBe('账号概览')
        expect(wrapper.findAll('.access-tile').map((tile) => tile.attributes('href'))).toEqual(['/workbench/claims'])
        wrapper.unmount()
    })

    it('注册响应意外携带管理权限时按首个可访问模块展示管理工作台', async () => {
        const privileged = {
            ...created,
            identity: identity('new-admin', ['data:govern']),
        }
        const send = vi.fn(async () => envelope(privileged, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'new-admin', 'register-pass-123')

        expect(wrapper.findAll('.access-tile').map((tile) => tile.attributes('href'))).toEqual([
            '/workbench/claims',
            '/workbench/admin/governance',
        ])
        wrapper.unmount()
    })

    it('注册响应缺少 identity 时按零权限展示且不崩溃', async () => {
        const send = vi.fn(async () => envelope({ accessToken: 'token-only', csrfToken: 'csrf-only' }, 201))
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'new-scholar', 'register-pass-123')

        expect(session.identity).toBeNull()
        expect(wrapper.get('h1').text()).toBe('账号概览')
        expect(wrapper.findAll('.access-tile').map((tile) => tile.attributes('href'))).toEqual(['/workbench/claims'])
        wrapper.unmount()
    })

    it('注册请求进行中重复提交只发送一次请求', async () => {
        let resolveFetch: ((response: Response) => void) | undefined
        const send = vi.fn((_url: RequestInfo | URL, _init?: RequestInit) =>
            new Promise<Response>((resolve) => { resolveFetch = resolve }),
        )
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await wrapper.get('#register-username').setValue('double-user')
        await wrapper.get('#register-password').setValue('register-pass-123')
        await wrapper.get('#register-confirm').setValue('register-pass-123')
        const first = wrapper.get('form').trigger('submit')
        const second = wrapper.get('form').trigger('submit')
        await vi.waitFor(() => expect(resolveFetch).toBeTypeOf('function'))
        resolveFetch!(envelope(created, 201))
        await Promise.all([first, second])
        await flushPromises()

        expect(send).toHaveBeenCalledTimes(1)
        expect(wrapper.get('h1').text()).toBe('账号概览')
        wrapper.unmount()
    })

    it('注册页收到异常网络错误时恢复按钮可用并保留表单', async () => {
        const send = vi.fn(async () => { throw new TypeError('Failed to fetch') })
        configureForTest({ fetch: send })
        const { wrapper } = await mountRegister()

        await fillRegister(wrapper, 'valid-user', 'register-pass-123')

        expect(wrapper.find('form').exists()).toBe(true)
        expect(wrapper.find('form button[type="submit"]').attributes('disabled')).toBeUndefined()
        expect(wrapper.find('.access-feedback').exists()).toBe(true)
        wrapper.unmount()
    })
})