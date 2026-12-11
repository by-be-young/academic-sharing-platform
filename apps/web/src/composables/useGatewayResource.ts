import { computed, ref, shallowRef, watchEffect } from 'vue'
import { GatewayError } from '@/api/gateway'

export type LoadState<T> =
    | { state: 'idle' | 'loading' }
    | { state: 'ready'; value: T }
    | { state: 'error'; error: GatewayError }

/** 每个页面区域独立请求。路由切换和重试使旧请求失效，防止迟到的结果覆盖新条件。 */
export function useGatewayResource<T>(source: () => ((signal: AbortSignal) => Promise<T>) | null) {
    const state = shallowRef<LoadState<T>>({ state: 'idle' })
    const refreshing = ref(false)
    const refreshError = shallowRef<GatewayError>()
    let load: ((signal: AbortSignal) => Promise<T>) | null = null
    let controller: AbortController | undefined

    watchEffect((onCleanup) => {
        load = source()
        onCleanup(() => controller?.abort())
        if (load) run(load, false)
        else {
            state.value = { state: 'idle' }
            refreshing.value = false
            refreshError.value = undefined
        }
    })

    function run(fetcher: (signal: AbortSignal) => Promise<T>, preserve: boolean) {
        controller?.abort()
        controller = new AbortController()
        const { signal } = controller
        const keeping = preserve && state.value.state === 'ready'
        refreshing.value = keeping
        refreshError.value = undefined
        if (!keeping) state.value = { state: 'loading' }
        // 将 transport 调用留在异步队列，watchEffect 只依赖页面显式提供的请求条件。
        void Promise.resolve().then(() => {
            signal.throwIfAborted()
            return fetcher(signal)
        }).then((value) => {
            if (!signal.aborted) state.value = { state: 'ready', value }
        }).catch((reason: unknown) => {
            if (signal.aborted) return
            const error = reason instanceof GatewayError ? reason : new GatewayError(0, null, null, '暂时无法加载')
            if (keeping && ![401, 403, 404].includes(error.status)) {
                refreshError.value = error
            } else {
                state.value = { state: 'error', error }
            }
        }).finally(() => {
            if (!signal.aborted) refreshing.value = false
        })
    }

    return {
        state,
        data: computed(() => state.value.state === 'ready' ? state.value.value : undefined),
        error: computed(() => state.value.state === 'error' ? state.value.error : undefined),
        loading: computed(() => state.value.state === 'loading'),
        refreshing, refreshError,
        reload: () => { if (load) run(load, false) },
        refresh: () => { if (load) run(load, true) },
    }
}
