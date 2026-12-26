/**
 * 无条件浏览的合法兜底条件。
 * 检索契约规定关键词与过滤条件至少一项，否则返回 40001；yearFrom=1 覆盖全部有年份的成果，
 * 仅在请求中携带，不写入地址栏。年份未知的成果仍可通过关键词、类型或学科条件命中。
 */
export const BROWSE_YEAR_FROM = 1

/** 需要浏览结果时使用的排序：无条件默认按时间展示最近归档。 */
export const BROWSE_SORT = 'recency' as const