/**
 * 全局键盘快捷键与横向手势导航 composable。
 * 按键分发与输入法合成隔离逻辑借鉴自 YHMX (MIT License) 的 `src/app.js`。
 */
import { readonly, ref } from 'vue'
import type { Router } from 'vue-router'

import { NAV_SECTIONS, isNavEntryActive, resolveSectionKey } from '@/data/navigation'
import { useTheme } from '@/composables/useTheme'

export interface ShortcutItem {
    key: string
    label: string
    description: string
}

export const SHORTCUT_LIST: readonly ShortcutItem[] = [
    { key: '?', label: '快捷键说明', description: '打开或关闭当前快捷键与手势说明面板' },
    { key: 'T', label: '明暗主题', description: '在测绘亮色与暗色主题之间切换' },
    { key: '/', label: '站内检索', description: '聚焦当前检索框，或跳转到成果检索页' },
    { key: '1 / 2 / 3', label: '分区切换', description: '快速进入门户（1）、学者（2）、管理（3）分区' },
    { key: '[ / ]', label: '同区翻页', description: '在当前分区内的相邻页面之间前后切换' },
    { key: 'Esc', label: '关闭 / 失焦', description: '关闭当前弹层或菜单，或退出输入框焦点' },
]

const helpOpen = ref(false)
const drawerOpen = ref(false)
let mounted = false

export function useShortcutOverlay() {
    return {
        helpOpen: readonly(helpOpen),
        drawerOpen: readonly(drawerOpen),
        openHelp: () => {
            helpOpen.value = true
            drawerOpen.value = false
        },
        closeHelp: () => {
            helpOpen.value = false
        },
        toggleHelp: () => {
            helpOpen.value = !helpOpen.value
            if (helpOpen.value) drawerOpen.value = false
        },
        setDrawerOpen: (next: boolean) => {
            drawerOpen.value = next
            if (next) helpOpen.value = false
        },
        closeAll: () => {
            helpOpen.value = false
            drawerOpen.value = false
        },
    }
}

/** 在当前分区内按方向切换上一个/下一个页面 */
export function stepInSection(router: Router, delta: -1 | 1): boolean {
    const currentPath = router.currentRoute.value.path
    const sectionKey = resolveSectionKey(currentPath)
    const section = NAV_SECTIONS.find((s) => s.key === sectionKey)
    if (!section || section.items.length === 0) return false

    const idx = section.items.findIndex((item) => isNavEntryActive(item.to, currentPath))
    const baseIdx = idx >= 0 ? idx : 0
    const nextIdx = (baseIdx + delta + section.items.length) % section.items.length
    const target = section.items[nextIdx]
    if (target && target.to !== currentPath) {
        void router.push(target.to)
        return true
    }
    return false
}

export function mountGlobalShortcuts(router: Router): () => void {
    if (typeof window === 'undefined' || mounted) return () => {}
    mounted = true
    const { toggleTheme } = useTheme()

    const onKeyDown = (e: KeyboardEvent): void => {
        if (e.metaKey || e.ctrlKey || e.altKey || e.defaultPrevented || e.isComposing || e.keyCode === 229) {
            return
        }

        const target = e.target as HTMLElement | null
        const inEditable = Boolean(
            target?.closest?.('textarea, input:not([type=checkbox]):not([type=range]), select, [contenteditable]'),
        )

        if (e.key === 'Escape') {
            if (helpOpen.value) {
                e.preventDefault()
                helpOpen.value = false
                return
            }
            if (drawerOpen.value) {
                e.preventDefault()
                drawerOpen.value = false
                return
            }
            if (inEditable && target && typeof target.blur === 'function') {
                e.preventDefault()
                target.blur()
            }
            return
        }

        if (inEditable) return

        const key = e.key.toLowerCase()
        if (e.key === '?' && !e.repeat) {
            e.preventDefault()
            helpOpen.value = !helpOpen.value
            if (helpOpen.value) drawerOpen.value = false
            return
        }

        if (helpOpen.value) return

        if (key === 't' && !e.repeat) {
            e.preventDefault()
            toggleTheme()
            return
        }

        if (e.key === '/' && !e.repeat) {
            e.preventDefault()
            const searchInput = document.querySelector<HTMLInputElement>(
                '#home-query, #search-query, input[type="search"]',
            )
            if (searchInput) {
                searchInput.focus()
            } else {
                void router.push('/search')
            }
            return
        }

        if (key === '1' || key === '2' || key === '3') {
            const section = NAV_SECTIONS.find((s) => s.shortcut === key)
            if (section) {
                e.preventDefault()
                void router.push(section.defaultTo)
            }
            return
        }

        if (e.key === '[' || e.key === ']') {
            e.preventDefault()
            stepInSection(router, e.key === '[' ? -1 : 1)
        }
    }

    let touchStartX = 0
    let touchStartY = 0
    let touchEligible = false

    const onTouchStart = (e: TouchEvent): void => {
        if (e.touches.length !== 1 || helpOpen.value || drawerOpen.value) {
            touchEligible = false
            return
        }
        const target = e.target as HTMLElement | null
        if (target?.closest?.('.table-scroll, input, textarea, select, canvas, .network-figure')) {
            touchEligible = false
            return
        }
        touchEligible = true
        touchStartX = e.touches[0].clientX
        touchStartY = e.touches[0].clientY
    }

    const onTouchEnd = (e: TouchEvent): void => {
        if (!touchEligible || e.changedTouches.length !== 1) return
        touchEligible = false
        const dx = e.changedTouches[0].clientX - touchStartX
        const dy = e.changedTouches[0].clientY - touchStartY
        if (Math.abs(dx) > 72 && Math.abs(dx) > Math.abs(dy) * 1.5) {
            stepInSection(router, dx > 0 ? -1 : 1)
        }
    }

    document.addEventListener('keydown', onKeyDown)
    document.addEventListener('touchstart', onTouchStart, { passive: true })
    document.addEventListener('touchend', onTouchEnd, { passive: true })

    return () => {
        mounted = false
        document.removeEventListener('keydown', onKeyDown)
        document.removeEventListener('touchstart', onTouchStart)
        document.removeEventListener('touchend', onTouchEnd)
    }
}
