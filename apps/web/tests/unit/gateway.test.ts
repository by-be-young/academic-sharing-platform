import { describe, expect, it, vi } from 'vitest'
import { createGatewayClient } from '../../src/api/gateway'

const identity = { accountId: '7', username: 'fixture', permissions: [], scholarId: '1' }
const session = (mark: string) => ({ accessToken: 'access-' + mark, csrfToken: 'csrf-' + mark, expiresIn: 900, identity })
const success = (data: unknown) => Response.json({ code: 0, message: 'ok', traceId: 'trace-ok', data },
    { headers: { 'X-Trace-Id': 'trace-ok' } })
const failure = (status: number, code = status * 100 + 1) =>
    Response.json({ code, message: 'request failed', details: [], traceId: 'trace-failure' }, { status })

describe('网关客户端', () => {
    it('按契约将多选发送为同名重复参数', async () => {
        const response = { items: [], total: 0, page: 1, size: 20, nextCursor: null, effectiveSort: 'relevance', facets: {} }
        const fetcher = vi.fn<typeof fetch>().mockResolvedValue(success(response))
        const gateway = createGatewayClient('/gateway/', fetcher)
        expect((await gateway.searchOutputs({ q: '资料', type: ['paper', 'patent'], field: ['0812', '08'],
            yearFrom: 2024, yearTo: 2025 })).data).toEqual(response)
        const [target, config] = fetcher.mock.calls[0]!
        const url = new URL(String(target), 'http://fixture.invalid')
        expect(url.pathname).toBe('/gateway/api/v1/search/outputs')
        expect(url.searchParams.getAll('type')).toEqual(['paper', 'patent'])
        expect(url.searchParams.getAll('field')).toEqual(['0812', '08'])
        expect(url.searchParams.get('yearTo')).toBe('2025')
        expect(config?.credentials).toBe('include')
    })

    it.each([403, 409])('保留 HTTP %s 的业务码与追踪 ID，原样交给页面处理', async (status) => {
        const fetcher = vi.fn<typeof fetch>().mockResolvedValue(failure(status))
        const gateway = createGatewayClient('', fetcher)
        await expect(gateway.getScholarPortal('1')).rejects.toMatchObject({
            status, code: status * 100 + 1, traceId: 'trace-failure',
        })
        expect(fetcher).toHaveBeenCalledTimes(1)
    })

    it('对已登录会话的并发 401 只刷新一次，重发原 URL 并更新 CSRF', async () => {
        const calls = [] as { path: string; auth: string | null; csrf: string | null }[]
        let finishRefresh: (response: Response) => void = () => { throw new Error('未建立刷新') }
        const fetcher = vi.fn<typeof fetch>().mockImplementation(async (target, options) => {
            const path = String(target)
            const headers = new Headers(options?.headers)
            const auth = headers.get('Authorization')
            calls.push({ path, auth, csrf: headers.get('X-CSRF-Token') })
            if (path.endsWith('/login')) return success(session('old'))
            if (path.endsWith('/refresh')) return new Promise<Response>((resolve) => { finishRefresh = resolve })
            if (path.endsWith('/logout')) return success({ revoked: true })
            return auth === 'Bearer access-new' ? success({ items: [] }) : failure(401)
        })
        const gateway = createGatewayClient('', fetcher)
        await gateway.signIn('fixture', 'synthetic-password')
        const first = gateway.searchOutputs({ q: '原检索', type: ['paper', 'award'], page: 3 })
        const second = gateway.getScholarPortal('1')
        await vi.waitFor(() => expect(calls.filter(({ path }) => path.endsWith('/refresh'))).toHaveLength(1))
        finishRefresh(success(session('new')))
        await Promise.all([first, second])
        const searchCalls = calls.filter(({ path }) => path.includes('/search/outputs'))
        expect(searchCalls[0]?.path).toBe(searchCalls[1]?.path)
        expect(searchCalls[1]?.auth).toBe('Bearer access-new')
        expect(calls.find(({ path }) => path.endsWith('/refresh'))?.csrf).toBe('csrf-old')
        await gateway.signOut()
        expect(calls.find(({ path }) => path.endsWith('/logout'))?.csrf).toBe('csrf-new')
        expect(gateway.identity.value).toBeNull()
    })

    it('访客权限不足时不会尝试刷新 Cookie', async () => {
        const fetcher = vi.fn<typeof fetch>().mockResolvedValue(failure(401))
        const gateway = createGatewayClient('', fetcher)
        await expect(gateway.getPortalCompleteness('1')).rejects.toMatchObject({ status: 401 })
        expect(fetcher).toHaveBeenCalledTimes(1)
    })

    it('刷新被拒时让同一会话的所有失败请求返回登录状态', async () => {
        let finishLate: (response: Response) => void = () => { throw new Error('未发出第二条请求') }
        const fetcher = vi.fn<typeof fetch>().mockImplementation(async (target) => {
            const path = String(target)
            if (path.endsWith('/login')) return success(session('old'))
            if (path.endsWith('/refresh')) return failure(403)
            if (path.endsWith('/scholars/2')) return new Promise<Response>((resolve) => { finishLate = resolve })
            return failure(401)
        })
        const gateway = createGatewayClient('', fetcher)
        await gateway.signIn('fixture', 'synthetic-password')
        const late = gateway.getScholarPortal('2')
        const expired = { status: 401, code: 40101, traceId: 'trace-failure' }
        await expect(gateway.getScholarPortal('1')).rejects.toMatchObject(expired)
        finishLate(failure(401))
        await expect(late).rejects.toMatchObject(expired)
        expect(fetcher.mock.calls.filter(([target]) => String(target).endsWith('/refresh'))).toHaveLength(1)
        expect(gateway.identity.value).toBeNull()
    })

    it('退出进行期间，受保护请求不能重新刷新会话', async () => {
        let finishLogout: (response: Response) => void = () => { throw new Error('未发出退出请求') }
        const fetcher = vi.fn<typeof fetch>().mockImplementation(async (target) => {
            const path = String(target)
            if (path.endsWith('/login')) return success(session('old'))
            if (path.endsWith('/logout')) return new Promise<Response>((resolve) => { finishLogout = resolve })
            return failure(401)
        })
        const gateway = createGatewayClient('', fetcher)
        await gateway.signIn('fixture', 'synthetic-password')
        const logout = gateway.signOut()
        await vi.waitFor(() => expect(fetcher.mock.calls.some(([target]) => String(target).endsWith('/logout'))).toBe(true))
        await expect(gateway.getScholarPortal('2')).rejects.toMatchObject({ status: 401 })
        expect(fetcher.mock.calls.some(([target]) => String(target).endsWith('/refresh'))).toBe(false)
        const request = fetcher.mock.calls.find(([target]) => String(target).endsWith('/scholars/2'))
        expect(new Headers(request?.[1]?.headers).has('Authorization')).toBe(false)
        finishLogout(success({ revoked: true }))
        await logout
        expect(gateway.identity.value).toBeNull()
    })

    it('退出临时失败后保留 CSRF，再次请求直到网关确认撤销', async () => {
        const csrf: (string | null)[] = []
        const fetcher = vi.fn<typeof fetch>().mockImplementation(async (target, options) => {
            if (String(target).endsWith('/login')) return success(session('old'))
            csrf.push(new Headers(options?.headers).get('X-CSRF-Token'))
            return csrf.length === 1 ? failure(503) : success({ revoked: true })
        })
        const gateway = createGatewayClient('', fetcher)
        await gateway.signIn('fixture', 'synthetic-password')
        await expect(gateway.signOut()).rejects.toMatchObject({ status: 503 })
        expect(gateway.identity.value).toEqual(identity)
        await gateway.signOut()
        expect(gateway.identity.value).toBeNull()
        expect(csrf).toEqual(['csrf-old', 'csrf-old'])
    })

    it('把代理返回的非 JSON 错误作为失败，保留头部追踪 ID', async () => {
        const gateway = createGatewayClient('', vi.fn<typeof fetch>().mockResolvedValue(
            new Response('<p>Bad gateway</p>', { status: 502, headers: { 'X-Trace-Id': 'proxy-fixture' } }),
        ))
        await expect(gateway.getOutput('101')).rejects.toMatchObject({ status: 502, traceId: 'proxy-fixture' })
    })
})
