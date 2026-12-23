import { mount } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { nextTick } from 'vue'

import App from '@/App.vue'
import StatePanel from '@/components/StatePanel.vue'
import TerrainCanvas from '@/components/TerrainCanvas.vue'
import { isNavEntryActive, resolveSectionKey } from '@/data/navigation'
import { TERRAIN_PRESETS, buildTerrainModel, findTerrainSummit, traceContours } from '@/lib/contours'
import { router } from '@/router'

describe('C2-12 测绘等高线与分区导航', () => {
    it('等值线追踪为三组预设生成有效归一化路径与最高点', () => {
        for (const preset of TERRAIN_PRESETS) {
            const model = buildTerrainModel(preset, 32)
            const levels = traceContours(model, 8)
            expect(levels.length).toBe(8)
            expect(levels.some((l) => l.paths.length > 0)).toBe(true)
            for (const level of levels) {
                for (const path of level.paths) {
                    for (const [x, y] of path) {
                        expect(x).toBeGreaterThanOrEqual(-1.001)
                        expect(x).toBeLessThanOrEqual(1.001)
                        expect(y).toBeGreaterThanOrEqual(-1.001)
                        expect(y).toBeLessThanOrEqual(1.001)
                    }
                }
            }
            const [sx, sy] = findTerrainSummit(model)
            expect(sx).toBeGreaterThanOrEqual(-1)
            expect(sx).toBeLessThanOrEqual(1)
            expect(sy).toBeGreaterThanOrEqual(-1)
            expect(sy).toBeLessThanOrEqual(1)
        }
    })

    it('分区解析正确归类门户、学者与管理路径', () => {
        expect(resolveSectionKey('/')).toBe('portal')
        expect(resolveSectionKey('/search')).toBe('portal')
        expect(resolveSectionKey('/stats')).toBe('portal')
        expect(resolveSectionKey('/scholars/S002')).toBe('scholar')
        expect(resolveSectionKey('/claim/status')).toBe('scholar')
        expect(resolveSectionKey('/profile/manage')).toBe('scholar')
        expect(resolveSectionKey('/admin/collection')).toBe('admin')
        expect(isNavEntryActive('/scholars', '/scholars/S002')).toBe(true)
        expect(isNavEntryActive('/claim', '/claim/status')).toBe(false)
    })

    it('TerrainCanvas 支持切换测绘预设并更新标签', async () => {
        const wrapper = mount(TerrainCanvas)
        expect(wrapper.text()).toContain('学科聚落')
        const tabs = wrapper.findAll('[role="tab"]')
        expect(tabs.length).toBe(3)
        await tabs[1].trigger('click')
        expect(tabs[1].attributes('aria-selected')).toBe('true')
        expect(wrapper.text()).toContain('知识流域')
    })

    it('StatePanel 加载态使用统一轨道条', () => {
        const wrapper = mount(StatePanel, {
            props: { kind: 'loading', title: '正在加载' },
        })
        expect(wrapper.find('.loading-track').exists()).toBe(true)
        expect(wrapper.attributes('aria-busy')).toBe('true')
    })
})

describe('C2-12 全局壳层与快捷键交互', () => {
    let wrapper: ReturnType<typeof mount> | null = null

    beforeEach(async () => {
        if (typeof window.matchMedia !== 'function') {
            Object.defineProperty(window, 'matchMedia', {
                writable: true,
                value: () => ({ matches: false, addEventListener: () => {}, removeEventListener: () => {} }),
            })
        }
        document.documentElement.setAttribute('data-theme', 'light')
        await router.push('/')
        await router.isReady()
        wrapper = mount(App, {
            global: {
                plugins: [createPinia(), router],
                stubs: { Teleport: true },
            },
        })
    })

    afterEach(() => {
        wrapper?.unmount()
        wrapper = null
    })

    it('顶栏包含三分区切换且移除全局虚构样例横幅', () => {
        expect(wrapper!.find('.section-switcher').text()).toContain('门户')
        expect(wrapper!.find('.section-switcher').text()).toContain('学者')
        expect(wrapper!.find('.section-switcher').text()).toContain('管理')
        expect(wrapper!.find('.demo-banner').exists()).toBe(false)
        expect(wrapper!.find('.site-footer').text()).not.toContain('未连接业务服务')
    })

    it('按 ? 打开快捷键面板、Esc 关闭、T 切换主题、数字键切换分区', async () => {
        document.dispatchEvent(new KeyboardEvent('keydown', { key: '?' }))
        await nextTick()
        expect(wrapper!.find('[role="dialog"]').exists()).toBe(true)
        expect(wrapper!.find('[role="dialog"]').text()).toContain('键盘快捷键与手势说明')

        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
        await nextTick()
        expect(wrapper!.find('[role="dialog"]').exists()).toBe(false)

        document.dispatchEvent(new KeyboardEvent('keydown', { key: 't' }))
        await nextTick()
        expect(document.documentElement.getAttribute('data-theme')).toBe('dark')

        document.dispatchEvent(new KeyboardEvent('keydown', { key: '3' }))
        await vi.waitFor(() => {
            expect(router.currentRoute.value.path).toBe('/admin/collection')
        })

        document.dispatchEvent(new KeyboardEvent('keydown', { key: ']' }))
        await vi.waitFor(() => {
            expect(router.currentRoute.value.path).toBe('/admin/claims')
        })
    })
})
