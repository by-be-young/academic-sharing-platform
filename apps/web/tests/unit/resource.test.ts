import { effectScope, nextTick, ref } from 'vue'
import { describe, expect, it, vi } from 'vitest'
import { GatewayError } from '../../src/api/gateway'
import { useGatewayResource } from '../../src/composables/useGatewayResource'

describe('页面请求状态', () => {
    it('可区分成功空结果和失败，并在重试时保留待查询值', async () => {
        const submitted = ref('保留原条件')
        const load = vi.fn<(value: string) => Promise<string[]>>()
            .mockRejectedValueOnce(new GatewayError(503, 50301, 'remote-1', '暂时不可用'))
            .mockResolvedValueOnce([])
        const scope = effectScope()
        try {
            const resource = scope.run(() => useGatewayResource(() => {
                const value = submitted.value
                return () => load(value)
            }))!
            await vi.waitFor(() => expect(resource.error.value?.status).toBe(503))
            resource.reload()
            await vi.waitFor(() => expect(resource.data.value).toEqual([]))
            expect(load.mock.calls).toEqual([['保留原条件'], ['保留原条件']])
        } finally { scope.stop() }
    })

    it('局部 403 保留主页面成功内容', async () => {
        const scope = effectScope()
        try {
            const [main, panel] = scope.run(() => [
                useGatewayResource(() => async () => '公开成果正文'),
                useGatewayResource(() => async () => { throw new GatewayError(403, 40301, 'panel-403', '禁止') }),
            ])!
            await vi.waitFor(() => expect(panel.error.value?.traceId).toBe('panel-403'))
            expect(main.data.value).toBe('公开成果正文')
        } finally { scope.stop() }
    })

    it('保留刷新前的成功内容，权限收回时清除旧内容', async () => {
        const scope = effectScope()
        const load = vi.fn<() => Promise<string>>()
            .mockResolvedValueOnce('已显示的门户')
            .mockRejectedValueOnce(new GatewayError(503, 50301, 'panel-503', '暂时不可用'))
            .mockRejectedValueOnce(new GatewayError(403, 40301, 'panel-403', '权限已收回'))
        try {
            const resource = scope.run(() => useGatewayResource(() => load))!
            await vi.waitFor(() => expect(resource.data.value).toBe('已显示的门户'))
            resource.refresh()
            expect(resource.refreshing.value).toBe(true)
            expect(resource.data.value).toBe('已显示的门户')
            await vi.waitFor(() => expect(resource.refreshError.value?.traceId).toBe('panel-503'))
            expect(resource.data.value).toBe('已显示的门户')
            resource.refresh()
            await vi.waitFor(() => expect(resource.error.value?.traceId).toBe('panel-403'))
            expect(resource.data.value).toBeUndefined()
        } finally { scope.stop() }
    })

    it('忽略筛选变化后迟到的旧请求', async () => {
        const key = ref('old')
        const scope = effectScope()
        let resolveOld: (value: string) => void = () => undefined
        let signal: AbortSignal | undefined
        try {
            const resource = scope.run(() => useGatewayResource(() => {
                const value = key.value
                return (current) => {
                    if (value !== 'old') return Promise.resolve(value)
                    signal = current
                    return new Promise<string>((resolve) => { resolveOld = resolve })
                }
            }))!
            await nextTick()
            key.value = 'new'
            await vi.waitFor(() => expect(resource.data.value).toBe('new'))
            expect(signal?.aborted).toBe(true)
            resolveOld('old')
            await Promise.resolve()
            expect(resource.data.value).toBe('new')
        } finally { scope.stop() }
    })
})
