/**
 * 统一 HTTP 客户端：只访问网关，负责信封解包、错误码、traceId、令牌刷新与 CSRF。
 * 安全口径（SPEC-SEC-001 与组长约束）：访问令牌只驻留内存，刷新令牌由带 HttpOnly 的 Cookie 承载；
 * 前端不写 localStorage / sessionStorage；跨域请求一律 `credentials: 'include'`。
 * 页面重载后内存令牌清空，前端读取后端下发的 `csrf_token` 双提交 Cookie 作为 `X-CSRF-Token`，
 * 调用刷新接口换取新会话并恢复身份。
 */
import { shallowReactive } from 'vue'
import type { Envelope, ErrorDetail, ErrorEnvelope } from './contract'
import { ERROR_CODES } from './contract'

/** 契约错误：保留 HTTP 状态、业务码与 traceId，便于页面分流 403/404/409。 */
export class ApiError extends Error {
    readonly status: number
    readonly code: number
    readonly traceId: string | null
    readonly details: ErrorDetail[]
    /** 限流响应的 Retry-After 秒数；缺失时为空，由界面回退为“稍后重试”。 */
    readonly retryAfter: number | null

    constructor(status: number, code: number, message: string, traceId: string | null = null,
                details: ErrorDetail[] = [], retryAfter: number | null = null) {
        super(message)
        this.name = 'ApiError'
        this.status = status
        this.code = code
        this.traceId = traceId
        this.details = details
        this.retryAfter = retryAfter
    }

    /** 权限不足：页面据此显示整页 403。 */
    get isForbidden(): boolean {
        return this.status === 403
    }

    get isNotFound(): boolean {
        return this.status === 404
    }

    get isUnauthorized(): boolean {
        return this.status === 401
    }
}

let baseUrl = (import.meta.env?.VITE_ASP_GATEWAY ?? '') as string
let fetchImpl: typeof fetch = (input, init) => fetch(input, init)
let traceFactory: () => string = () =>
    globalThis.crypto?.randomUUID?.() ?? `trace-${Date.now()}-${Math.random().toString(16).slice(2)}`

export interface SessionIdentity {
    accountId: string
    username: string
    permissions: string[]
    scholarId: string | null
}

/** 内存会话：刷新令牌不可读，访问令牌与 CSRF 只在当前页面生命周期内存在。 */
export const session = shallowReactive({
    accessToken: null as string | null,
    csrfToken: null as string | null,
    identity: null as SessionIdentity | null,
    origin: 'https://localhost',
    set(accessToken: string | null, csrfToken: string | null = null, identity: SessionIdentity | null = null): void {
        this.accessToken = accessToken
        this.csrfToken = csrfToken
        this.identity = identity
    },
    clear(): void {
        this.accessToken = null
        this.csrfToken = null
        this.identity = null
    },
})

/** 渚涙祴璇曟敞鍏ワ細鏇挎崲 fetch 涓?trace 鐢熸垚鍣ㄣ€?*/
export function configureForTest(options: { fetch?: typeof fetch; base?: string; trace?: () => string }): void {
    if (options.fetch) fetchImpl = options.fetch
    if (options.base !== undefined) baseUrl = options.base
    if (options.trace) traceFactory = options.trace
}

export function resetForTest(): void {
    fetchImpl = (input, init) => fetch(input, init)
    baseUrl = (import.meta.env?.VITE_ASP_GATEWAY ?? '') as string
    traceFactory = () => globalThis.crypto?.randomUUID?.() ?? `trace-${Date.now()}`
    refreshInFlight = null
    restoreInFlight = null
    session.clear()
}

/** 读取后端下发的非 HttpOnly `csrf_token` Cookie；不存在时返回 null。 */
export function readCsrfCookie(): string | null {
    if (typeof document === 'undefined') return null
    for (const part of document.cookie.split(';')) {
        const separator = part.indexOf('=')
        if (separator < 0 || part.slice(0, separator).trim() !== 'csrf_token') continue
        const raw = part.slice(separator + 1).trim()
        if (!raw) return null
        try {
            return decodeURIComponent(raw)
        } catch {
            return raw
        }
    }
    return null
}

export interface RequestOptions {
    idempotencyKey?: string
    method?: string
    query?: Record<string, unknown>
    body?: unknown
    signal?: AbortSignal
    /** 内部标记：已重试过刷新，避免循环。 */
    retried?: boolean
    binary?: boolean
}

