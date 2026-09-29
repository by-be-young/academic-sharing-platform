<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue'

const props = withDefaults(defineProps<{ to: number; duration?: number }>(), {
    duration: 900,
})

const el = ref<HTMLElement | null>(null)
const display = ref('0')

const format = (n: number): string => Math.round(n).toLocaleString('en-US')

let raf = 0
let started = false

function run(): void {
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
        display.value = format(props.to)
        return
    }

    const t0 = performance.now()
    const step = (now: number): void => {
        const p = Math.min(1, (now - t0) / props.duration)
        const eased = 1 - Math.pow(1 - p, 3)
        display.value = format(props.to * eased)
        if (p < 1) raf = requestAnimationFrame(step)
    }
    raf = requestAnimationFrame(step)
}

onMounted(() => {
    const node = el.value
    if (!node) return

    // 与 v-reveal 同理：父级带 clip-path 时 IntersectionObserver 会失效，改用位置判断
    const check = (): void => {
        if (started) return
        const rect = node.getBoundingClientRect()
        if (rect.top < window.innerHeight * 0.92 && rect.bottom > 0) {
            started = true
            run()
            window.removeEventListener('scroll', check)
            window.removeEventListener('resize', check)
        }
    }

    window.addEventListener('scroll', check, { passive: true })
    window.addEventListener('resize', check)
    check()
})

onBeforeUnmount(() => cancelAnimationFrame(raf))
</script>

<template>
    <!-- 数字使用等宽数字，滚动时不会产生横向抖动 -->
    <span ref="el" class="metric-value num">{{ display }}</span>
</template>
