<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useTheme } from '@/composables/useTheme'
import { drawTerrain } from './terrain'

const props = defineProps<{ scene: number }>()
const { theme } = useTheme()
const canvas = ref<HTMLCanvasElement>()
const initial = 36
const bearing = ref(initial)
const zoom = ref(false)
const sliderActive = ref(false)
let drag: { x: number; y: number; cx: number; cy: number; angle: number; bearing: number } | undefined
let frame = 0
let observer: ResizeObserver | undefined

// 画布分辨率跟随实际显示宽度与设备像素比（封顶 2 倍），小尺寸显示时不再固定按 1520×1080 全量绘制。
function fit(): void {
    const el = canvas.value
    if (!el) return
    const width = el.clientWidth
    if (!width) return
    const ratio = Math.min(window.devicePixelRatio || 1, 2) * (zoom.value ? 1.28 : 1)
    const nextWidth = Math.max(320, Math.round(width * ratio))
    const nextHeight = Math.round(nextWidth * 540 / 760)
    if (el.width === nextWidth && el.height === nextHeight) return
    el.width = nextWidth
    el.height = nextHeight
}

// 只在视角、学科、主题或尺寸变化时重绘，静置时不运行渲染循环。
function render() {
    cancelAnimationFrame(frame)
    frame = requestAnimationFrame(() => {
        if (!canvas.value) return
        fit()
        drawTerrain(canvas.value, props.scene, bearing.value * Math.PI / 180, !!drag || sliderActive.value)
    })
}
function rotate(angle: number) {
    bearing.value = ((angle % 360) + 360) % 360
}
function reset() {
    rotate(initial)
    zoom.value = false
}
function start(event: PointerEvent) {
    if (event.pointerType === 'touch' || event.button !== 0) return
    const el = canvas.value
    if (!el) return
    el.setPointerCapture(event.pointerId)
    const rect = el.getBoundingClientRect()
    const cx = rect.left + rect.width * 0.5
    const cy = rect.top + rect.height * 0.63
    drag = {
        x: event.clientX,
        y: event.clientY,
        cx,
        cy,
        angle: Math.atan2(event.clientY - cy, event.clientX - cx),
        bearing: bearing.value,
    }
}
function move(event: PointerEvent) {
    if (!drag) return
    // 以模型中心为圆心按指针绕行角旋转，顺时针轨迹拖动也能连续跟随；
    // 指针贴近圆心时角度不稳定，退回水平位移。
    const radius = Math.hypot(event.clientX - drag.cx, event.clientY - drag.cy)
    if (radius < 28) {
        rotate(drag.bearing + Math.round((event.clientX - drag.x) * .65))
        return
    }
    const angle = Math.atan2(event.clientY - drag.cy, event.clientX - drag.cx)
    let delta = angle - drag.angle
    if (delta > Math.PI) delta -= Math.PI * 2
    if (delta < -Math.PI) delta += Math.PI * 2
    rotate(drag.bearing + delta * 180 / Math.PI)
}
function finish() {
    drag = undefined
    render()
}
function startSlider() {
    sliderActive.value = true
}
function finishSlider() {
    if (!sliderActive.value) return
    sliderActive.value = false
    render()
}
onMounted(() => {
    fit()
    render()
    if (typeof ResizeObserver !== 'undefined' && canvas.value) {
        observer = new ResizeObserver(() => render())
        observer.observe(canvas.value)
    }
})
watch([bearing, theme, zoom], render, { flush: 'post' })
watch(() => props.scene, () => { reset(); render() })
onBeforeUnmount(() => {
    cancelAnimationFrame(frame)
    observer?.disconnect()
})
</script>
<template>
    <div class="model-stage">
        <svg class="registration" viewBox="0 0 760 540" fill="none" aria-hidden="true">
            <defs>
                <pattern id="survey-grid" width="38" height="38" patternUnits="userSpaceOnUse">
                    <path d="M16 19h6m-3 -3v6" stroke="currentColor" opacity=".17" />
                </pattern>
            </defs>
            <rect width="760" height="540" fill="url(#survey-grid)" />
            <text x="550" y="177" fill="currentColor" opacity=".065" font-size="186" font-weight="900">0{{ scene + 1 }}</text>
            <circle cx="451" cy="192" r="136" fill="var(--asp-signal)" />
            <g stroke="currentColor" opacity=".54" :style="{ transform: 'rotate(' + bearing + 'deg)', transformOrigin: '380px 298px' }">
                <circle cx="380" cy="298" r="245" stroke-dasharray="1 7" />
                <circle cx="380" cy="298" r="228" stroke-dasharray="28 4 1 5" opacity=".55" />
                <path v-for="i in 72" :key="i" :transform="'rotate(' + i*5 + ' 380 298)'"
                    :d="i % 9 ? 'M380 60v5' : 'M380 56v18'" />
            </g>
            <g stroke="currentColor" opacity=".64">
                <ellipse cx="380" cy="346" rx="354" ry="124" stroke-dasharray="2 4"/>
                <ellipse cx="380" cy="346" rx="342" ry="119" opacity=".55"/>
                <path d="M14 346h50m632 0h50M380 32v28M380 505v25M40 85h16m-8-8v16M706 461h16m-8-8v16" />
            </g>
        </svg>
        <canvas ref="canvas" class="model" :class="{ magnified: zoom }" width="1520" height="1080"
            role="img" aria-label="学科地形示意图，可拖动旋转，双击回正"
            @pointerdown="start" @pointermove="move" @lostpointercapture="finish" @dblclick="reset" />
        <div class="model-tools">
            <button type="button" :aria-pressed="zoom" :aria-label="zoom ? '缩小模型' : '放大模型'" :title="zoom ? '缩小模型' : '放大模型'" @click="zoom = !zoom">
                <svg viewBox="0 0 24 24"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6M6 10h8"/><path v-if="!zoom" d="M10 6v8"/></svg>
            </button>
            <button type="button" title="回正视角" aria-label="回正视角" @click="reset">
                <svg viewBox="0 0 24 24"><path d="M4 10a8.5 8.5 0 1 1 1.5 7M4 3v7h7"/></svg>
            </button>
        </div>
        <label class="bearing">
            <span class="mono">{{ String(bearing).padStart(3, '0') }}°</span>
            <input v-model.number="bearing" type="range" min="0" max="359" aria-label="地形旋转角度" :aria-valuetext="bearing + '度'"
                @pointerdown="startSlider" @pointerup="finishSlider" @pointercancel="finishSlider"
                @keydown="startSlider" @keyup="finishSlider" @blur="finishSlider"
                @keydown.left.stop @keydown.right.stop />
        </label>
    </div>
</template>