function buildUrl(path: string, query?: Record<string, unknown>): string {
    const search = new URLSearchParams()
    for (const [key, value] of Object.entries(query ?? {})) {
        if (value === undefined || value === null || value === '') continue
        if (Array.isArray(value)) {
            for (const item of value) {
                if (item !== undefined && item !== null && item !== '') search.append(key, String(item))
            }
        } else {
            search.append(key, String(value))
        }
    }
    const full = path.startsWith('http') ? path : `${baseUrl}${path}`
    const qs = search.toString()
    if (!qs) return full
    return `${full}${full.includes('?') ? '&' : '?'}${qs}`
}

function headersFor(method: string): Record<string, string> {
    const headers: Record<string, string> = { Accept: 'application/json', 'X-Trace-Id': traceFactory() }
    if (session.accessToken) headers.Authorization = `Bearer ${session.accessToken}`
    if (method !== 'GET' && session.csrfToken) headers['X-CSRF-Token'] = session.csrfToken
    return headers
}

async function parse<T>(response: Response): Promise<T> {
    let payload: unknown = null
    try {
        payload = await response.json()
    } catch {
        payload = null
    }
    if (!response.ok) {
        const error = (payload ?? {}) as Partial<ErrorEnvelope>
        const retryHeader = response.headers.get('Retry-After')
        const retryAfter = retryHeader && /^\d+$/.test(retryHeader.trim()) ? Number(retryHeader.trim()) : null
        throw new ApiError(
            response.status,
            error.code ?? response.status * 100 + 1,
            error.message ?? 'Request failed',
            error.traceId ?? null,
            error.details ?? [],
            retryAfter,
        )
    }
    const envelope = payload as Envelope<T> | null
    if (!envelope || typeof envelope !== 'object' || envelope.code !== 0 || !('data' in envelope)) {
        throw new ApiError(response.status, ERROR_CODES.server, 'Malformed response envelope', null)
    }
    return envelope.data
}

let refreshInFlight: Promise<boolean> | null = null
let restoreInFlight: Promise<void> | null = null

/**
 * 刷新访问令牌；并发 401 共用同一次刷新，避免刷新令牌轮换竞争触发重用检测。
 * 刷新失败即视为会话失效，不把令牌写入持久存储。
 */
function refreshAccessToken(): Promise<boolean> {
    if (refreshInFlight) return refreshInFlight
    // 页面重载后内存令牌为空，此时从双提交 Cookie 取 CSRF 值；接口响应中的 csrfToken 仍优先。
    const csrf = session.csrfToken ?? readCsrfCookie()
    if (!csrf) return Promise.resolve(false)
    refreshInFlight = performRefresh(csrf).finally(() => {
        refreshInFlight = null
    })
    return refreshInFlight
}

async function performRefresh(csrf: string): Promise<boolean> {
    const response = await fetchImpl(buildUrl('/api/v1/auth/refresh'), {
        method: 'POST',
        credentials: 'include',
        headers: {
            Accept: 'application/json',
            'X-CSRF-Token': csrf,
            'X-Trace-Id': traceFactory(),
        },
    })
    if (!response.ok) {
        session.clear()
        return false
    }
    let payload: Envelope<{ accessToken: string; csrfToken: string; identity?: SessionIdentity }>
    try {
        payload = (await response.json()) as Envelope<{ accessToken: string; csrfToken: string; identity?: SessionIdentity }>
    } catch {
        // 网关返回非 JSON 刷新响应时同样视作会话失效，避免解析异常掩盖原 401。
        session.clear()
        return false
    }
    if (payload.code !== 0 || !payload.data) {
        session.clear()
        return false
    }
    session.set(payload.data.accessToken, payload.data.csrfToken, payload.data.identity ?? null)
    return true
}

/**
 * 页面启动时恢复会话：刷新令牌仍在 HttpOnly Cookie 中，用 `csrf_token` Cookie 值作为 CSRF 头调用刷新接口，
 * 成功则把新访问令牌、CSRF 与身份写回内存。没有 CSRF Cookie 时直接跳过；
 * 刷新失败或网络异常保持未登录，不阻塞页面挂载。
 */
export function restoreSession(): Promise<void> {
    if (session.accessToken) return Promise.resolve()
    if (restoreInFlight) return restoreInFlight
    const csrf = readCsrfCookie()
    if (!csrf) return Promise.resolve()
    restoreInFlight = (async () => {
        try {
            await refreshAccessToken()
        } catch {
            session.clear()
        } finally {
            restoreInFlight = null
        }
    })()
    return restoreInFlight
}

