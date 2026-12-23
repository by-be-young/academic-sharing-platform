/**
 * 共用画布基座 composable：负责 DPR 缩放、容器尺寸监听、主题令牌读取与减弱动效偏好。
 * 供首页地形等高线画布与统计分析网络图等可视化组件共同使用，保证绘制风格与主题切换一致。
 */
import { onMounted, onUnmounted, ref, type Ref } from 'vue'

export interface CanvasPalette {
    paper: string
    panel: string
    ink: string
    inkMuted: string
    line: string
    lineStrong: string
    signal: string
    info: string
    accentLime: string
}

export function readCanvasPalette(): CanvasPalette {
    if (typeof window === 'undefined' || typeof getComputedStyle !== 'function') {
        return {
            paper: '#f3f3f0',
            panel: '#ffffff',
            ink: '#17181a',
            inkMuted: '#63656a',
            line: '#d3d3cc',
            lineStrong: '#17181a',
            signal: '#ffd600',
            info: '#2660ce',
            accentLime: '#cedc46',
        }
    }
    const styles = getComputedStyle(document.documentElement)
    const get = (name: string, fallback: string) => styles.getPropertyValue(name).trim() || fallback
    return {
        paper: get('--asp-paper', '#f3f3f0'),
        panel: get('--asp-panel', '#ffffff'),
        ink: get('--asp-ink', '#17181a'),
        inkMuted: get('--asp-ink-muted', '#63656a'),
        line: get('--asp-line', '#d3d3cc'),
        lineStrong: get('--asp-line-strong', '#17181a'),
        signal: get('--asp-signal', '#ffd600'),
        info: get('--asp-info', '#2660ce'),
        accentLime: get('--asp-accent-lime', '#cedc46'),
    }
}

export interface CanvasSurfaceOptions {
    /** 每次尺寸、主题或主动重绘时调用 */
    onDraw: (ctx: CanvasRenderingContext2D, width: number, height: number, palette: CanvasPalette) => void
}

export function useCanvasSurface(
    canvasRef: Ref<HTMLCanvasElement | null>,
    options: CanvasSurfaceOptions,
) {
    const size = ref({ width: 0, height: 0 })
    const reducedMotion = ref(false)
    let resizeObserver: ResizeObserver | null = null
    let themeObserver: MutationObserver | null = null
    let rafId = 0

    function drawNow(): void {
        const canvas = canvasRef.value
        if (!canvas) return
        const rect = canvas.getBoundingClientRect()
        const width = Math.max(1, Math.round(rect.width || canvas.clientWidth || 640))
        const height = Math.max(1, Math.round(rect.height || canvas.clientHeight || 320))
        size.value = { width, height }

        let ctx: CanvasRenderingContext2D | null = null
        try {
            ctx = canvas.getContext('2d')
        } catch {
            ctx = null
        }
        if (!ctx) return

        const dpr = Math.min(window.devicePixelRatio || 1, 2)
        const targetW = Math.round(width * dpr)
        const targetH = Math.round(height * dpr)
        if (canvas.width !== targetW || canvas.height !== targetH) {
            canvas.width = targetW
            canvas.height = targetH
        }
        ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
        options.onDraw(ctx, width, height, readCanvasPalette())
    }

    function requestDraw(): void {
        if (typeof window === 'undefined') return
        if (rafId) cancelAnimationFrame(rafId)
        rafId = requestAnimationFrame(() => {
            rafId = 0
            drawNow()
        })
    }

    onMounted(() => {
        if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
            const media = window.matchMedia('(prefers-reduced-motion: reduce)')
            reducedMotion.value = media.matches
        }

        const canvas = canvasRef.value
        if (canvas && typeof ResizeObserver !== 'undefined') {
            resizeObserver = new ResizeObserver(() => requestDraw())
            resizeObserver.observe(canvas)
        }

        if (typeof MutationObserver !== 'undefined' && typeof document !== 'undefined') {
            themeObserver = new MutationObserver(() => requestDraw())
            themeObserver.observe(document.documentElement, {
                attributes: true,
                attributeFilter: ['data-theme'],
            })
        }

        drawNow()
    })

    onUnmounted(() => {
        if (rafId) cancelAnimationFrame(rafId)
        resizeObserver?.disconnect()
        themeObserver?.disconnect()
    })

    return {
        size,
        reducedMotion,
        requestDraw,
        drawNow,
    }
}
