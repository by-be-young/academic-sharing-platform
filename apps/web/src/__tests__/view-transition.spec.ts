import { afterEach, describe, expect, it, vi } from 'vitest'

import { resetNavigationRecovery } from '@/composables/navigationRecovery'
import {
    SHARED_VT_NAME,
    canUseSharedViewTransition,
    clearSharedViewTransition,
    navigateShared,
    sharedVTActive,
} from '@/composables/viewTransition'

function setMatchMedia(reduce: boolean): void {
    Object.defineProperty(window, 'matchMedia', {
        configurable: true,
        writable: true,
        value: vi.fn().mockReturnValue({ matches: reduce }),
    })
}

function setStartViewTransition(value: unknown): void {
    Object.defineProperty(document, 'startViewTransition', {
        configurable: true,
        writable: true,
        value,
    })
}

describe('L3 共享元素过渡', () => {
    afterEach(() => {
        setStartViewTransition(undefined)
        clearSharedViewTransition()
        resetNavigationRecovery()
        window.sessionStorage.clear()
        sharedVTActive.value = false
        document.body.innerHTML = ''
        document.documentElement.classList.remove('vt-shared')
        vi.restoreAllMocks()
    })

    it('浏览器不支持 View Transitions 时直接导航', async () => {
        setMatchMedia(false)
        expect(canUseSharedViewTransition()).toBe(false)
        const navigate = vi.fn().mockResolvedValue(undefined)
        await navigateShared('output:1', navigate)
        expect(navigate).toHaveBeenCalledTimes(1)
        expect(sharedVTActive.value).toBe(false)
    })

    it('用户开启减少动效时直接导航，不启动视图过渡', async () => {
        setMatchMedia(true)
        const start = vi.fn()
        setStartViewTransition(start)
        const navigate = vi.fn().mockResolvedValue(undefined)
        await navigateShared('output:1', navigate)
        expect(start).not.toHaveBeenCalled()
        expect(navigate).toHaveBeenCalledTimes(1)
        expect(sharedVTActive.value).toBe(false)
    })

    it('源图形带共享名启动过渡，目标图形接管共享名并在结束后清理', async () => {
        setMatchMedia(false)
        const source = document.createElement('span')
        source.dataset.vt = 'output:1'
        document.body.append(source)

        let sourceNameAtStart = ''
        let activeDuringNavigate = false
        let targetNameAfterUpdate = ''
        let sourceStillInDom = true
        const target = document.createElement('span')
        target.dataset.vt = 'output:1'

        const navigate = vi.fn(async () => {
            activeDuringNavigate = sharedVTActive.value
            source.remove()
            sourceStillInDom = source.isConnected
            document.body.append(target)
        })

        const start = vi.fn((update: () => void | Promise<void>) => {
            sourceNameAtStart = source.style.viewTransitionName
            const updated = Promise.resolve().then(update)
            const finished = updated.then(() => {
                targetNameAfterUpdate = target.style.viewTransitionName
            })
            return { finished, skipTransition: vi.fn() }
        })
        setStartViewTransition(start)

        await navigateShared('output:1', navigate)

        expect(start).toHaveBeenCalledTimes(1)
        expect(sourceNameAtStart).toBe(SHARED_VT_NAME)
        expect(activeDuringNavigate).toBe(true)
        expect(sourceStillInDom).toBe(false)
        expect(targetNameAfterUpdate).toBe(SHARED_VT_NAME)
        expect(sharedVTActive.value).toBe(false)
        expect(document.documentElement.classList.contains('vt-shared')).toBe(false)
        expect(target.style.viewTransitionName).toBe('')
        expect(source.style.viewTransitionName).toBe('')
    })

    it('过渡被跳过或导航抛错后仍清理共享状态', async () => {
        setMatchMedia(false)
        const source = document.createElement('span')
        source.dataset.vt = 'scholar:1'
        document.body.append(source)
        const navigate = vi.fn().mockRejectedValue(new Error('network'))
        const start = vi.fn((update: () => void | Promise<void>) => {
            const run = Promise.resolve().then(update)
            return {
                finished: run.then(() => Promise.reject(new Error('aborted'))),
                skipTransition: vi.fn(),
            }
        })
        setStartViewTransition(start)

        await expect(navigateShared('scholar:1', navigate)).resolves.toBeUndefined()
        expect(navigate).toHaveBeenCalledTimes(1)
        expect(sharedVTActive.value).toBe(false)
        expect(document.documentElement.classList.contains('vt-shared')).toBe(false)
        expect(source.style.viewTransitionName).toBe('')
    })

    it('分片加载失败时给出恢复提示，而不是静默吞掉', async () => {
        setMatchMedia(false)
        window.sessionStorage.setItem('scholaris:chunk-reload-at', String(Date.now()))
        const navigate = vi.fn().mockRejectedValue(new TypeError('Failed to fetch dynamically imported module: /assets/OutputView-x.js'))
        const start = vi.fn((update: () => void | Promise<void>) => {
            const run = Promise.resolve().then(update)
            return {
                finished: run.then(() => Promise.reject(new TypeError('Failed to fetch dynamically imported module'))),
                skipTransition: vi.fn(),
            }
        })
        setStartViewTransition(start)

        await navigateShared('output:9', navigate, { name: 'output-detail', params: { id: '9' } })
        expect(document.getElementById('scholaris-resource-notice')).not.toBeNull()
        expect(sharedVTActive.value).toBe(false)
    })

    it('同一键只标记一个源元素，已有共享名会被清理', () => {
        document.body.innerHTML = '<span data-vt="output:2" style="view-transition-name: asp-shared"></span><span data-vt="output:3" style="view-transition-name: asp-shared"></span>'
        clearSharedViewTransition()
        expect(document.querySelectorAll('[style*="view-transition-name"]').length).toBe(0)
    })
})