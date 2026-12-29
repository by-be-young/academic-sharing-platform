import { afterEach, describe, expect, it } from 'vitest'

import {
    decideChunkRecovery,
    handleNavigationError,
    isChunkLoadError,
    resetNavigationRecovery,
    showReloadNotice,
} from '@/composables/navigationRecovery'

describe('发布窗口期导航恢复', () => {
    afterEach(() => {
        resetNavigationRecovery()
        document.body.innerHTML = ''
        window.sessionStorage.clear()
    })

    it('识别各浏览器与 Vite 的动态导入失败文案', () => {
        expect(isChunkLoadError(new TypeError('Failed to fetch dynamically imported module: https://example.test/assets/a.js'))).toBe(true)
        expect(isChunkLoadError(new TypeError('error loading dynamically imported module'))).toBe(true)
        expect(isChunkLoadError(new TypeError('Importing a module script failed.'))).toBe(true)
        expect(isChunkLoadError(new Error('Loading chunk 42 failed'))).toBe(true)
        expect(isChunkLoadError(new Error('Unable to preload CSS for /assets/a.css'))).toBe(true)
        const named = new Error('boom')
        named.name = 'ChunkLoadError'
        expect(isChunkLoadError(named)).toBe(true)
    })

    it('普通导航错误不触发恢复', () => {
        expect(isChunkLoadError(new Error('network'))).toBe(false)
        expect(isChunkLoadError(new Error('AbortError'))).toBe(false)
        expect(handleNavigationError(new Error('network'))).toBe(false)
        expect(document.getElementById('scholaris-resource-notice')).toBeNull()
    })

    it('保护窗口内只提示刷新，不重复整页跳转', () => {
        const now = Date.now()
        window.sessionStorage.setItem('scholaris:chunk-reload-at', String(now))
        expect(decideChunkRecovery(now, now)).toBe('notice')
        expect(decideChunkRecovery(now - 15_000, now)).toBe('reload')
        expect(handleNavigationError(new TypeError('Failed to fetch dynamically imported module: /assets/a.js'))).toBe(true)
        const notice = document.getElementById('scholaris-resource-notice')
        expect(notice?.getAttribute('role')).toBe('alert')
        expect(notice?.querySelector('button')?.textContent).toBe('刷新页面')
        // 重复失败不叠加提示节点
        showReloadNotice()
        expect(document.querySelectorAll('#scholaris-resource-notice').length).toBe(1)
    })
})