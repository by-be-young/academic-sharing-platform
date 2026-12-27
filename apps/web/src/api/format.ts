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

/**
 * 学科分面展示名：演示口径的旧学科码使用中文名，线上合成数据的 SYN-Fxx 显示为“学科方向 NN”，
 * 不把没有依据的合成编码映射成真实学科名称；未分类单列。
 */
const FIELD_LABEL: Record<string, string> = {
    '0812': '计算机科学与技术',
    '0701': '数学',
    '0805': '材料科学与工程',
    'UNCLASSIFIED': '未分类',
}

export function fieldLabel(value: string): string {
    if (FIELD_LABEL[value]) return FIELD_LABEL[value]
    const synthetic = /^SYN-F(\d{2})$/i.exec(value)
    if (synthetic) return `学科方向 ${synthetic[1]}`
    return value
}

/** 千分位展示数字；缺失值显示“—”，避免把未加载误写成 0。 */
export function formatCount(value: number | null | undefined): string {
    return typeof value === 'number' && Number.isFinite(value) ? value.toLocaleString('en-US') : '—'
}

/**
 * 统计指标展示：预测值、误差等可能是浮点长尾（如 170.3333333333334），
 * 统一最多保留一位小数并去掉无效尾零，避免长数字撑破图表、卡片与表格。
 */
export function formatMetric(value: number | null | undefined, digits = 1): string {
    if (typeof value !== 'number' || !Number.isFinite(value)) return '—'
    const factor = 10 ** digits
    const rounded = Math.round((value + Number.EPSILON) * factor) / factor
    return rounded.toLocaleString('en-US', { maximumFractionDigits: digits })
}

/**
 * 度中心度是 0–1 的小数：展示保留 4 位并去掉无效尾零；
 * 极小的非零值改用 3 位有效数字，避免显示成 0 或出现超长小数。
 */
export function formatDegree(value: number | null | undefined): string {
    if (typeof value !== 'number' || !Number.isFinite(value)) return '—'
    if (value === 0) return '0'
    const fixed = Math.abs(value) >= 0.0001 ? value.toFixed(4) : value.toPrecision(3)
    return fixed.replace(/\.?0+$/, '')
}

/** 快照编号通常为 60+ 字符的摘要串：元信息胶囊只展示首尾，完整值由 title 提供。 */
export function shortSnapshotId(value: string | null | undefined): string {
    if (!value) return '—'
    if (value.length <= 12) return value
    return `${value.slice(0, 5)}…${value.slice(-5)}`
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
