/** 契约字段的展示格式化：只做纯展示，不改变口径。 */
import type { DatePrecision, OutputType, RelatedDate } from './contract'

const TYPE_LABEL: Record<OutputType, string> = {
    paper: '论文',
    patent: '专利',
    project: '项目',
    award: '获奖',
}

export function typeLabel(type: OutputType): string {
    return TYPE_LABEL[type] ?? type
}

/** 契约 RelatedDate：year/month/day 原样展示；unknown 显示“日期未知”，不补造月日。 */
export function formatRelatedDate(date: RelatedDate | null | undefined): string {
    if (!date || date.precision === 'unknown' || !date.value) return '日期未知'
    return date.value
}

export function precisionLabel(precision: DatePrecision): string {
    return { year: '年', month: '月', day: '日', unknown: '未知' }[precision] ?? '未知'
}

/** 板块数据时间只展示到分钟，避免误解为精确采集时刻。 */
export function formatAsOf(asOf: string | null): string {
    if (!asOf) return '—'
    const parsed = new Date(asOf)
    if (Number.isNaN(parsed.getTime())) return asOf
    const pad = (value: number): string => String(value).padStart(2, '0')
    return `${parsed.getUTCFullYear()}-${pad(parsed.getUTCMonth() + 1)}-${pad(parsed.getUTCDate())} ${pad(parsed.getUTCHours())}:${pad(parsed.getUTCMinutes())} UTC`
}

/** 作者摘要：超过三位显示“等 N 人”，与列表密度一致。 */
export function authorLine(names: string[]): string {
    if (names.length === 0) return '作者未详'
    if (names.length <= 3) return names.join('、')
    return `${names.slice(0, 3).join('、')} 等 ${names.length} 人`
}
