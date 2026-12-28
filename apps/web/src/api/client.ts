/**
 * 缁熶竴 HTTP 瀹㈡埛绔細鍙闂綉鍏筹紝璐熻矗淇″皝瑙ｅ寘銆侀敊璇爜銆乼raceId銆佷护鐗屽埛鏂颁笌 CSRF銆? *
 * 瀹夊叏鍙ｅ緞锛圫PEC-SEC-001 涓庣粍闀胯鍐筹級锛氳闂护鐗屽彧椹荤暀鍐呭瓨锛屽埛鏂颁护鐗岀敱甯?HttpOnly 鐨?Cookie 鎵胯浇锛? * 鍓嶇涓嶅啓 localStorage / sessionStorage锛涜法鍩熻姹備竴寰?`credentials: 'include'`銆? */
import type { Envelope, ErrorDetail, ErrorEnvelope } from './contract'
import { ERROR_CODES } from './contract'

/** 濂戠害閿欒锛氫繚鐣?HTTP 鐘舵€併€佷笟鍔＄爜涓?traceId锛屼究浜庨〉闈㈠垎娴?403/404/409銆?*/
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

    /** 鏉冮檺涓嶈冻锛氶〉闈㈡嵁姝ゆ樉绀烘暣椤?403銆?*/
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

/** 鍐呭瓨浼氳瘽锛氬埛鏂颁护鐗屼笉鍙锛岃闂护鐗屼笌 CSRF 鍙湪鏈〉鐢熷懡鍛ㄦ湡鍐呭瓨鍦ㄣ€?*/
export const session = {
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
}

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
    session.clear()
}

export interface RequestOptions {
    idempotencyKey?: string
    method?: string
    query?: Record<string, unknown>
    body?: unknown
    signal?: AbortSignal
    /** 鍐呴儴鏍囪锛氬凡閲嶈瘯杩囧埛鏂帮紝閬垮厤寰幆銆?*/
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

/** 鍒锋柊璁块棶浠ょ墝锛涘埛鏂板け璐ュ嵆瑙嗕负浼氳瘽澶辨晥锛屼笉鎶婁护鐗屽啓鍏ユ寔涔呭瓨鍌ㄣ€?*/
async function refreshAccessToken(): Promise<boolean> {
    if (!session.csrfToken) return false
    const response = await fetchImpl(buildUrl('/api/v1/auth/refresh'), {
        method: 'POST',
        credentials: 'include',
        headers: {
            Accept: 'application/json',
            'X-CSRF-Token': session.csrfToken,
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

/** 缁熶竴璇锋眰鍏ュ彛锛?01 鏃跺埛鏂颁竴娆″苟閲嶆斁锛屽叾浣欓敊璇師鏍锋姏鍑恒€?*/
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

/** 鍙妫€绱細鍙傛暟涓庡绾?search.openapi.yaml 鍚屽悕鍚屼箟銆?*/
export interface SearchQuery {
    q?: string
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
    getPortalCompleteness: (id: string) => request<import('./contract').PortalCompleteness>(`/api/v1/scholars/${encodeURIComponent(id)}/completeness`),
    /** 公开合作者列表：契约为数组响应，分页信息在响应头，客户端只消费数组并按满页推断是否还有更多。 */
    getScholarCoauthors: (id: string, page = 1, size = 20) =>
        request<import('./contract').ScholarCard[]>(`/api/v1/scholars/${encodeURIComponent(id)}/coauthors`, { query: { page, size } }),
    updateScholarPortal: (id: string, body: import('./contract').PortalUpdate, key: string) =>
        request<import('./contract').ChangeReceipt>(`/api/v1/scholars/${encodeURIComponent(id)}`, { method: 'PATCH', body, idempotencyKey: key }),
    setPortalVisibility: (id: string, body: import('./contract').PortalVisibility, key: string) =>
        request<import('./contract').ChangeReceipt>(`/api/v1/scholars/${encodeURIComponent(id)}/visibility`, { method: 'PUT', body, idempotencyKey: key }),
    searchOutputs: (query: SearchQuery) => request<import('./contract').SearchResult>('/api/v1/search/outputs', { query: { ...query } as Record<string, unknown> }),
    searchScholars: (query: { q: string; page?: number; size?: number; institutionId?: string[] }) =>
        request<import('./contract').ScholarSearch>('/api/v1/search/scholars', { query: { ...query } as Record<string, unknown> }),
    suggestSearch: (prefix: string, limit = 10, signal?: AbortSignal) =>
        request<import('./contract').Suggestion[]>('/api/v1/search/suggest', { query: { prefix, limit }, signal }),
    getScholarPortal: (id: string) => request<import('./contract').ScholarPortal>(`/api/v1/scholars/${encodeURIComponent(id)}`),
    getOutput: (id: string) => request<import('./contract').OutputDetail>(`/api/v1/outputs/${encodeURIComponent(id)}`),
    getRelated: (id: string) => request<import('./contract').RelatedResults>(`/api/v1/outputs/${encodeURIComponent(id)}/related`),
    getSupplement: (id: string) =>
        request<import('./contract').OutputSupplement>(`/api/v1/outputs/${encodeURIComponent(id)}/supplement`),
    getSourceCompleteness: (id: string) =>
        request<import('./contract').SourceCompleteness>(`/api/v1/outputs/${encodeURIComponent(id)}/source-completeness`),
}
