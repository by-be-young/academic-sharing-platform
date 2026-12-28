import { afterEach, describe, expect, it, vi } from 'vitest'

import { ApiError, api, configureForTest, request, resetForTest, session } from '@/api/client'

function json(body: unknown, status = 200, headers: Record<string, string> = {}) {
    return new Response(JSON.stringify(body), {
        status,
        headers: { 'Content-Type': 'application/json', ...headers },
    })
}

function ok<T>(data: T, status = 200, headers: Record<string, string> = {}) {
    return json({ code: 0, message: 'ok', data, traceId: 'trace-attack-api' }, status, headers)
}

function failure(status: number, message = '失败', headers: Record<string, string> = {}, extra: Record<string, unknown> = {}) {
    return json(
        { code: status * 100 + 1, message, data: null, traceId: 'trace-fail', details: [], ...extra },
        status,
        headers,
    )
}

const identity = {
    accountId: '8',
    username: 'refreshed-user',
    permissions: ['collection:manage'],
    scholarId: 'S008',
}

afterEach(() => {
    resetForTest()
    session.clear()
})

describe('API 客户端攻击性与边界用例', () => {
    it('429 响应解析 Retry-After 纯数字秒数并忽略小数、负数与 HTTP 日期', async () => {
        const cases: Array<[string | null, number | null]> = [
            ['30', 30],
            [' 15 ', 15],
            ['0012', 12],
            ['0', 0],
            ['-5', null],
            ['1.5', null],
            ['+8', null],
            ['abc', null],
            ['Wed, 21 Oct 2026 07:28:00 GMT', null],
            [null, null],
        ]
        for (const [header, expected] of cases) {
            resetForTest()
            configureForTest({
                fetch: vi.fn(async () => failure(429, 'too many', header === null ? {} : { 'Retry-After': header })),
            })
            const error = await api.searchOutputs({ q: 'x' }).catch((value: unknown) => value)
            expect(error).toBeInstanceOf(ApiError)
            expect((error as ApiError).retryAfter).toBe(expected)
            expect((error as ApiError).status).toBe(429)
        }
    })

    it('429 非 JSON 响应体仍能保留状态码、回退业务码与 Retry-After', async () => {
        configureForTest({
            fetch: vi.fn(async () => new Response('<html>gateway busy</html>', {
                status: 429,
                headers: { 'Content-Type': 'text/html', 'Retry-After': '9' },
            })),
        })

        const error = await api.searchOutputs({ q: 'x' }).catch((value: unknown) => value) as ApiError

        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(429)
        expect(error.code).toBe(42901)
        expect(error.message).toBe('Request failed')
        expect(error.traceId).toBeNull()
        expect(error.details).toEqual([])
        expect(error.retryAfter).toBe(9)
    })

    it('错误响应保留 details 与 traceId，并正确提供状态判断属性', async () => {
        for (const status of [401, 403, 404, 409, 500]) {
            resetForTest()
            configureForTest({
                fetch: vi.fn(async () => failure(status, 'boom', {}, {
                    code: status * 100 + 9,
                    traceId: 'trace-detail',
                    details: [{ field: 'id', reason: 'bad' }],
                })),
            })
            const error = await api.getOutput('x').catch((value: unknown) => value) as ApiError
            expect(error.status).toBe(status)
            expect(error.code).toBe(status * 100 + 9)
            expect(error.traceId).toBe('trace-detail')
            expect(error.details).toEqual([{ field: 'id', reason: 'bad' }])
            expect(error.isUnauthorized).toBe(status === 401)
            expect(error.isForbidden).toBe(status === 403)
            expect(error.isNotFound).toBe(status === 404)
        }
    })

    it.each([
        ['null', null],
        ['空对象', {}],
        ['code 非零', { code: 1, message: 'bad', data: {}, traceId: 't' }],
        ['code 为字符串零', { code: '0', message: 'ok', data: {}, traceId: 't' }],
        ['缺少 data 字段', { code: 0, message: 'ok', traceId: 't' }],
    ])('200 响应信封异常（%s）时抛出格式错误而非返回脏数据', async (_label, body) => {
        configureForTest({ fetch: vi.fn(async () => json(body)) })
        const error = await api.searchOutputs({ q: 'x' }).catch((value: unknown) => value) as ApiError
        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(200)
        expect(error.code).toBe(50001)
        expect(error.message).toContain('Malformed response envelope')
    })

    it('200 非 JSON 响应同样视为格式错误', async () => {
        configureForTest({ fetch: vi.fn(async () => new Response('<html>login page</html>', { status: 200 })) })
        const error = await api.searchOutputs({ q: 'x' }).catch((value: unknown) => value) as ApiError
        expect(error).toBeInstanceOf(ApiError)
        expect(error.code).toBe(50001)
    })

    it('查询参数跳过空值、保留 0 与 false、展开数组并完整编码特殊字符', async () => {
        const urls: string[] = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL) => {
                urls.push(String(input))
                return ok({
                    items: [], total: 0, page: 1, size: 10, nextCursor: null,
                    effectiveSort: 'relevance', facets: { type: [], field: [], year: [], institutionId: [] },
                })
            }),
        })

        await api.searchOutputs({
            q: 'a&b=c 中文/../?#',
            type: ['paper', '', 'patent'],
            yearFrom: 0,
            yearTo: 2024,
            page: 0,
            sort: 'citations',
        })

        const url = new URL(urls[0], 'https://example.test')
        expect(url.pathname).toBe('/api/v1/search/outputs')
        expect(url.searchParams.get('q')).toBe('a&b=c 中文/../?#')
        expect(url.searchParams.getAll('type')).toEqual(['paper', 'patent'])
        expect(url.searchParams.get('yearFrom')).toBe('0')
        expect(url.searchParams.get('page')).toBe('0')
        expect(url.searchParams.get('yearTo')).toBe('2024')
        expect(url.searchParams.get('cursor')).toBeNull()
        expect(url.searchParams.get('institutionId')).toBeNull()
    })

    it('数组参数全部为空时不产生该参数，也不留下空 & 片段', async () => {
        const urls: string[] = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL) => {
                urls.push(String(input))
                return ok([])
            }),
        })

        await api.searchScholars({ q: 'x', institutionId: ['', undefined as unknown as string, null as unknown as string] as string[] })

        expect(urls[0]).not.toContain('institutionId')
        expect(urls[0]).not.toMatch(/[?&]$/)
        expect(urls[0]).not.toContain('&&')
    })

    it('检索联想把前缀、条数限制与 AbortSignal 传给网关', async () => {
        let seenUrl = ''
        let seenInit: RequestInit | undefined
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
                seenUrl = String(input)
                seenInit = init
                return ok([])
            }),
        })
        const controller = new AbortController()

        await api.suggestSearch('图 神经&x=1', 7, controller.signal)

        const url = new URL(seenUrl, 'https://example.test')
        expect(url.pathname).toBe('/api/v1/search/suggest')
        expect(url.searchParams.get('prefix')).toBe('图 神经&x=1')
        expect(url.searchParams.get('limit')).toBe('7')
        expect(seenInit?.signal).toBe(controller.signal)
        expect(seenInit?.method).toBe('GET')
    })

    it.each([
        ['../admin?x=1#frag'],
        ["' OR 1=1 --"],
        ['..\\..\\windows\\system32'],
        ['a/b/c'],
    ])('路径参数 %j 被编码，不会改变接口路径或注入查询串', async (maliciousId) => {
        const urls: string[] = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL) => {
                urls.push(String(input))
                return ok({})
            }),
        })

        await api.getOutput(maliciousId)
        await api.getRelated(maliciousId)
        await api.getScholarPortal(maliciousId)
        await api.getPortalCompleteness(maliciousId)
        await api.updateScholarPortal(maliciousId, { bio: 'x' } as never, 'key-1')
        await api.setPortalVisibility(maliciousId, { public: true } as never, 'key-2')
        await api.getScholarTimeline(maliciousId, 1)

        expect(urls).toHaveLength(7)
        for (const raw of urls) {
            const url = new URL(raw, 'https://example.test')
            expect(url.pathname).not.toContain('../')
            expect(url.pathname).not.toContain('..\\')
            expect(url.pathname.startsWith('/api/v1/')).toBe(true)
        }
        const outputUrl = new URL(urls[0], 'https://example.test')
        expect(outputUrl.pathname).toBe(`/api/v1/outputs/${encodeURIComponent(maliciousId)}`)
        expect(outputUrl.search).toBe('')
        expect(outputUrl.hash).toBe('')
        expect(urls[0]).not.toContain('#frag')
    })

    it('GET 不带 CSRF，POST/PATCH/PUT 带 CSRF，并透传幂等键与二进制响应', async () => {
        const requests: Array<{ url: string; init: RequestInit | undefined }> = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
                requests.push({ url: String(input), init })
                if (String(input).includes('/claim-evidence/')) {
                    return new Response('pdf-bytes', { status: 200, headers: { 'Content-Type': 'application/pdf' } })
                }
                return ok({})
            }),
        })
        session.set('token-1', 'csrf-1', identity)

        await request('/api/v1/read')
        await request('/api/v1/write', { method: 'POST', body: { a: 1 }, idempotencyKey: 'idem-9' })
        await request('/api/v1/patch', { method: 'PATCH', body: { a: 1 } })
        await request('/api/v1/put', { method: 'PUT', body: { a: 1 } })
        await request('/api/v1/upload', { method: 'POST', body: new FormData() })
        const blob = await request<Blob>('/api/v1/claim-evidence/e-1', { binary: true })

        const headersOf = (index: number) => requests[index].init?.headers as Record<string, string>
        expect(headersOf(0).Authorization).toBe('Bearer token-1')
        expect(headersOf(0)['X-CSRF-Token']).toBeUndefined()
        expect(headersOf(1).Authorization).toBe('Bearer token-1')
        expect(headersOf(1)['X-CSRF-Token']).toBe('csrf-1')
        expect(headersOf(1)['Idempotency-Key']).toBe('idem-9')
        expect(headersOf(2)['X-CSRF-Token']).toBe('csrf-1')
        expect(headersOf(3)['X-CSRF-Token']).toBe('csrf-1')
        expect(headersOf(4)['X-CSRF-Token']).toBe('csrf-1')
        expect(headersOf(4)['Content-Type']).toBeUndefined()
        expect(requests[4].init?.body).toBeInstanceOf(FormData)
        expect(requests[0].init?.credentials).toBe('include')
        expect(blob.type).toBe('application/pdf')
        expect(await blob.text()).toBe('pdf-bytes')
    })

    it('二进制接口收到错误响应时仍按信封解析错误而不是返回 Blob', async () => {
        configureForTest({ fetch: vi.fn(async () => failure(404, 'not found')) })
        const error = await request('/api/v1/claim-evidence/missing', { binary: true }).catch((value: unknown) => value) as ApiError
        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(404)
        expect(error.isNotFound).toBe(true)
    })

    it('401 且没有 CSRF 时不调用刷新接口，直接抛出原 401', async () => {
        const send = vi.fn(async (_url: RequestInfo | URL, _init?: RequestInit) => failure(401, 'expired'))
        configureForTest({ fetch: send })
        session.set('old-token', null, identity)

        const error = await request('/api/v1/read').catch((value: unknown) => value) as ApiError

        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(401)
        expect(send).toHaveBeenCalledTimes(1)
        expect(String(send.mock.calls[0][0])).toContain('/api/v1/read')
    })

    it('401 刷新成功后更新令牌、CSRF 与身份，并用新凭证重放请求', async () => {
        let call = 0
        const seen: Array<{ url: string; headers: Record<string, string>; body: unknown }> = []
        configureForTest({
            fetch: vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
                call += 1
                seen.push({
                    url: String(input),
                    headers: (init?.headers ?? {}) as Record<string, string>,
                    body: init?.body,
                })
                if (call === 1) return failure(401, 'expired')
                if (call === 2) return ok({
                    accessToken: 'token-new',
                    csrfToken: 'csrf-new',
                    identity,
                })
                return ok({ saved: true })
            }),
        })
        session.set('token-old', 'csrf-old', { ...identity, permissions: [] })

        const result = await request<{ saved: boolean }>('/api/v1/write', { method: 'POST', body: { x: 1 } })

        expect(result.saved).toBe(true)
        expect(call).toBe(3)
        expect(seen[1].url).toContain('/api/v1/auth/refresh')
        expect(seen[1].headers['X-CSRF-Token']).toBe('csrf-old')
        expect(seen[1].headers.Authorization).toBeUndefined()
        expect(seen[2].headers.Authorization).toBe('Bearer token-new')
        expect(seen[2].headers['X-CSRF-Token']).toBe('csrf-new')
        expect(JSON.parse(String(seen[2].body))).toEqual({ x: 1 })
        expect(session.accessToken).toBe('token-new')
        expect(session.csrfToken).toBe('csrf-new')
        expect(session.identity).toEqual(identity)
    })

    it('刷新响应缺少 identity 时清空旧身份并保留新令牌', async () => {
        let call = 0
        configureForTest({
            fetch: vi.fn(async () => {
                call += 1
                if (call === 1) return failure(401)
                if (call === 2) return ok({ accessToken: 'token-new', csrfToken: 'csrf-new' })
                return ok({ value: 1 })
            }),
        })
        session.set('token-old', 'csrf-old', identity)

        await request('/api/v1/read')

        expect(session.accessToken).toBe('token-new')
        expect(session.identity).toBeNull()
    })

    it('刷新接口返回业务错误码时清空会话并只抛出一个 401', async () => {
        const send = vi.fn(async (input: RequestInfo | URL) => {
            if (String(input).includes('/auth/refresh')) {
                return json({ code: 40102, message: 'refresh revoked', data: null, traceId: 't' }, 200)
            }
            return failure(401, 'expired')
        })
        configureForTest({ fetch: send })
        session.set('token-old', 'csrf-old', identity)

        const error = await request('/api/v1/read').catch((value: unknown) => value) as ApiError

        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(401)
        expect(send).toHaveBeenCalledTimes(2)
        expect(session.accessToken).toBeNull()
        expect(session.csrfToken).toBeNull()
        expect(session.identity).toBeNull()
    })

    it('刷新接口返回 200 非 JSON（如网关错误页）时清空会话并抛出原 401', async () => {
        const send = vi.fn(async (input: RequestInfo | URL) => {
            if (String(input).includes('/auth/refresh')) {
                return new Response('<html>gateway</html>', { status: 200, headers: { 'Content-Type': 'text/html' } })
            }
            return failure(401, 'expired')
        })
        configureForTest({ fetch: send })
        session.set('token-old', 'csrf-old', identity)

        const error = await request('/api/v1/read').catch((value: unknown) => value) as ApiError

        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(401)
        expect(error.message).toBe('expired')
        expect(send).toHaveBeenCalledTimes(2)
        expect(session.accessToken).toBeNull()
        expect(session.identity).toBeNull()
    })

    it('刷新接口返回 HTTP 401/403 时清空会话且不继续重试', async () => {
        for (const refreshStatus of [401, 403]) {
            resetForTest()
            const send = vi.fn(async (input: RequestInfo | URL) => {
                if (String(input).includes('/auth/refresh')) return failure(refreshStatus, 'no refresh')
                return failure(401, 'expired')
            })
            configureForTest({ fetch: send })
            session.set('token-old', 'csrf-old', identity)

            const error = await request('/api/v1/read').catch((value: unknown) => value) as ApiError

            expect(error).toBeInstanceOf(ApiError)
            expect(error.status).toBe(401)
            expect(send).toHaveBeenCalledTimes(2)
            expect(session.accessToken).toBeNull()
        }
    })

    it('刷新成功但重放仍 401 时不再二次刷新，避免无限循环', async () => {
        let call = 0
        const send = vi.fn(async (input: RequestInfo | URL) => {
            call += 1
            if (String(input).includes('/auth/refresh')) {
                return ok({ accessToken: 'token-new', csrfToken: 'csrf-new', identity })
            }
            return failure(401, 'still unauthorized')
        })
        configureForTest({ fetch: send })
        session.set('token-old', 'csrf-old', identity)

        const error = await request('/api/v1/read').catch((value: unknown) => value) as ApiError

        expect(error).toBeInstanceOf(ApiError)
        expect(error.status).toBe(401)
        expect(error.message).toBe('still unauthorized')
        expect(call).toBe(3)
        expect(session.accessToken).toBe('token-new')
    })

    it('网络层异常保持原始异常类型，不被误包装成 ApiError', async () => {
        configureForTest({ fetch: vi.fn(async () => { throw new TypeError('Failed to fetch') }) })
        const error = await request('/api/v1/read').catch((value: unknown) => value)
        expect(error).toBeInstanceOf(TypeError)
        expect(error).not.toBeInstanceOf(ApiError)
    })
})