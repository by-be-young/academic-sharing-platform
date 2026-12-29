import { nextTick, ref } from 'vue'
import type { RouteLocationRaw } from 'vue-router'

import { handleNavigationError } from './navigationRecovery'

/**
 * L3 共享元素过渡（浏览器原生 View Transitions）。
 *
 * 列表项点击后把同一 data-vt 键的源图形（类型方章 / 学者缩写圈）平滑变形到详情页目标图形；
 * 浏览器不支持、用户开启减少动效或目标在时限内未出现时，退回现有 120ms + 240ms 页面过渡，
 * 不阻塞导航，也不改变业务路由与契约。过渡只使用浏览器合成属性，不参与布局计算。
 */

/** 当前是否处于共享元素过渡中；App.vue 据此暂停 Vue 的 out-in 过渡，避免双重动画。 */
export const sharedVTActive = ref(false)

/** 共享元素名称必须全页唯一，同一时刻只允许一组共享元素。 */
export const SHARED_VT_NAME = 'asp-shared'

/** 目标元素最晚等待时间：接口慢于该时限时直接以普通淡入收尾，不让旧页停留过久。 */
const TARGET_TIMEOUT = 600

type ViewTransitionLike = {
    finished: Promise<void>
    ready?: Promise<void>
    updateCallbackDone?: Promise<void>
    skipTransition?: () => void
}

type DocumentWithVT = Document & {
    startViewTransition?: (update: () => void | Promise<void>) => ViewTransitionLike
}

/** 目标图形是否可在当前浏览器与用户偏好下启用。 */
export function canUseSharedViewTransition(): boolean {
    if (typeof document === 'undefined') return false
    if (typeof (document as DocumentWithVT).startViewTransition !== 'function') return false
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return false
    return !window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/** data-vt 值为内部受控键（如 output:900001），仍转义一次，避免将来接入外部编号时破坏选择器。 */
function attrSelector(key: string): string {
    const escaped = key.replace(/\\/g, '\\\\').replace(/"/g, '\\"')
    return `[data-vt="${escaped}"]`
}

function nodesFor(key: string, exclude?: Set<HTMLElement>): HTMLElement[] {
    return Array.from(document.querySelectorAll<HTMLElement>(attrSelector(key))).filter(
        (node) => !exclude?.has(node),
    )
}

function mark(key: string, exclude?: Set<HTMLElement>): void {
    for (const node of nodesFor(key, exclude)) node.style.viewTransitionName = SHARED_VT_NAME
}

function unmark(key: string, onlyNamed = true): void {
    for (const node of nodesFor(key)) {
        if (!onlyNamed || node.style.viewTransitionName === SHARED_VT_NAME) node.style.viewTransitionName = ''
    }
}

/** 清掉可能残留在旧 DOM 上的名称，避免刷新或中断后出现重复 view-transition-name。 */
export function clearSharedViewTransition(): void {
    if (typeof document === 'undefined') return
    for (const node of document.querySelectorAll<HTMLElement>('[data-vt]')) {
        if (node.style.viewTransitionName === SHARED_VT_NAME) node.style.viewTransitionName = ''
    }
}

/**
 * 等新页面目标图形出现：oldNodes 是导航前列表里的节点，Transition 离场期间仍在 DOM，
 * 必须排除它们，否则会把旧节点误当目标并提前结束等待。
 */
function waitForTarget(key: string, oldNodes: Set<HTMLElement>, timeout = TARGET_TIMEOUT): Promise<void> {
    const findTarget = (): HTMLElement | undefined => nodesFor(key, oldNodes).find((node) => node.isConnected)
    if (findTarget()) return Promise.resolve()
    return new Promise((resolve) => {
        let settled = false
        const finish = (): void => {
            if (settled) return
            settled = true
            observer.disconnect()
            window.clearTimeout(timer)
            resolve()
        }
        const observer = new MutationObserver(() => {
            if (findTarget()) finish()
        })
        const timer = window.setTimeout(finish, timeout)
        observer.observe(document.body, { childList: true, subtree: true })
    })
}

/**
 * 以共享元素方式执行一次导航。
 * 条件不满足时直接执行 navigate；导航抛错或目标缺失时正常结束并清理内联样式，
 * 分片加载失败交给导航恢复模块整页打开目标路由，避免点击无反应。
 */
export async function navigateShared(
    key: string,
    navigate: () => Promise<unknown>,
    target?: RouteLocationRaw,
): Promise<void> {
    const start = (document as DocumentWithVT).startViewTransition
    if (!canUseSharedViewTransition() || typeof start !== 'function') {
        try {
            await navigate()
        } catch (error) {
            handleNavigationError(error, target)
        }
        return
    }

    clearSharedViewTransition()
    const oldNodes = new Set(nodesFor(key))
    mark(key)
    sharedVTActive.value = true
    document.documentElement.classList.add('vt-shared')

    let transition: ViewTransitionLike | null = null
    let navigationError: unknown = null
    try {
        transition = start.call(document, async () => {
            try {
                await navigate()
            } catch (error) {
                navigationError = error
                throw error
            }
            await nextTick()
            await waitForTarget(key, oldNodes)
            for (const node of oldNodes) node.style.viewTransitionName = ''
            unmark(key)
            mark(key, oldNodes)
        })
        await transition.finished
    } catch {
        // 过渡被浏览器跳过或导航取消时不影响页面已到达的目标状态；分片加载失败单独恢复
        transition?.skipTransition?.()
        if (navigationError !== null) handleNavigationError(navigationError, target)
    } finally {
        for (const node of oldNodes) node.style.viewTransitionName = ''
        unmark(key, false)
        clearSharedViewTransition()
        sharedVTActive.value = false
        document.documentElement.classList.remove('vt-shared')
    }
}