import { computed, shallowRef } from 'vue'
import type {
    AuthSession, OutputDetail, OutputSearch, OutputSearchQuery, OutputSupplement, OutputSummary,
    Page, PortalCompleteness, PortalListQuery, RelatedOutputs, ScholarCard, ScholarPortal,
    ScholarSearch, ScholarSearchQuery, SourceCompleteness, Suggestion, TimelinePage,
} from './contracts'

type QueryValue = string | number | readonly (string | number)[] | undefined
type RequestResult<T> = { data: T; headers: Headers }
type RequestOptions = { method?: 'GET' | 'POST'; body?: object; headers?: HeadersInit; signal?: AbortSignal }
type ErrorDetail = { field: string; reason: string }
type Envelope<T> = { code: number; message: string; traceId: string; data?: T; details?: ErrorDetail[] }

declare global {
    interface Window { __SCHOLARIS_RUNTIME__?: { gatewayBase?: string } }
}

/** 网关错误保留 HTTP 状态、契约业务码和追踪标识，页面据此区分不同失败。 */
export class GatewayError extends Error {
    constructor(public readonly status: number, public readonly code: number | null,
        public readonly traceId: string | null, message: string, public readonly details: ErrorDetail[] = []) {
        super(message)
    }
}

export function encodeQuery(query: Readonly<Record<string, QueryValue>>): string {
    const params = new URLSearchParams()
    for (const [name, value] of Object.entries(query)) {
        if (Array.isArray(value)) value.forEach((item) => params.append(name, String(item)))
        else if (value !== undefined) params.set(name, String(value))
    }
    const encoded = params.toString()
    return encoded ? '?' + encoded : ''
}

const resource = (kind: 'scholars' | 'outputs', id: string) =>
    '/api/v1/' + kind + '/' + encodeURIComponent(id)
const runtimeBase = () => (typeof window !== 'undefined' ? window.__SCHOLARIS_RUNTIME__?.gatewayBase : undefined) ?? ''

