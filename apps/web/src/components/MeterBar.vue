<script setup lang="ts">
import { computed } from 'vue'

import type { MeterSegment } from './ui-types'

/**
 * 刻度条：用长度表达占比、进度与完整度，替代「已完成 3 / 5」这类说明句。
 * 单值模式表示进度，多段模式表示构成；两种模式都给出等价文本。
 * 轨道高度固定，数值变化不改变布局。
 */
const props = withDefaults(
    defineProps<{
        /** 无障碍名称，说明这条刻度表达什么 */
        label: string
        /** 单值模式：当前值 */
        value?: number
        /** 单值模式：满分 */
        max?: number
        /** 多段模式：按数值占比排列 */
        segments?: readonly MeterSegment[]
        size?: 'sm' | 'lg'
        /** 是否在右侧显示数值 */
        showValue?: boolean
        /** 数值后缀，例如 项、% */
        unit?: string
        /** 单值填充色：单值轨道刻度默认 signal，多段构成仍按段 tone 取色 */
        tone?: 'ink' | 'signal'
    }>(),
    { max: 100, size: 'sm', showValue: false, unit: '', tone: 'signal' },
)

const total = computed(() => {
    if (props.segments?.length) {
        return props.segments.reduce((sum, segment) => sum + Math.max(0, segment.value), 0)
    }
    return Math.max(0, props.max ?? 0)
})

const isEmpty = computed(() => total.value <= 0)

function ratio(value: number): number {
    if (total.value <= 0) return 0
    return Math.min(1, Math.max(0, value / total.value))
}

const ariaText = computed(() => {
    if (isEmpty.value) return `${props.label}：暂无数据`
    if (props.segments?.length) {
        const parts = props.segments.map((segment) => `${segment.label} ${segment.value}${props.unit}`)
        return `${props.label}：${parts.join('、')}`
    }
    return `${props.label}：${props.value ?? 0} / ${props.max ?? 0}${props.unit}`
})

const valueText = computed(() => {
    if (props.segments?.length) return `${total.value}${props.unit}`
    return `${props.value ?? 0}${props.unit}`
})
</script>

<template>
    <div class="meter" :class="[`is-${size}`, { 'is-empty': isEmpty }]">
        <div class="meter-track" role="img" :aria-label="ariaText">
            <template v-if="segments?.length">
                <span
                    v-for="segment in segments"
                    :key="segment.label"
                    class="meter-seg"
                    :class="`is-${segment.tone ?? 'ink'}`"
                    :style="{ width: `${ratio(segment.value) * 100}%` }"
                    :title="`${segment.label} ${segment.value}${unit}`"
                />
            </template>
            <span
                v-else
                class="meter-seg"
                :class="`is-${tone}`"
                :style="{ width: `${ratio(value ?? 0) * 100}%` }"
            />
        </div>
        <span v-if="showValue" class="meter-value mono">{{ valueText }}</span>
    </div>
</template>

<style scoped>
.meter {
    display: flex;
    align-items: center;
    gap: var(--asp-space-1);
    min-width: 0;
}

.meter-track {
    flex: 1;
    display: flex;
    min-width: 0;
    height: var(--asp-meter-h);
    background: var(--asp-sunken);
    border-radius: var(--asp-radius-sm);
    overflow: hidden;
}

.meter.is-lg .meter-track {
    height: var(--asp-meter-h-lg);
}

.meter-seg {
    display: block;
    height: 100%;
    /* 生长动效只用 transform，轨道尺寸不变，外围布局不随之跳动 */
    transform-origin: left center;
    animation: meter-grow var(--asp-dur-slow) var(--asp-ease-decelerate) both;
}

@keyframes meter-grow {
    from {
        transform: scaleX(0);
    }

    to {
        transform: scaleX(1);
    }
}

.meter-seg + .meter-seg {
    box-shadow: -1px 0 0 var(--asp-panel);
}

.meter-seg.is-ink {
    background: var(--asp-ink);
}

.meter-seg.is-signal {
    background: var(--asp-signal);
    box-shadow: inset 0 0 0 1px var(--asp-signal-ink);
}

.meter-seg.is-muted {
    background: var(--asp-ink-muted);
}

.meter-seg.is-info {
    background: var(--asp-info);
}

.meter-seg.is-success {
    background: var(--asp-success);
}

.meter-seg.is-danger {
    background: var(--asp-danger);
}

.meter.is-empty .meter-track {
    background-image: var(--asp-dots);
}

.meter-value {
    flex-shrink: 0;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

@media (prefers-reduced-motion: reduce) {
    .meter-seg {
        animation: none;
    }
}
</style>
