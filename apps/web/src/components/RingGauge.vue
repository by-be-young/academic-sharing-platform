<script setup lang="ts">
import { computed } from 'vue'

import type { RingSegment } from './ui-types'

/**
 * 占比环：用灰阶四档弧段表达构成，中心显示总数或主值，下方图例给出每一项的数值与占比。
 * 弧段只动 opacity 与 dash 属性，尺寸由固定 120 视框决定，数据变化不改变占位。
 * 无数据时显示点阵空轨，不伪造弧长。
 */
const props = withDefaults(
    defineProps<{
        segments: readonly RingSegment[]
        /** 无障碍名称，说明这组弧段表达什么 */
        label: string
        /** 容器像素宽度 */
        size?: number
        /** 视框内环宽，取值 6—16 */
        stroke?: number
        /** 中心主值；省略时显示各项合计 */
        value?: string | number
        /** 中心主值下方的短说明 */
        caption?: string
        /** 是否在环下方显示图例 */
        legend?: boolean
        unit?: string
    }>(),
    { size: 132, stroke: 10, value: undefined, caption: undefined, legend: true, unit: '' },
)

const RADIUS = 42
const CIRCUMFERENCE = 2 * Math.PI * RADIUS
const TONES = ['ink', 'coast', 'muted', 'soft'] as const

const total = computed(() =>
    props.segments.reduce((sum, segment) => sum + Math.max(0, segment.value), 0),
)

const arcs = computed(() => {
    let passed = 0
    return props.segments.map((segment, index) => {
        const value = Math.max(0, segment.value)
        const length = total.value > 0 ? (value / total.value) * CIRCUMFERENCE : 0
        const arc = {
            key: `${segment.label}-${index}`,
            label: segment.label,
            value,
            tone: segment.tone ?? TONES[index % TONES.length],
            dash: `${length} ${CIRCUMFERENCE - length}`,
            offset: -passed,
            share: total.value > 0 ? Math.round((value / total.value) * 100) : 0,
            delay: `${index * 70}ms`,
        }
        passed += length
        return arc
    })
})

const ariaText = computed(() => {
    if (total.value <= 0) return `${props.label}：暂无数据`
    return `${props.label}：${props.segments.map((segment) => `${segment.label} ${segment.value}${props.unit}`).join('、')}`
})
</script>

<template>
    <div class="ring-gauge" :style="{ width: `${size}px` }">
        <div
            class="ring-figure"
            :style="{ width: `${size}px`, height: `${size}px` }"
            role="img"
            :aria-label="ariaText"
        >
            <svg viewBox="0 0 120 120" aria-hidden="true" focusable="false">
                <circle
                    class="ring-track"
                    :class="{ 'is-empty': total <= 0 }"
                    cx="60"
                    cy="60"
                    :r="RADIUS"
                    :stroke-width="stroke"
                />
                <circle
                    v-for="arc in arcs"
                    v-show="arc.value > 0"
                    :key="arc.key"
                    class="ring-arc"
                    :class="`is-${arc.tone}`"
                    cx="60"
                    cy="60"
                    :r="RADIUS"
                    :stroke-width="stroke"
                    :stroke-dasharray="arc.dash"
                    :stroke-dashoffset="arc.offset"
                    :style="{ '--ring-delay': arc.delay }"
                />
            </svg>
            <div class="ring-center">
                <strong class="mono">{{ value ?? total }}</strong>
                <span v-if="caption">{{ caption }}</span>
            </div>
        </div>

        <ul v-if="legend" class="ring-legend">
            <li v-for="arc in arcs" :key="arc.key">
                <i class="ring-swatch" :class="`is-${arc.tone}`" aria-hidden="true" />
                <span class="ring-legend-label">{{ arc.label }}</span>
                <span class="ring-legend-value mono">{{ arc.value }}{{ unit }}<small v-if="total > 0"> · {{ arc.share }}%</small></span>
            </li>
        </ul>
    </div>
</template>

<style scoped>
.ring-gauge {
    display: grid;
    justify-items: center;
    gap: var(--asp-space-2);
    max-width: 100%;
}

.ring-figure {
    position: relative;
    max-width: 100%;
}

.ring-figure svg {
    display: block;
    width: 100%;
    height: 100%;
    rotate: -90deg;
}

.ring-track {
    fill: none;
    stroke: var(--arc-ring-track, var(--asp-sunken));
}

.ring-track.is-empty {
    stroke-dasharray: 2 7;
}

.ring-arc {
    fill: none;
    animation: ring-fade var(--asp-dur-slow) var(--asp-ease-decelerate) both;
    animation-delay: var(--ring-delay, 0ms);
    transition:
        stroke-dasharray var(--asp-dur-slow) var(--asp-ease) var(--ring-delay, 0ms),
        stroke-dashoffset var(--asp-dur-slow) var(--asp-ease) var(--ring-delay, 0ms);
}

.ring-arc.is-ink {
    stroke: var(--arc-ring-ink, var(--arc-ink, var(--asp-ink)));
}

.ring-arc.is-coast {
    stroke: var(--arc-ring-coast, var(--arc-coast, var(--asp-coast)));
}

.ring-arc.is-muted {
    stroke: var(--arc-ring-muted, var(--arc-muted, var(--asp-ink-muted)));
}

.ring-arc.is-soft {
    stroke: var(--arc-ring-soft, var(--arc-soft, var(--asp-line-strong)));
    stroke-opacity: 0.4;
}

@keyframes ring-fade {
    from {
        opacity: 0;
    }

    to {
        opacity: 1;
    }
}

.ring-center {
    position: absolute;
    inset: 0;
    display: grid;
    place-content: center;
    justify-items: center;
    gap: 2px;
    text-align: center;
    pointer-events: none;
}

.ring-center strong {
    font-size: 28px;
    font-weight: 700;
    line-height: 1;
    font-variant-numeric: tabular-nums;
}

.ring-center span {
    color: var(--arc-muted, var(--asp-ink-muted));
    font-size: 11px;
    line-height: 1.2;
}

.ring-legend {
    display: grid;
    gap: 5px;
    width: 100%;
    margin: 0;
    padding: 0;
    list-style: none;
    font-size: var(--asp-fs-meta);
}

.ring-legend li {
    display: flex;
    align-items: center;
    gap: var(--asp-space-1);
    min-width: 0;
}

.ring-swatch {
    width: 10px;
    height: 10px;
    flex-shrink: 0;
    border-radius: 1px;
}

.ring-swatch.is-ink {
    background: var(--arc-ring-ink, var(--arc-ink, var(--asp-ink)));
}

.ring-swatch.is-coast {
    background: var(--arc-ring-coast, var(--arc-coast, var(--asp-coast)));
}

.ring-swatch.is-muted {
    background: var(--arc-ring-muted, var(--arc-muted, var(--asp-ink-muted)));
}

.ring-swatch.is-soft {
    background: var(--arc-ring-soft, var(--arc-soft, var(--asp-line-strong)));
    opacity: 0.4;
}

.ring-legend-label {
    flex: 1;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.ring-legend-value {
    flex-shrink: 0;
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
}

.ring-legend-value small {
    opacity: 0.62;
    font-size: 11px;
}
</style>