/** 网关是唯一浏览器数据入口。令牌只保存在此页面实例内，刷新中多个请求共享一次 Cookie 轮换。 */
export function createGatewayClient(base = runtimeBase(), transport: typeof fetch = (...args) => fetch(...args)) {
    const session = shallowRef<AuthSession | null>(null)
    const accessRevision = shallowRef(0)
    let sessionVersion = 0
    let refreshing: { version: number; request: Promise<void> } | undefined
    let invalidated: { version: number; error: GatewayError } | undefined
    let signingOut: Promise<void> | undefined

    async function http<T>(path: string, options: RequestOptions = {}, token?: string): Promise<RequestResult<T>> {
        const headers = new Headers(options.headers)
        headers.set('Accept', 'application/json')
        if (token) headers.set('Authorization', 'Bearer ' + token)
        if (options.body) headers.set('Content-Type', 'application/json')
        let response: Response
        try {
            response = await transport(base.replace(/\/$/, '') + path, {
                method: options.method ?? 'GET',
                signal: options.signal,
                headers,
                credentials: 'include',
                body: options.body ? JSON.stringify(options.body) : undefined,
            })
        } catch (error) {
            if (options.signal?.aborted || (error instanceof Error && error.name === 'AbortError')) throw error
            throw new GatewayError(0, null, null, '无法连接网关')
        }
        const payload = await response.json().catch(() => null) as Envelope<T> | null
        const traceId = typeof payload?.traceId === 'string' ? payload.traceId : response.headers.get('X-Trace-Id')
        if (!response.ok || payload?.code !== 0 || !('data' in payload)) {
            const details = Array.isArray(payload?.details) ? payload.details.filter((detail) =>
                typeof detail?.field === 'string' && typeof detail?.reason === 'string') : []
            throw new GatewayError(response.status, typeof payload?.code === 'number' ? payload.code : null,
                traceId, typeof payload?.message === 'string' ? payload.message : '网关响应无法读取', details)
        }
        return { data: payload.data as T, headers: response.headers }
    }

    function refresh(version: number, csrfToken: string): Promise<void> {
        if (refreshing?.version === version) return refreshing.request
        const request = http<AuthSession>('/api/v1/auth/refresh', {
            method: 'POST', headers: { 'X-CSRF-Token': csrfToken },
        }).then(({ data }) => {
            if (sessionVersion === version) session.value = data
        }).catch((error: unknown) => {
            if (sessionVersion === version && error instanceof GatewayError && [401, 403].includes(error.status)) {
                const expired = new GatewayError(401, 40101, error.traceId, '会话已失效，请重新登录')
                invalidated = { version, error: expired }
                session.value = null
                throw expired
            }
            throw error
        }).finally(() => {
            if (refreshing?.version === version) refreshing = undefined
        })
        refreshing = { version, request }
        return request
    }

    async function read<T>(path: string, signal?: AbortSignal): Promise<RequestResult<T>> {
        const version = sessionVersion
        const before = signingOut ? null : session.value
        const inSameSession = async (token?: string) => {
            const result = await http<T>(path, { signal }, token)
            if (sessionVersion !== version || (before && signingOut)) {
                throw new GatewayError(401, null, null, '会话已切换')
            }
            return result
        }
        try {
            return await inSameSession(before?.accessToken)
        } catch (error) {
            if (!(error instanceof GatewayError) || error.status !== 401 || !before || signingOut ||
                sessionVersion !== version || signal?.aborted) throw error
            if (!session.value) throw invalidated?.version === version ? invalidated.error : error
            if (before.accessToken === session.value.accessToken) await refresh(version, session.value.csrfToken)
            if (!session.value || signingOut || sessionVersion !== version || signal?.aborted) throw error
            return inSameSession(session.value.accessToken)
        }
    }

    async function signIn(username: string, password: string) {
        if (signingOut) await signingOut.catch(() => undefined)
        const version = ++sessionVersion
        invalidated = undefined
        session.value = null
        const { data } = await http<AuthSession>('/api/v1/auth/login', { method: 'POST', body: { username, password } })
        if (sessionVersion === version) {
            session.value = data
            accessRevision.value++
        }
        return data.identity
    }

    function signOut() {
        if (signingOut) return signingOut
        signingOut = Promise.resolve().then(async () => {
            if (refreshing) await refreshing.request.catch(() => undefined)
            const previous = session.value
            if (previous) {
                await http<unknown>('/api/v1/auth/logout', {
                    method: 'POST', headers: { 'X-CSRF-Token': previous.csrfToken },
                })
            }
            // 服务端确认撤销后清理会话。临时故障时保留 CSRF 值，允许重新退出。
            ++sessionVersion
            invalidated = undefined
            session.value = null
            accessRevision.value++
        }).finally(() => { signingOut = undefined })
        return signingOut
    }

    return {
        identity: computed(() => session.value?.identity ?? null),
        accessRevision: computed(() => accessRevision.value), signIn, signOut,
        searchOutputs: (query: OutputSearchQuery, signal?: AbortSignal) =>
            read<OutputSearch>('/api/v1/search/outputs' + encodeQuery({ ...query }), signal),
        searchScholars: (query: ScholarSearchQuery, signal?: AbortSignal) =>
            read<ScholarSearch>('/api/v1/search/scholars' + encodeQuery({ ...query }), signal),
        suggestSearch: (prefix: string, signal?: AbortSignal) =>
            read<Suggestion[]>('/api/v1/search/suggest' + encodeQuery({ prefix, limit: 8 }), signal),
        getScholarPortal: (id: string, signal?: AbortSignal) =>
            read<ScholarPortal>(resource('scholars', id), signal),
        listScholarOutputs: (id: string, query: PortalListQuery, signal?: AbortSignal) =>
            read<Page<OutputSummary>>(resource('scholars', id) + '/outputs' + encodeQuery({ ...query }), signal),
        getScholarTimeline: (id: string, query: PortalListQuery, signal?: AbortSignal) =>
            read<TimelinePage>(resource('scholars', id) + '/timeline' + encodeQuery({ ...query }), signal),
        listScholarCoauthors: (id: string, query: { page: number; size: number; snapshotId?: string }, signal?: AbortSignal) =>
            read<ScholarCard[]>(resource('scholars', id) + '/coauthors' + encodeQuery(query), signal),
        getPortalCompleteness: (id: string, signal?: AbortSignal) =>
            read<PortalCompleteness>(resource('scholars', id) + '/completeness', signal),
        getOutput: (id: string, signal?: AbortSignal) =>
            read<OutputDetail>(resource('outputs', id), signal),
        getRelatedOutputs: (id: string, signal?: AbortSignal) =>
            read<RelatedOutputs>(resource('outputs', id) + '/related', signal),
        getOutputSupplement: (id: string, signal?: AbortSignal) =>
            read<OutputSupplement>(resource('outputs', id) + '/supplement', signal),
        getSourceCompleteness: (id: string, signal?: AbortSignal) =>
            read<SourceCompleteness>(resource('outputs', id) + '/source-completeness', signal),
    }
}
export const gateway = createGatewayClient()
