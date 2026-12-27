import { onBeforeUnmount, onMounted, ref } from 'vue'

/**
 * 图表容器实测尺寸：SVG 按容器真实像素宽高绘制，viewBox 与渲染尺寸保持 1:1，
 * 这样桌面宽屏不会把 13px 标签放大成 24px，375 宽也不必用横向滚动裁切年份。
 * 测试环境没有布局时退回 640×250 设计尺寸。
 */
export function useChartBox(fallbackWidth = 640, fallbackHeight = 250) {
    const frame = ref<HTMLElement | null>(null)
    const width = ref(fallbackWidth)
    const height = ref(fallbackHeight)
    let observer: ResizeObserver | null = null

    function sync(): void {
        const el = frame.value
        if (!el) return
        const rect = el.getBoundingClientRect()
        if (rect.width >= 240) width.value = Math.round(rect.width)
        if (rect.height >= 180) height.value = Math.round(rect.height)
    }

    onMounted(() => {
        sync()
        if (typeof ResizeObserver !== 'undefined') {
            observer = new ResizeObserver(sync)
            if (frame.value) observer.observe(frame.value)
        }
        window.addEventListener('resize', sync)
    })

    onBeforeUnmount(() => {
        observer?.disconnect()
        observer = null
        window.removeEventListener('resize', sync)
    })

    return { frame, width, height }
}