import { onBeforeUnmount, onMounted, ref, type Ref } from 'vue'

/**
 * 顶部滚动进度（0–100）与「已滚动」标记。
 * 只读写 transform / width，不触发重排。
 */
export function useScrollProgress(): { progress: Ref<number>; scrolled: Ref<boolean> } {
    const progress = ref(0)
    const scrolled = ref(false)
    let ticking = false

    function update(): void {
        const doc = document.documentElement
        const max = doc.scrollHeight - window.innerHeight
        progress.value = max > 0 ? Math.min(100, Math.max(0, (window.scrollY / max) * 100)) : 0
        scrolled.value = window.scrollY > 24
        ticking = false
    }

    function onScroll(): void {
        if (ticking) return
        ticking = true
        requestAnimationFrame(update)
    }

    onMounted(() => {
        window.addEventListener('scroll', onScroll, { passive: true })
        window.addEventListener('resize', onScroll)
        update()
    })

    onBeforeUnmount(() => {
        window.removeEventListener('scroll', onScroll)
        window.removeEventListener('resize', onScroll)
    })

    return { progress, scrolled }
}

/** 每秒刷新的 UTC 时钟（ISO-8601 / UTC 是本项目的统一时间口径） */
export function useUtcClock(): Ref<string> {
    const text = ref('--:--:--')
    let timer: number | undefined

    const tick = (): void => {
        const d = new Date()
        const p = (n: number): string => String(n).padStart(2, '0')
        text.value = `${p(d.getUTCHours())}:${p(d.getUTCMinutes())}:${p(d.getUTCSeconds())}`
    }

    onMounted(() => {
        tick()
        timer = window.setInterval(tick, 1000)
    })

    onBeforeUnmount(() => {
        if (timer !== undefined) window.clearInterval(timer)
    })

    return text
}
