/**
 * 无条件浏览的合法兜底条件。
 * 检索契约规定关键词与过滤条件至少一项，否则返回 40001；四类合法成果类型的 OR 覆盖全部成果
 * （含年份未知的成果），与首页概览及类型、学科分面同口径，仅在请求中携带，不写入地址栏。
 */
export const BROWSE_TYPES = ['paper', 'patent', 'project', 'award'] as const

/** 需要浏览结果时使用的排序：无条件默认按时间展示最近归档。 */
export const BROWSE_SORT = 'recency' as const
