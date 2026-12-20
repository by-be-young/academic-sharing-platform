import { shallowReactive } from 'vue'
import { ApiError } from './client'

/** 各板块独立读取，切换筛选后丢弃迟到的响应。 */
export function usePanel<A extends unknown[], T>(read: (...args: A) => Promise<T>) {
    const state = shallowReactive<{ data?: T; message: string; loading: boolean }>({ message: '', loading: false })
    let sequence = 0
    function clear() {
        sequence++
        state.data = undefined
        state.message = ''
        state.loading = false
    }
    async function load(...args: A) {
        clear()
        const current = sequence
        state.loading = true
        try {
            const data = await read(...args)
            if (current === sequence) state.data = data
        } catch (error) {
            if (current !== sequence) return
            state.message = error instanceof ApiError && error.isForbidden ? '403 · 无权查看此项'
                : error instanceof ApiError ? error.message : '读取失败，请重试'
        } finally {
            if (current === sequence) state.loading = false
        }
    }
    return Object.assign(state, { load, clear })
}
