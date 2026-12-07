import type { LocationQuery } from 'vue-router'
import { outputTypes, type OutputSearch, type OutputSearchQuery, type OutputType, type ScholarSearchQuery, type ScholarSort } from './contracts'

const typeValues = outputTypes.map((item) => item.value)
export const outputFacets = ['type', 'field', 'year', 'institutionId'] as const
export type Selection<T> = { state: 'idle' | 'invalid' } | { state: 'ready'; query: T }

export function one(query: LocationQuery, key: string) {
    const value = query[key]
    return typeof value === 'string' ? value : ''
}
export function many(query: LocationQuery, key: string) {
    const value = query[key]
    const values = Array.isArray(value) ? value : [value]
    return [...new Set(values.flatMap((item) => item?.trim() ? [item.trim()] : []))]
}
/** 页面约定用 inst 记录可分享的机构筛选，网关契约使用 institutionId。 */
export const institutionsIn = (query: LocationQuery) =>
    query.inst === undefined ? many(query, 'institutionId') : many(query, 'inst')
const repeated = (query: LocationQuery, keys: string[]) => keys.some((key) => Array.isArray(query[key]))
const integer = (value: string, fallback: number) => /^[1-9]\d*$/.test(value) ? Number(value) : value ? NaN : fallback
const opaqueId = /^[A-Za-z0-9_-]{1,64}$/

export function outputSelection(query: LocationQuery): Selection<OutputSearchQuery> {
    const q = one(query, 'q').trim()
    const type = many(query, 'type')
    const field = many(query, 'field')
    const institutionId = institutionsIn(query)
    const year = one(query, 'year')
    const fromValue = one(query, 'yearFrom') || year
    const toValue = one(query, 'yearTo') || year
    const yearFrom = fromValue ? integer(fromValue, 0) : undefined
    const yearTo = toValue ? integer(toValue, 0) : undefined
    const sort = one(query, 'sort') || 'relevance'
    const cursor = one(query, 'cursor')
    const page = integer(one(query, 'page'), 1)
    const size = Math.min(integer(one(query, 'size'), 20), 100)
    if (repeated(query, ['q', 'year', 'yearFrom', 'yearTo', 'sort', 'page', 'size', 'cursor']) ||
        type.some((item) => !typeValues.includes(item as OutputType)) ||
        institutionId.some((item) => !opaqueId.test(item)) ||
        (yearFrom !== undefined && !(yearFrom >= 1 && yearFrom <= 9999)) ||
        (yearTo !== undefined && !(yearTo >= 1 && yearTo <= 9999)) ||
        (yearFrom !== undefined && yearTo !== undefined && yearFrom > yearTo) ||
        !(size >= 1) || !Number.isSafeInteger(page) ||
        (cursor && query.page !== undefined) || (!cursor && page * size > 10_000)) {
        return { state: 'invalid' }
    }
    if (!q && !type.length && !field.length && !institutionId.length && !yearFrom && !yearTo) {
        return { state: 'idle' }
    }
    return { state: 'ready', query: {
        q: q || undefined, type: type as OutputType[], field, institutionId, yearFrom, yearTo,
        sort, size, facets: [...outputFacets],
        ...(cursor ? { cursor } : { page }),
    } }
}

export function scholarSelection(query: LocationQuery): Selection<ScholarSearchQuery> {
    const q = one(query, 'q').trim()
    const field = many(query, 'field')
    const institutionId = institutionsIn(query)
    const sort = one(query, 'sort') || 'relevance'
    const page = integer(one(query, 'page'), 1)
    const size = Math.min(integer(one(query, 'size'), 20), 100)
    if (repeated(query, ['q', 'sort', 'page', 'size']) || institutionId.some((item) => !opaqueId.test(item)) ||
        !['relevance', 'name'].includes(sort) || !Number.isSafeInteger(page) || !(size >= 1)) {
        return { state: 'invalid' }
    }
    return q ? { state: 'ready', query: { q, field, institutionId, sort: sort as ScholarSort, page, size,
        facets: ['field', 'institutionId'] } } : { state: 'idle' }
}

/** 普通页优先展示页码。越过查询窗口时按后端返回的 opaque 游标继续。 */
export function nextOutputPage(result: OutputSearch): { page: string } | { cursor: string } | undefined {
    if (result.page === null) return result.nextCursor ? { cursor: result.nextCursor } : undefined
    if (result.page * result.size >= result.total) return undefined
    if ((result.page + 1) * result.size <= 10_000) return { page: String(result.page + 1) }
    return result.nextCursor ? { cursor: result.nextCursor } : undefined
}
