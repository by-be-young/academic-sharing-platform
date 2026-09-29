import type { Directive } from 'vue'

type RevealEl = HTMLElement

const pending = new Set<RevealEl>()
let ticking = false

const prefersReduced = (): boolean =>
    window.matchMedia('(prefers-reduced-motion: reduce)').matches

function check(): void {
    const line = window.innerHeight * 0.88

    pending.forEach((el) => {
        const rect = el.getBoundingClientRect()
        if (rect.top < line && rect.bottom > 0) {
            el.classList.add('in')
            pending.delete(el)
        }
    })

    ticking = false
}

function schedule(): void {
    if (ticking) return
    ticking = true
    requestAnimationFrame(check)
}

/**
 * v-reveal —— 方向性裁剪揭示（clip-path: inset() 动画）。
 *
 * 注意：这里刻意不使用 IntersectionObserver。
 * 元素自身带 clip-path 时，Chromium 会把它判定为「与视口不相交」，
 * 回调永远不会触发，导致揭示动画死锁（元素永久不可见）。
 * getBoundingClientRect() 不受 clip-path 影响，因此改用位置判断。
 *
 * 用法：<div v-reveal>…</div>　或　<div v-reveal="2">…</div>（2 = 延迟档位 ×90ms）
 */
export const revealDirective: Directive<RevealEl, number | undefined> = {
    mounted(el, binding) {
        el.classList.add('reveal')

        if (binding.value) {
            el.style.transitionDelay = `${binding.value * 90}ms`
        }

        if (prefersReduced()) {
            el.classList.add('in')
            return
        }

        pending.add(el)
        schedule()
    },
    unmounted(el) {
        pending.delete(el)
    },
}

/** 在应用启动时调用一次，绑定全局滚动/尺寸监听 */
export function mountRevealListeners(): void {
    window.addEventListener('scroll', schedule, { passive: true })
    window.addEventListener('resize', schedule)
    window.addEventListener('load', schedule)
    schedule()
}
