import type { RelatedDate } from './contracts'

/** 与真实日期精度一致，缺失日期在界面中单列。 */
export function displayDate(date: RelatedDate | undefined) {
    return date?.value ?? '日期未提供'
}

export function displayUtc(value: string | null) {
    return value?.replace('T', ' ').replace(/Z$/, ' UTC') ?? '时间未提供'
}

export function publicExternalUrl(value: string) {
    try {
        const url = new URL(value)
        return ['http:', 'https:'].includes(url.protocol) && !url.username && !url.password ? url.href : null
    } catch {
        return null
    }
}

/** 只接受站内返回地址，默认回到该页面所属的列表。 */
export function localReturn(value: unknown, fallback: string) {
    if (typeof value !== 'string' || !value.startsWith('/') || value.startsWith('//') || value.includes('\\') ||
        /[\u0000-\u001f\u007f]/.test(value)) return fallback
    return value
}
