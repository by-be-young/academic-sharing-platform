/**
 * 缁熶竴 HTTP 瀹㈡埛绔細鍙闂綉鍏筹紝璐熻矗淇″皝瑙ｅ寘銆侀敊璇爜銆乼raceId銆佷护鐗屽埛鏂颁笌 CSRF銆? *
 * 瀹夊叏鍙ｅ緞锛圫PEC-SEC-001 涓庣粍闀胯鍐筹級锛氳闂护鐗屽彧椹荤暀鍐呭瓨锛屽埛鏂颁护鐗岀敱甯?HttpOnly 鐨?Cookie 鎵胯浇锛? * 鍓嶇涓嶅啓 localStorage / sessionStorage锛涜法鍩熻姹備竴寰?`credentials: 'include'`銆? */
import type {
    Envelope,
    ErrorDetail,
    ErrorEnvelope,
    StatsOverview,
    Rankings,
    Trends,
    Network,
    NetworkPath,
    NetworkCentrality,
    FieldForecast,
    ScholarPortal,
    OutputPage,
    TimelinePage,
    PortalCompleteness,
    PortalUpdate,
    PortalVisibility,
    ChangeReceipt,
    ScholarOutputCreate,
    ScholarOutputUpdate,
    ScholarCard,
    OutputDetail,
    RelatedResults,
    SourceCompleteness,
    SearchResult,
    ScholarSearch,
    OutputType,
    Evidence,
    Claim,
    ClaimDetail,
    ClaimPage,
    ClaimRequest,
    ClaimReview,
    ClaimEvidenceSupplement,
    ClaimAppeal,
    ClaimAppealRequest,
    ClaimAppealPage,
    CollectionTask,
    CollectionTaskPage,
    CollectionTaskRequest,
    CollectionTaskAction,
    SourceRegistrationPage,
    SourceValidation,
    GovernanceItemPage,
    GovernanceChange,
    GovernancePreview,
    GovernanceExecution,
    GovernanceExecuteRequest,
    AuditEventPage,
    PermissionChange,
    PermissionReceipt,
} from './contract'
import { ERROR_CODES } from './contract'

/** 濂戠害閿欒锛氫繚鐣?HTTP 鐘舵€併€佷笟鍔＄爜涓?traceId锛屼究浜庨〉闈㈠垎娴?403/404/409銆?*/
export class ApiError extends Error {
    readonly status: number
    readonly code: number
    readonly traceId: string | null
    readonly details: ErrorDetail[]