/** 统一请求入口：401 时刷新一次并重放，其余错误原样抛出。 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
    const method = options.method ?? 'GET'
    const response = await fetchImpl(buildUrl(path, options.query), {
        method,
        credentials: 'include',
        headers: {
            ...headersFor(method),
            ...(options.idempotencyKey ? { 'Idempotency-Key': options.idempotencyKey } : {}),
            ...(options.body === undefined || options.body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
        },
        body: options.body instanceof FormData ? options.body : options.body === undefined ? undefined : JSON.stringify(options.body),
        signal: options.signal,
    })

    if (response.status === 401 && !options.retried) {
        const refreshed = await refreshAccessToken()
        if (refreshed) {
            return request<T>(path, { ...options, retried: true })
        }
    }
    if (options.binary && response.ok) return await response.blob() as T
    return parse<T>(response)
}

/** 只读检索：参数与契约 search.openapi.yaml 同名同义。 */
export interface SearchQuery {
    q?: string
    searchIn?: import('./contract').SearchIn
    includeMock?: boolean
    type?: string[]
    field?: string[]
    institutionId?: string[]
    yearFrom?: number
    yearTo?: number
    sort?: string
    page?: number
    size?: number
    cursor?: string
    facets?: string[]
}

export const api = {
    getScholarTimeline: (id: string, page: number, type?: import('./contract').OutputType) =>
        request<{ items: import('./contract').OutputSummary[]; page: number; size: number; total: number }>(
            `/api/v1/scholars/${encodeURIComponent(id)}/timeline`, { query: { type, page, size: 20 } }),
    getScholarOutputs: (id: string, page = 1, size = 100) =>
        request<{ items: import('./contract').OutputSummary[]; page: number; size: number; total: number }>(
            `/api/v1/scholars/${encodeURIComponent(id)}/outputs`, { query: { page, size } }),
    getPortalCompleteness: (id: string) => request<import('./contract').PortalCompleteness>(`/api/v1/scholars/${encodeURIComponent(id)}/completeness`),
    /** 公开合作者列表：契约为数组响应，分页信息在响应头，客户端只消费数组并按满页推断是否还有更多。 */
    getScholarCoauthors: (id: string, page = 1, size = 20) =>
        request<import('./contract').ScholarCard[]>(`/api/v1/scholars/${encodeURIComponent(id)}/coauthors`, { query: { page, size } }),
    updateScholarPortal: (id: string, body: import('./contract').PortalUpdate, key: string) =>
        request<import('./contract').ChangeReceipt>(`/api/v1/scholars/${encodeURIComponent(id)}`, { method: 'PATCH', body, idempotencyKey: key }),
    setPortalVisibility: (id: string, body: import('./contract').PortalVisibility, key: string) =>
        request<import('./contract').ChangeReceipt>(`/api/v1/scholars/${encodeURIComponent(id)}/visibility`, { method: 'PUT', body, idempotencyKey: key }),
    searchOutputs: (query: SearchQuery) => request<import('./contract').SearchResult>('/api/v1/search/outputs', { query: { ...query } as Record<string, unknown> }),
    searchScholars: (query: { q: string; page?: number; size?: number; institutionId?: string[]; field?: string[]; claimState?: 'claimed' | 'unclaimed'; facets?: string[]; sort?: string; includeMock?: boolean }) =>
        request<import('./contract').ScholarSearch>('/api/v1/search/scholars', { query: { ...query } as Record<string, unknown> }),
    suggestSearch: (prefix: string, limit = 10, signal?: AbortSignal, includeMock?: boolean) =>
        request<import('./contract').Suggestion[]>('/api/v1/search/suggest', { query: { prefix, limit, ...(includeMock === false ? { includeMock: false } : {}) }, signal }),
    getScholarPortal: (id: string) => request<import('./contract').ScholarPortal>(`/api/v1/scholars/${encodeURIComponent(id)}`),
    getOutput: (id: string) => request<import('./contract').OutputDetail>(`/api/v1/outputs/${encodeURIComponent(id)}`),
    getRelated: (id: string) => request<import('./contract').RelatedResults>(`/api/v1/outputs/${encodeURIComponent(id)}/related`),
    getSupplement: (id: string) =>
        request<import('./contract').OutputSupplement>(`/api/v1/outputs/${encodeURIComponent(id)}/supplement`),
    getSourceCompleteness: (id: string) =>
        request<import('./contract').SourceCompleteness>(`/api/v1/outputs/${encodeURIComponent(id)}/source-completeness`),
}
