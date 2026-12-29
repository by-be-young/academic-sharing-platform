import type { RouteLocationRaw, Router } from 'vue-router'

/**
 * 发布窗口期导航恢复：线上按内容哈希分包发布，若用户页签停留在旧 index.html，
 * 点击懒加载路由会因旧分片已被替换而报 "Failed to fetch dynamically imported module"。
 * 这里统一识别分片加载失败：首次直接整页打开目标地址（拿到新 index 与新分片），
 * 短时间内再次失败则提示手动刷新，避免刷新死循环。
 */

/** 同一页签两次自动恢复的最短间隔；整页重载后若仍失败，改为提示而不是再次跳转。 */
const RELOAD_GUARD_MS = 15_000
const RELOAD_MARK_KEY = 'scholaris:chunk-reload-at'
const NOTICE_ID = 'scholaris-resource-notice'

let routerRef: Router | null = null
let installed = false
let recovering = false
let memoryMark = 0

/** 判断是否为懒加载分片/样式加载失败（Chrome、Firefox、Safari 与旧内核的常见文案）。 */
export function isChunkLoadError(error: unknown): boolean {
    if (typeof error === 'object' && error !== null && (error as { name?: unknown }).name === 'ChunkLoadError') return true
    const text = [
        error instanceof Error ? error.message : String(error ?? ''),
        typeof error === 'object' && error !== null ? String((error as { cause?: unknown }).cause ?? '') : '',
    ].join(' ')
    return /Failed to fetch dynamically imported module|error loading dynamically imported module|Importing a module script failed|Loading chunk [\w-]+ failed|Unable to preload CSS|Failed to load module script/i.test(
        text,
    )
}

/** 纯判定：距上次自动恢复超过保护窗口才允许再次整页跳转，否则只提示刷新。 */
export function decideChunkRecovery(lastAttemptAt: number, now: number): 'reload' | 'notice' {
    return now - lastAttemptAt < RELOAD_GUARD_MS ? 'notice' : 'reload'
}

function readMark(): number {
    try {
        return Number(window.sessionStorage.getItem(RELOAD_MARK_KEY)) || 0
    } catch {
        return memoryMark
    }
}

function writeMark(at: number): void {
    memoryMark = at
    try {
        window.sessionStorage.setItem(RELOAD_MARK_KEY, String(at))
    } catch {
        // 隐私模式禁用存储时退回内存标记
    }
}

function clearMark(): void {
    memoryMark = 0
    try {
        window.sessionStorage.removeItem(RELOAD_MARK_KEY)
    } catch {
        // 同上
    }
}

function removeNotice(): void {
    document.getElementById(NOTICE_ID)?.remove()
}

/** 无法自动恢复时给出可见提示，避免“点按钮没反应”。 */
export function showReloadNotice(message = '页面资源已更新，当前页面已过期，请刷新后继续访问。'): void {
    if (document.getElementById(NOTICE_ID)) return
    const box = document.createElement('div')
    box.id = NOTICE_ID
    box.setAttribute('role', 'alert')
    box.style.cssText =
        'position:fixed;left:50%;bottom:24px;transform:translateX(-50%);z-index:9999;display:flex;align-items:center;gap:12px;padding:12px 16px;border:1px solid #1f1f1d;border-radius:6px;background:#1f1f1d;color:#f7f5ee;font:14px/1.5 system-ui,-apple-system,"Segoe UI",sans-serif;box-shadow:0 8px 28px rgba(0,0,0,.22);max-width:min(92vw,560px)'
    const text = document.createElement('span')
    text.textContent = message
    const button = document.createElement('button')
    button.type = 'button'
    button.textContent = '刷新页面'
    button.style.cssText =
        'flex:none;padding:4px 12px;border:1px solid #f7f5ee;border-radius:4px;background:transparent;color:inherit;font:inherit;cursor:pointer'
    button.addEventListener('click', () => window.location.reload())
    box.append(text, button)
    document.body.append(box)
}

function navigateOrReload(to?: RouteLocationRaw): void {
    if (to && routerRef) {
        const href = routerRef.resolve(to).href
        if (href) {
            window.location.assign(href)
            return
        }
    }
    window.location.reload()
}

/** 处理一次分片加载失败：首跳整页到目标路由（或刷新当前页），保护窗口内重复失败改为提示。 */
export function recoverFromChunkError(to?: RouteLocationRaw): void {
    if (recovering) return
    recovering = true
    const now = Date.now()
    if (decideChunkRecovery(readMark(), now) === 'notice') {
        showReloadNotice()
        return
    }
    writeMark(now)
    navigateOrReload(to)
}

/** router.onError 与 navigateShared 的共同入口；非分片错误不拦截。 */
export function handleNavigationError(error: unknown, to?: RouteLocationRaw): boolean {
    if (!isChunkLoadError(error)) return false
    recoverFromChunkError(to)
    return true
}

let preloadTimer = 0
function onPreloadError(): void {
    if (recovering) return
    // 不调用 preventDefault：保留原始异常让路由 onError 带着目标地址处理；
    // 若错误不来自路由懒加载，稍后再按当前页刷新兜底。
    window.clearTimeout(preloadTimer)
    preloadTimer = window.setTimeout(() => {
        if (!recovering) recoverFromChunkError()
    }, 100)
}

function onUnhandledRejection(event: PromiseRejectionEvent): void {
    if (!isChunkLoadError(event.reason)) return
    event.preventDefault()
    if (!recovering) recoverFromChunkError()
}

/**
 * 挂载到应用启动阶段（须在 app.use(router) 触发首屏导航之前）：
 * 监听路由异步组件加载失败与 Vite 预加载失败；成功导航后清除保护标记并收起提示。
 */
export function installNavigationRecovery(router: Router): void {
    routerRef = router
    router.onError((error, to) => {
        handleNavigationError(error, to)
    })
    router.afterEach((_to, _from, failure) => {
        if (failure) return
        recovering = false
        clearMark()
        removeNotice()
    })
    if (installed) return
    installed = true
    window.addEventListener('vite:preloadError', onPreloadError)
    window.addEventListener('unhandledrejection', onUnhandledRejection)
}

/** 仅测试使用：清空模块内状态与提示节点。 */
export function resetNavigationRecovery(): void {
    recovering = false
    memoryMark = 0
    window.clearTimeout(preloadTimer)
    try {
        window.sessionStorage.removeItem(RELOAD_MARK_KEY)
    } catch {
        // 忽略不可用存储
    }
    removeNotice()
}