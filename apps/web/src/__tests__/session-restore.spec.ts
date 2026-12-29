import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import {
    configureForTest,
    readCsrfCookie,
    request,
    resetForTest,
    restoreSession,
    session,
    type SessionIdentity,
} from '@/api/client'

const identity: SessionIdentity = { accountId: '1', username: 'sample', permissions: [], scholarId: null }

function json(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function envelope<T>(data: T): { code: 0; message: string; traceId: string; data: T } {
    return { code: 0, message: 'ok', traceId: 'trace-test', data }
}

describe('页面重载后恢复会话', () => {
    beforeEach(() => {
        session.clear()
        localStorage.clear()
        sessionStorage.clear()
        document.cookie = 'csrf_token=; path=/; max-age=0'
    })
    afterEach(() => {
        resetForTest()
        document.cookie = 'csrf_token=; path=/; max-age=0'
    })

    it('读取 csrf_token Cookie 作为 X-CSRF-Token 刷新，并把新访问令牌、CSRF 与身份写回内存', async () => {
        document.cookie = 'csrf_token=cookie-csrf; path=/'
        const seen: Array<{ url: string; init?: RequestInit }> = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
                seen.push({ url: String(input), init })
                return json(envelope({ accessToken: 'token-restored', csrfToken: 'csrf-next', identity }))
            }) as typeof fetch,
        })

        await restoreSession()

        expect(seen).toHaveLength(1)
        expect(seen[0].url).toContain('/api/v1/auth/refresh')
        const headers = seen[0].init?.headers as Record<string, string>
        expect(headers['X-CSRF-Token']).toBe('cookie-csrf')
        expect(headers.Authorization).toBeUndefined()
        expect(seen[0].init?.credentials).toBe('include')
        expect(session.accessToken).toBe('token-restored')
        expect(session.csrfToken).toBe('csrf-next')
        expect(session.identity).toEqual(identity)
        // 访问令牌仍只驻留内存，不写入任何 Web 存储。
        expect(localStorage.length).toBe(0)
        expect(sessionStorage.length).toBe(0)
    })

    it('没有 csrf_token Cookie 时直接跳过，不请求刷新接口', async () => {
        const send = vi.fn(async () => json(envelope({})))
        configureForTest({ fetch: send as unknown as typeof fetch })

        await restoreSession()

        expect(send).not.toHaveBeenCalled()
        expect(session.accessToken).toBeNull()
        expect(readCsrfCookie()).toBeNull()
    })

    it('刷新被拒绝或网络异常时保持未登录且不抛出', async () => {
        document.cookie = 'csrf_token=stale; path=/'
        configureForTest({ fetch: vi.fn(async () => json({ code: 40102, message: 'expired', traceId: 't' }, 401)) as typeof fetch })
        await expect(restoreSession()).resolves.toBeUndefined()
        expect(session.accessToken).toBeNull()

        configureForTest({ fetch: vi.fn(async () => { throw new TypeError('Failed to fetch') }) as typeof fetch })
        await expect(restoreSession()).resolves.toBeUndefined()
        expect(session.accessToken).toBeNull()
    })

    it('同时触发多次恢复只发出一次刷新请求，避免刷新令牌轮换竞争', async () => {
        document.cookie = 'csrf_token=cookie-csrf; path=/'
        let refreshes = 0
        let release!: () => void
        const gate = new Promise<void>((resolve) => { release = resolve })
        configureForTest({
            fetch: vi.fn(async () => {
                refreshes += 1
                await gate
                return json(envelope({ accessToken: 'token-new', csrfToken: 'csrf-new', identity }))
            }) as typeof fetch,
        })

        const first = restoreSession()
        const second = restoreSession()
        release()
        await Promise.all([first, second])

        expect(refreshes).toBe(1)
        expect(session.accessToken).toBe('token-new')
    })

    it('并发 401 共用同一次刷新，重放请求均携带新访问令牌', async () => {
        let refreshes = 0
        let release!: () => void
        const gate = new Promise<void>((resolve) => { release = resolve })
        const seen: Array<{ url: string; headers: Record<string, string> }> = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
                const url = String(input)
                seen.push({ url, headers: (init?.headers ?? {}) as Record<string, string> })
                if (url.includes('/auth/refresh')) {
                    refreshes += 1
                    await gate
                    return json(envelope({ accessToken: 'token-new', csrfToken: 'csrf-new', identity }))
                }
                if ((url.endsWith('/a') || url.endsWith('/b'))
                    && ((init?.headers ?? {}) as Record<string, string>).Authorization === 'Bearer token-old') {
                    return json({ code: 40101, message: 'expired', traceId: 't' }, 401)
                }
                return json(envelope({ ok: true }))
            }) as typeof fetch,
        })
        session.set('token-old', 'csrf-old', identity)

        const first = request<{ ok: boolean }>('/api/v1/a')
        const second = request<{ ok: boolean }>('/api/v1/b')
        await new Promise((resolve) => setTimeout(resolve, 0))
        release()

        await expect(Promise.all([first, second])).resolves.toEqual([{ ok: true }, { ok: true }])
        expect(refreshes).toBe(1)
        const replays = seen.filter((item) => item.url.endsWith('/a') || item.url.endsWith('/b'))
            .filter((item) => item.headers.Authorization !== 'Bearer token-old')
        expect(replays).toHaveLength(2)
        expect(replays.every((item) => item.headers.Authorization === 'Bearer token-new')).toBe(true)
    })
})
