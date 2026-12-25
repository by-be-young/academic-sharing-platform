import { shallowReactive } from 'vue'
import { ApiError } from './client'

/**
 * 各板块独立读取，切换筛选后丢弃迟到的响应。
 * 默认每次读取先清空旧数据；传入 `{ keep: true }` 时保留上一份数据并在读取期间维持展示，
 * 供统计域在重新查询时标记「更新中」而不是把面板清空成骨架。
 */
export function usePanel<A extends unknown[], T>(
    read: (...args: A) => Promise<T>,
    options: { keep?: boolean } = {},
) {
    const state = shallowReactive<{ data?: T; message: string; loading: boolean }>({ message: '', loading: false })
    let sequence = 0
    function clear() {
        sequence++
        state.data = undefined
        state.message = ''
        state.loading = false
    }
    async function load(...args: A) {
        sequence++
        const current = sequence
        if (!options.keep) state.data = undefined
        state.message = ''
        state.loading = true
        try {
            const data = await read(...args)
            if (current === sequence) state.data = data
        } catch (error) {
            if (current !== sequence) return
            if (!options.keep) state.data = undefined
            state.message = error instanceof ApiError && error.isForbidden ? '403 · 无权查看此项'
                : error instanceof ApiError ? error.message : '读取失败，请重试'
        } finally {
            if (current === sequence) state.loading = false
        }
    }
    return Object.assign(state, { load, clear })
}