    constructor(status: number, code: number, message: string, traceId: string | null = null,
                details: ErrorDetail[] = []) {
        super(message)
        this.name = 'ApiError'
        this.status = status
        this.code = code
        this.traceId = traceId
        this.details = details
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

    /** 版本冲突、幂等载荷冲突与重复提交冲突都属于 409 家族。 */
    get isConflict(): boolean {
        return this.status === 409
    }
}

/** 页面统一把未知异常包装成 ApiError，避免请求 Promise 变成未处理拒绝。 */
export function toApiError(error: unknown, fallback = '请求失败'): ApiError {
    return error instanceof ApiError ? error : new ApiError(0, ERROR_CODES.server, fallback)
}

let baseUrl = (import.meta.env?.VITE_ASP_GATEWAY ?? '') as string
let fetchImpl: typeof fetch = (input, init) => fetch(input, init)
let traceFactory: () => string = () =>
    globalThis.crypto?.randomUUID?.() ?? `trace-${Date.now()}-${Math.random().toString(16).slice(2)}`

/** 鍐呭瓨浼氳瘽锛氬埛鏂颁护鐗屼笉鍙锛岃闂护鐗屼笌 CSRF 鍙湪鏈〉鐢熷懡鍛ㄦ湡鍐呭瓨鍦ㄣ€?*/
export const session = {
    accessToken: null as string | null,
    csrfToken: null as string | null,
    origin: 'https://localhost',
    set(accessToken: string | null, csrfToken: string | null = null): void {
        this.accessToken = accessToken
        this.csrfToken = csrfToken
    },
    clear(): void {
        this.accessToken = null
        this.csrfToken = null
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
    method?: string
    query?: Record<string, unknown>
    body?: unknown
    signal?: AbortSignal
    idempotencyKey?: string
    /** 鍐呴儴鏍囪锛氬凡閲嶈瘯杩囧埛鏂帮紝閬垮厤寰幆銆?*/
    retried?: boolean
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

function headersFor(method: string, idempotencyKey?: string): Record<string, string> {
    const headers: Record<string, string> = { Accept: 'application/json', 'X-Trace-Id': traceFactory() }
    if (session.accessToken) headers.Authorization = `Bearer ${session.accessToken}`
    if (method !== 'GET' && session.csrfToken) headers['X-CSRF-Token'] = session.csrfToken
    if (idempotencyKey) headers['Idempotency-Key'] = idempotencyKey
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
        throw new ApiError(
            response.status,
            error.code ?? response.status * 100 + 1,
            error.message ?? 'Request failed',
            error.traceId ?? null,
            error.details ?? [],
        )
    }
    const envelope = payload as Envelope<T> | null
    if (!envelope || typeof envelope !== 'object' || envelope.code !== 0) {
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
    const payload = (await response.json()) as Envelope<{ accessToken: string; csrfToken: string }>
    if (payload.code !== 0) {
        session.clear()
        return false
    }
    session.set(payload.data.accessToken, payload.data.csrfToken)
    return true
}

/** 缁熶竴璇锋眰鍏ュ彛锛?01 鏃跺埛鏂颁竴娆″苟閲嶆斁锛屽叾浣欓敊璇師鏍锋姏鍑恒€?*/
export interface ApiResult<T> {
    data: T
    headers: Headers
    traceId: string | null
}

function isFormData(body: unknown): body is FormData {
    return typeof FormData !== 'undefined' && body instanceof FormData
}

async function perform<T>(path: string, options: RequestOptions = {}): Promise<ApiResult<T>> {
    const method = options.method ?? 'GET'
    const multipart = isFormData(options.body)
    const requestBody: BodyInit | undefined =
        options.body === undefined ? undefined : multipart ? (options.body as FormData) : JSON.stringify(options.body)
    const response = await fetchImpl(buildUrl(path, options.query), {
        method,
        credentials: 'include',
        headers: {
            ...headersFor(method, options.idempotencyKey),
            ...(options.body === undefined || multipart ? {} : { 'Content-Type': 'application/json' }),
        },
        body: requestBody,
        signal: options.signal,
    })

    if (response.status === 401 && !options.retried) {
        const refreshed = await refreshAccessToken()
        if (refreshed) {
            return perform<T>(path, { ...options, retried: true })
        }
    }
    const data = await parse<T>(response)
    return { data, headers: response.headers, traceId: response.headers.get('X-Trace-Id') ?? null }
}

/** 普通请求只返回解包后的 data。 */
export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
    const result = await perform<T>(path, options)
    return result.data
}

/** 需要读取响应头（合作者快照、分页回显、Location、Retry-After 等）时使用。 */
export async function requestWithHeaders<T>(path: string, options: RequestOptions = {}): Promise<ApiResult<T>> {
    return perform<T>(path, options)
}

/** 生成写操作幂等键：不落持久化存储，只在本页生命周期内复用。 */
export function newIdempotencyKey(): string {
    return globalThis.crypto?.randomUUID?.() ?? `idem-${Date.now()}-${Math.random().toString(16).slice(2)}`
}

/** 受控读取认领材料：响应为文件流而非 JSON 信封，失败时仍解析契约错误信封。 */
export async function downloadEvidence(
    id: string,
): Promise<{ blob: Blob; contentType: string; traceId: string | null }> {
    const path = `/api/v1/claim-evidence/${encodeURIComponent(id)}`
    const send = () =>
        fetchImpl(buildUrl(path), {
            method: 'GET',
            credentials: 'include',
            headers: headersFor('GET'),
        })
    let response = await send()
    if (response.status === 401) {
        const refreshed = await refreshAccessToken()
        if (refreshed) response = await send()
    }
    if (!response.ok) {
        await parse<never>(response)
    }
    const contentType = response.headers.get('Content-Type') ?? 'application/octet-stream'
    const buffer = await response.arrayBuffer()
    return {
        blob: new Blob([buffer], { type: contentType }),
        contentType,
        traceId: response.headers.get('X-Trace-Id'),
    }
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

/** 统计查询共同范围：field 为必填领域代码，yearFrom/yearTo 为 UTC 自然年。 */
export interface StatsQuery {
    field: string
    yearFrom?: number
    yearTo?: number
    institutionId?: string
}

export interface RankingsQuery extends StatsQuery {
    type?: OutputType
    page?: number
    size?: number
    snapshotId?: string
}

export interface OutputListQuery {
    type?: OutputType
    page?: number
    size?: number
}

export interface CoauthorQuery {
    snapshotId?: string
    page?: number
    size?: number
}

export interface CoauthorPage {
    items: ScholarCard[]
    snapshotId: string | null
    page: number
    size: number
    total: number
}

function pathId(value: string): string {
    return encodeURIComponent(value)
}

export const api = {
    searchOutputs: (query: SearchQuery) => request<SearchResult>('/api/v1/search/outputs', { query: { ...query } as Record<string, unknown> }),
    searchScholars: (query: { q: string; page?: number; size?: number; institutionId?: string[] }) =>
        request<ScholarSearch>('/api/v1/search/scholars', { query: { ...query } as Record<string, unknown> }),
    getScholarPortal: (id: string) => request<ScholarPortal>(`/api/v1/scholars/${pathId(id)}`),
    getOutput: (id: string) => request<OutputDetail>(`/api/v1/outputs/${pathId(id)}`),
    getRelated: (id: string) => request<RelatedResults>(`/api/v1/outputs/${pathId(id)}/related`),
    getSourceCompleteness: (id: string) =>
        request<SourceCompleteness>(`/api/v1/outputs/${pathId(id)}/source-completeness`),

    /** C2-01/C2-02：统计页全部只读接口，字段与 stats.openapi.yaml 同义。 */
    getStatsOverview: (query: StatsQuery) =>
        request<StatsOverview>('/api/v1/stats/overview', { query: { ...query } as Record<string, unknown> }),
    getInstitutionRankings: (query: RankingsQuery) =>
        request<Rankings>('/api/v1/stats/rankings', { query: { ...query } as Record<string, unknown> }),
    getFieldTrends: (query: StatsQuery) =>
        request<Trends>('/api/v1/stats/trends', { query: { ...query } as Record<string, unknown> }),
    getScholarNetwork: (scholarId: string, query: StatsQuery & { snapshotId?: string }) =>
        request<Network>(`/api/v1/stats/network/${pathId(scholarId)}`, { query: { ...query } as Record<string, unknown> }),
    getNetworkPath: (
        scholarId: string,
        query: { targetScholarId: string; field?: string; institutionId?: string; snapshotId?: string },
    ) =>
        request<NetworkPath>(`/api/v1/stats/network/${pathId(scholarId)}/path`, {
            query: { ...query } as Record<string, unknown>,
        }),
    getNetworkCentrality: (scholarId: string, query: { field?: string; institutionId?: string; snapshotId?: string }) =>
        request<NetworkCentrality>(`/api/v1/stats/network/${pathId(scholarId)}/centrality`, {
            query: { ...query } as Record<string, unknown>,
        }),
    getFieldForecast: (fieldCode: string, query: { yearFrom?: number; yearTo?: number; snapshotId?: string } = {}) =>
        request<FieldForecast>(`/api/v1/stats/fields/${pathId(fieldCode)}/forecast`, {
            query: { ...query } as Record<string, unknown>,
        }),

    /** C1-06/C2-05：门户读接口与门户维护写接口。 */
    listScholarOutputs: (id: string, query: OutputListQuery = {}) =>
        request<OutputPage>(`/api/v1/scholars/${pathId(id)}/outputs`, { query: { ...query } as Record<string, unknown> }),
    getScholarTimeline: (id: string, query: OutputListQuery = {}) =>
        request<TimelinePage>(`/api/v1/scholars/${pathId(id)}/timeline`, { query: { ...query } as Record<string, unknown> }),
    listScholarCoauthors: async (id: string, query: CoauthorQuery = {}): Promise<CoauthorPage> => {
        const result = await requestWithHeaders<ScholarCard[]>(`/api/v1/scholars/${pathId(id)}/coauthors`, {
            query: { ...query } as Record<string, unknown>,
        })
        const items = Array.isArray(result.data) ? result.data : []
        const page = Number(result.headers.get('X-Page') ?? query.page ?? 1)
        const size = Number(result.headers.get('X-Page-Size') ?? query.size ?? 20)
        const total = Number(result.headers.get('X-Total-Count') ?? items.length)
        return {
            items,
            snapshotId: result.headers.get('X-Snapshot-Id'),
            page: Number.isFinite(page) && page > 0 ? page : 1,
            size: Number.isFinite(size) && size > 0 ? size : 20,
            total: Number.isFinite(total) && total >= 0 ? total : items.length,
        }
    },
    getPortalCompleteness: (id: string) =>
        request<PortalCompleteness>(`/api/v1/scholars/${pathId(id)}/completeness`),
    updateScholarPortal: (id: string, body: PortalUpdate, idempotencyKey: string) =>
        request<ChangeReceipt>(`/api/v1/scholars/${pathId(id)}`, { method: 'PATCH', body, idempotencyKey }),
    setPortalVisibility: (id: string, body: PortalVisibility, idempotencyKey: string) =>
        request<ChangeReceipt>(`/api/v1/scholars/${pathId(id)}/visibility`, { method: 'PUT', body, idempotencyKey }),
    createOutput: (id: string, body: ScholarOutputCreate, idempotencyKey: string) =>
        request<ChangeReceipt>(`/api/v1/scholars/${pathId(id)}/outputs`, { method: 'POST', body, idempotencyKey }),
    updateOutput: (id: string, outputId: string, body: ScholarOutputUpdate, idempotencyKey: string) =>
        request<ChangeReceipt>(`/api/v1/scholars/${pathId(id)}/outputs/${pathId(outputId)}`, {
            method: 'PATCH',
            body,
            idempotencyKey,
        }),
    unlinkScholarOutput: (id: string, outputId: string, version: number, idempotencyKey: string) =>
        request<ChangeReceipt>(`/api/v1/scholars/${pathId(id)}/outputs/${pathId(outputId)}`, {
            method: 'DELETE',
            query: { version },
            idempotencyKey,
        }),

    /** 页面 05/08：认领申请、材料、补件、申诉与人工审核。 */
    uploadClaimEvidence: (file: File, idempotencyKey: string) => {
        const data = new FormData()
        data.append('file', file)
        return request<Evidence>('/api/v1/claim-evidence', { method: 'POST', body: data, idempotencyKey })
    },
    submitClaim: (body: ClaimRequest, idempotencyKey: string) =>
        request<Claim>('/api/v1/claims', { method: 'POST', body, idempotencyKey }),
    listMyClaims: (query: { page?: number; size?: number } = {}) =>
        request<ClaimPage>('/api/v1/claims/mine', { query: { ...query } as Record<string, unknown> }),
    getMyClaim: (id: string) => request<ClaimDetail>(`/api/v1/claims/${pathId(id)}`),
    supplementClaimEvidence: (id: string, body: ClaimEvidenceSupplement, idempotencyKey: string) =>
        request<Claim>(`/api/v1/claims/${pathId(id)}/evidence`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
    requestClaimAppeal: (id: string, body: ClaimAppealRequest, idempotencyKey: string) =>
        request<ClaimAppeal>(`/api/v1/claims/${pathId(id)}/appeals`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
    listMyClaimAppeals: (query: { page?: number; size?: number } = {}) =>
        request<ClaimAppealPage>('/api/v1/claim-appeals/mine', { query: { ...query } as Record<string, unknown> }),
    listClaimsForReview: (query: { page?: number; size?: number } = {}) =>
        request<ClaimPage>('/api/v1/admin/claims', { query: { ...query } as Record<string, unknown> }),
    getClaimForReview: (id: string) => request<ClaimDetail>(`/api/v1/admin/claims/${pathId(id)}`),
    reviewClaim: (id: string, body: ClaimReview) =>
        request<Claim>(`/api/v1/admin/claims/${pathId(id)}/review`, { method: 'POST', body }),
    listClaimAppealsForReview: (
        query: { status?: ClaimAppeal['status']; page?: number; size?: number } = {},
    ) =>
        request<ClaimAppealPage>('/api/v1/admin/claim-appeals', { query: { ...query } as Record<string, unknown> }),
    reviewClaimAppeal: (id: string, body: ClaimReview, idempotencyKey: string) =>
        request<ClaimAppeal>(`/api/v1/admin/claim-appeals/${pathId(id)}/review`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
    downloadClaimEvidence: downloadEvidence,

    /** 页面 07：采集任务、来源登记与首轮任务动作。 */
    listCollectionTasks: (
        query: { status?: CollectionTask['status']; page?: number; size?: number } = {},
    ) => request<CollectionTaskPage>('/api/v1/admin/collection/tasks', { query: { ...query } as Record<string, unknown> }),
    getCollectionTask: (id: string) => request<CollectionTask>(`/api/v1/admin/collection/tasks/${pathId(id)}`),
    createCollectionTask: (body: CollectionTaskRequest, idempotencyKey: string) =>
        request<CollectionTask>('/api/v1/admin/collection/tasks', { method: 'POST', body, idempotencyKey }),
    actOnCollectionTask: (id: string, body: CollectionTaskAction, idempotencyKey: string) =>
        request<CollectionTask>(`/api/v1/admin/collection/tasks/${pathId(id)}/actions`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
    listSourceRegistrations: (query: { page?: number; size?: number } = {}) =>
        request<SourceRegistrationPage>('/api/v1/admin/collection/sources', {
            query: { ...query } as Record<string, unknown>,
        }),
    validateSourceRegistration: (id: string, configVersion: string) =>
        request<SourceValidation>(`/api/v1/admin/collection/sources/${pathId(id)}/validate`, {
            method: 'POST',
            body: { configVersion },
        }),

    /** 页面 09：治理队列、预览与执行。 */
    listGovernanceItems: (query: { status?: string; page?: number; size?: number } = {}) =>
        request<GovernanceItemPage>('/api/v1/admin/governance', { query: { ...query } as Record<string, unknown> }),
    previewGovernance: (id: string, body: GovernanceChange) =>
        request<GovernancePreview>(`/api/v1/admin/governance/${pathId(id)}/preview`, { method: 'POST', body }),
    executeGovernance: (id: string, body: GovernanceExecuteRequest, idempotencyKey: string) =>
        request<GovernanceExecution>(`/api/v1/admin/governance/${pathId(id)}/execute`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),

    /** 页面 10：审计过滤与分页。 */
    listAuditEvents: (query: {
        traceId?: string
        actorId?: string
        objectType?: string
        objectId?: string
        result?: string
        from?: string
        to?: string
        page?: number
        size?: number
    } = {}) => request<AuditEventPage>('/api/v1/admin/audit', { query: { ...query } as Record<string, unknown> }),

    /** 页面 14：权限授予与撤销。 */
    grantPermission: (accountId: string, body: PermissionChange, idempotencyKey: string) =>
        request<PermissionReceipt>(`/api/v1/admin/accounts/${pathId(accountId)}/permissions/grant`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
    revokePermission: (accountId: string, body: PermissionChange, idempotencyKey: string) =>
        request<PermissionReceipt>(`/api/v1/admin/accounts/${pathId(accountId)}/permissions/revoke`, {
            method: 'POST',
            body,
            idempotencyKey,
        }),
}
