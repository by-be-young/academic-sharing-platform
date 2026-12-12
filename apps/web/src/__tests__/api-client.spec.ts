import { afterEach, beforeEach, describe, expect, it } from 'vitest'

import { ApiError, api, configureForTest, resetForTest, session } from '@/api/client'
import type { Envelope } from '@/api/contract'

function json(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function envelope<T>(data: T, traceId = 'trace-test'): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId }
}

const searchData = {
    items: [],
    total: 0,
    page: 1,
    size: 10,
    nextCursor: null,
    effectiveSort: 'relevance' as const,
    facets: { type: [], field: [], year: [], institutionId: [] },
}

describe('统一客户端的契约行为', () => {
    beforeEach(() => {
        localStorage.clear()
        session.clear()
    })
    afterEach(() => resetForTest())

    it('解包统一信封并把 traceId 写入请求头', async () => {
        const calls: Array<{ url: string; headers: Record<string, string> }> = []
        configureForTest({
            trace: () => 'trace-fixed',
            fetch: (async (input: RequestInfo | URL, init?: RequestInit) => {
                calls.push({ url: String(input), headers: (init?.headers ?? {}) as Record<string, string> })
                return json(envelope(searchData))
            }) as typeof fetch,
        })

        const result = await api.searchOutputs({ q: '数据治理', type: ['paper', 'patent'], page: 2 })

        expect(result.total).toBe(0)
        expect(calls).toHaveLength(1)
        expect(calls[0].headers['X-Trace-Id']).toBe('trace-fixed')
        expect(calls[0].url).toContain('type=paper&type=patent')
        expect(calls[0].url).toContain('page=2')
    })

    it('非 2xx 转成带业务码与 traceId 的 ApiError，并识别 403', async () => {
        configureForTest({
            fetch: (async () =>
                json({ code: 40301, message: 'Output access denied', details: [], traceId: 'trace-403' }, 403)) as typeof fetch,
        })

        const error = await api.getOutput('900005').catch((value: unknown) => value)

        expect(error).toBeInstanceOf(ApiError)
        const apiError = error as ApiError
        expect(apiError.status).toBe(403)
        expect(apiError.code).toBe(40301)
        expect(apiError.traceId).toBe('trace-403')
        expect(apiError.isForbidden).toBe(true)
    })

    it('401 时刷新一次并重放，重放请求带新访问令牌', async () => {
        const seen: Array<Record<string, string>> = []
        let call = 0
        configureForTest({
            fetch: (async (_input: RequestInfo | URL, init?: RequestInit) => {
                seen.push((init?.headers ?? {}) as Record<string, string>)
                call += 1
                if (call === 1) {
                    return json({ code: 40101, message: 'expired', details: [], traceId: 'trace-401' }, 401)
                }
                if (call === 2) {
                    return json(envelope({ accessToken: 'token-new', csrfToken: 'csrf-new' }))
                }
                return json(envelope(searchData))
            }) as typeof fetch,
        })
        session.set('token-old', 'csrf-old')

        await api.searchOutputs({ q: '续期', page: 1 })

        expect(call).toBe(3)
        expect(seen[0].Authorization).toBe('Bearer token-old')
        expect(seen[2].Authorization).toBe('Bearer token-new')
        expect(session.accessToken).toBe('token-new')
    })

    it('令牌只驻留内存，不写 localStorage', async () => {
        configureForTest({ fetch: (async () => json(envelope({ accessToken: 'a', csrfToken: 'b' }))) as typeof fetch })
        await api.getRelated('1')

        expect(localStorage.length).toBe(0)
    })
})
