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
 * 学科分面展示名：
 * - OpenAlex 26 个学科字段（OA-F11 至 OA-F36）使用其中文译名；
 * - OA-LIFE/PHYS/HEALTH/SOC 是四个领域大类，加“（大类）”与同名字段区分（如 OA-F33 社会科学）；
 * - 旧演示口径的 0812/0701/0805 保留兼容中文名；
 * - 线上合成数据的 SYN-Fxx 显示为“学科方向 NN”，不映射成真实学科名称；
 * - 未知编码回退原编码，不凭空编造中文名。
 */
const FIELD_LABEL: Record<string, string> = {
    '0812': '计算机科学与技术',
    '0701': '数学',
    '0805': '材料科学与工程',
    'OA-F11': '农业与生物科学',
    'OA-F12': '艺术与人文',
    'OA-F13': '生物化学、遗传学与分子生物学',
    'OA-F14': '商业、管理与会计',
    'OA-F15': '化学工程',
    'OA-F16': '化学',
    'OA-F17': '计算机科学',
    'OA-F18': '决策科学',
    'OA-F19': '地球与行星科学',
    'OA-F20': '经济学、计量经济学与金融',
    'OA-F21': '能源',
    'OA-F22': '工程',
    'OA-F23': '环境科学',
    'OA-F24': '免疫学与微生物学',
    'OA-F25': '材料科学',
    'OA-F26': '数学',
    'OA-F27': '医学',
    'OA-F28': '神经科学',
    'OA-F29': '护理学',
    'OA-F30': '药理学、毒理学与药剂学',
    'OA-F31': '物理学与天文学',
    'OA-F32': '心理学',
    'OA-F33': '社会科学',
    'OA-F34': '兽医学',
    'OA-F35': '口腔医学',
    'OA-F36': '健康职业',
    'OA-LIFE': '生命科学（大类）',
    'OA-PHYS': '物理科学（大类）',
    'OA-HEALTH': '健康科学（大类）',
    'OA-SOC': '社会科学（大类）',
    'OA-SOCIAL': '社会科学（大类）',
    'UNCLASSIFIED': '未分类',
    'OA-LIFE': '生命科学',
    'OA-PHYS': '物理科学',
    'OA-HEALTH': '健康科学',
    'OA-SOC': '社会科学',
    'OA-F11': '农业与生物科学',
    'OA-F12': '艺术与人文',
    'OA-F13': '生物化学、遗传学与分子生物学',
    'OA-F14': '商业、管理与会计',
    'OA-F15': '化学工程',
    'OA-F16': '化学',
    'OA-F17': '计算机科学',
    'OA-F18': '决策科学',
    'OA-F19': '地球与行星科学',
    'OA-F20': '经济学、计量经济学与金融',
    'OA-F21': '能源',
    'OA-F22': '工程',
    'OA-F23': '环境科学',
    'OA-F24': '免疫学与微生物学',
    'OA-F25': '材料科学',
    'OA-F26': '数学',
    'OA-F27': '医学',
    'OA-F28': '神经科学',
    'OA-F29': '护理',
    'OA-F30': '药理学、毒理学与药剂学',
    'OA-F31': '物理学与天文学',
    'OA-F32': '心理学',
    'OA-F33': '社会科学（二级）',
    'OA-F34': '兽医学',
    'OA-F35': '口腔医学',
    'OA-F36': '健康相关专业',
}

export function fieldLabel(value: string): string {
    const normalized = value.trim().toUpperCase()
    if (FIELD_LABEL[normalized]) return FIELD_LABEL[normalized]
    const synthetic = /^SYN-F(\d{2})$/.exec(normalized)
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
