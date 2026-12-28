import { inject, type ComputedRef, type InjectionKey } from 'vue'
import type { LocationQuery, LocationQueryRaw } from 'vue-router'

import type { OutputType } from '@/api/contract'
import type { Scope } from '@/api/statistics'
import type { IconName } from '@/components/icons'

/**
 * 统计域共享范围状态：范围条把条件写入 URL 查询参数，四个子页从注入状态读取。
 * 查询参数沿用旧统计页的 field/scholar，并新增 yearFrom/yearTo/institutionId/type；
 * tick 只在每次「查询」或清除条件时递增，用于同值重查也触发刷新。
 */
export const OUTPUT_TYPES = ['paper', 'patent', 'project', 'award'] as const

/** 成果类型与自绘图标的一一对应，供芯片与图例复用。 */
export const OUTPUT_ICONS: Record<OutputType, IconName> = {
    paper: 'paper',
    patent: 'patent',
    project: 'project',
    award: 'award',
}

export interface StatsState {
    field: string
    yearFrom?: number
    yearTo?: number
    institutionId?: string
    scholar: string
    type: OutputType | ''
    tick: number
}

/** 范围条编辑中的表单值；年份保留输入文本，提交时再校验为整数。 */
export interface StatsForm {
    field: string
    yearFrom: string
    yearTo: string
    institutionId: string
    scholar: string
}

export type StatsFilterSection = 'field' | 'year' | 'institution' | 'scholar'
export const STATS_SCOPE_KEY: InjectionKey<ComputedRef<StatsState>> = Symbol('stats-scope')
export const STATS_ADVANCED_KEY: InjectionKey<(section?: StatsFilterSection) => void> = Symbol('stats-advanced')
/** 默认示例学者的可读姓名；仅来自线上成果作者，未匹配到姓名时子页回退显示编号。 */
export const STATS_SCHOLAR_NAME_KEY: InjectionKey<ComputedRef<string>> = Symbol('stats-scholar-name')

export function useStatsScope(): ComputedRef<StatsState> {
    const scope = inject(STATS_SCOPE_KEY)
    if (!scope) throw new Error('useStatsScope 只能在统计外壳内使用')
    return scope
}

function first(value: unknown): string {
    if (Array.isArray(value)) return first(value[0])
    return typeof value === 'string' ? value.trim() : ''
}

function parseYear(value: unknown): number | undefined {
    const text = first(value)
    if (!/^\d{1,4}$/.test(text)) return undefined
    const year = Number(text)
    return year >= 1 && year <= 9999 ? year : undefined
}

/** 从路由查询参数还原范围，非法年份与未知类型按缺省处理，避免向接口发送脏值。 */
export function parseStatsQuery(query: LocationQuery): StatsState {
    const type = first(query.type)
    return {
        field: first(query.field),
        yearFrom: parseYear(query.yearFrom),
        yearTo: parseYear(query.yearTo),
        institutionId: first(query.institutionId) || undefined,
        scholar: first(query.scholar),
        type: (OUTPUT_TYPES as readonly string[]).includes(type) ? (type as OutputType) : '',
        tick: 0,
    }
}

export function formOf(state: StatsState): StatsForm {
    return {
        field: state.field,
        yearFrom: state.yearFrom ? String(state.yearFrom) : '',
        yearTo: state.yearTo ? String(state.yearTo) : '',
        institutionId: state.institutionId ?? '',
        scholar: state.scholar,
    }
}

/** 范围写入地址栏与子页链接；空值不落 URL，保持链接可读。 */
export function toStatsQuery(
    state: Pick<StatsState, 'field' | 'yearFrom' | 'yearTo' | 'institutionId' | 'scholar' | 'type'>,
): LocationQueryRaw {
    const query: LocationQueryRaw = {}
    if (state.field) query.field = state.field
    if (state.yearFrom) query.yearFrom = String(state.yearFrom)
    if (state.yearTo) query.yearTo = String(state.yearTo)
    if (state.institutionId) query.institutionId = state.institutionId
    if (state.scholar) query.scholar = state.scholar
    if (state.type) query.type = state.type
    return query
}

/** 比较两份范围是否等价（忽略刷新计数）。 */
export function statsKey(state: Pick<StatsState, 'field' | 'yearFrom' | 'yearTo' | 'institutionId' | 'scholar' | 'type'>): string {
    return JSON.stringify(toStatsQuery(state))
}

/** 范围转为统计接口的 Scope；领域为空时不发请求。 */
export function scopeOf(state: StatsState): Scope | null {
    if (!state.field) return null
    return {
        field: state.field,
        yearFrom: state.yearFrom,
        yearTo: state.yearTo,
        institutionId: state.institutionId,
    }
}