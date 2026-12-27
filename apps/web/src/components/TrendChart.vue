<script setup lang="ts">
import { computed } from 'vue'

import { formatCount } from '@/api/format'
import { useChartBox } from '@/composables/useChartBox'
import Icon from './Icon.vue'
import MeterBar from './MeterBar.vue'
import type { Trend } from '@/api/statistics'

/**
 * 领域趋势图：柱体自基线生长，最新一年用信号黄强调；
 * 下方逐行给出年份、长度条、数量与同比方向箭头，柱图与行列表互为等价文本。
 * 视框按容器真实像素宽高绘制：桌面文字不随缩放放大，375 宽也能完整看到全部年份。
 */
const props = defineProps<{ points: readonly Trend[] }>()

const { frame, width, height } = useChartBox(640, 250)
const TOP = 34
const BOTTOM = 38

const base = computed(() => Math.max(120, height.value - BOTTOM))
const rise = computed(() => Math.max(60, base.value - TOP))
const compact = computed(() => width.value < 520)
const max = computed(() => Math.max(1, ...props.points.map((point) => point.outputCount)))
/** Y 轴最高刻度可能是 1,507 这类带千分位的 5 位字符，按字符数留足左侧空间避免刻度被裁切 */
const left = computed(() => {
    if (compact.value) return 20
    const tickChars = formatCount(max.value).length
    return Math.max(32, Math.ceil(16 + tickChars * 7.2))
})
const right = computed(() => (compact.value ? 12 : 20))
const slot = computed(() =>
    (width.value - left.value - right.value) / Math.max(1, props.points.length),
)

const bars = computed(() => {
    const widthBar = Math.max(8, Math.min(46, slot.value * 0.54))
    return props.points.map((point, index) => ({
        ...point,
        index,
        x: left.value + slot.value * (index + 0.5),
        width: widthBar,
        height: Math.max(0, (point.outputCount / max.value) * rise.value),
    }))
})

/** 年份过密时按间隔抽稀刻度，始终保留最新一年，避免窄屏文字互相重叠。 */
const yearStep = computed(() => (slot.value < 26 ? Math.ceil(26 / Math.max(1, slot.value)) : 1))
const valueStep = computed(() => (slot.value < 22 ? 2 : 1))

function showYear(index: number): boolean {
    const last = bars.value.length - 1
    if (index === last) return true
    return index % yearStep.value === 0 && last - index >= yearStep.value
}

function showValue(index: number): boolean {
    const last = bars.value.length - 1
    if (slot.value >= 26) return true
    if (index === last) return true
    return index % valueStep.value === 0 && last - index >= valueStep.value
}

const gridLines = computed(() =>
    [0.25, 0.5, 0.75].map((ratio) => ({
        ratio,
        y: base.value - rise.value * ratio,
        value: Math.round(max.value * ratio),
    })),
)

const ariaLabel = computed(() => {
    if (!props.points.length) return '历年成果数量：暂无数据'
    return `历年成果数量：${props.points
        .map((point) => `${point.year} 年 ${point.outputCount} 项`)
        .join('，')}`
})

function yoyText(value: number): string {
    if (value === 0) return '0.0%'
    return `${value > 0 ? '+' : ''}${(value * 100).toFixed(1)}%`
}

function yoyTone(value: number | null): string {
    if (value === null) return 'is-none'
    if (value > 0) return 'is-up'
    if (value < 0) return 'is-down'
    return 'is-flat'
}

function yoyIcon(value: number): 'arrow-up' | 'arrow-down' | 'minus' {
    if (value > 0) return 'arrow-up'
    if (value < 0) return 'arrow-down'
    return 'minus'
}
</script>

<template>
    <div class="st-trend">
        <div ref="frame" class="st-chart-frame">
            <svg
                v-if="bars.length"
                class="st-chart-svg"
                :class="{ 'is-compact': compact }"
                :viewBox="`0 0 ${width} ${height}`"
                role="img"
                :aria-label="ariaLabel"
            >
                <g class="st-chart-grid" aria-hidden="true">
                    <template v-for="line in gridLines" :key="line.ratio">
                        <line :x1="left - 6" :x2="width - right + 6" :y1="line.y" :y2="line.y" class="st-grid" />
                        <text
                            v-if="!compact"
                            class="st-axis-tick"
                            :x="left - 12"
                            :y="line.y + 4"
                            text-anchor="end"
                        >{{ formatCount(line.value) }}</text>
                    </template>
                    <text
                        v-if="!compact"
                        class="st-axis-tick"
                        :x="left - 12"
                        :y="base - rise + 4"
                        text-anchor="end"
                    >{{ formatCount(max) }}</text>
                </g>
                <line :x1="left - 6" :y1="base" :x2="width - right + 6" :y2="base" class="st-axis" />
                <g
                    v-for="bar in bars"
                    :key="bar.year"
                    class="st-trend-bar"
                    :style="{ '--i': bar.index }"
                    :transform="`translate(${bar.x} ${base})`"
                >
                    <rect
                        v-if="bar.height > 0"
                        class="st-bar-rect"
                        :class="{ 'is-latest': bar.index === bars.length - 1 }"
                        :x="-bar.width / 2"
                        :y="-bar.height"
                        :width="bar.width"
                        :height="bar.height"
                        rx="3"
                    />
                    <title>
                        {{ bar.year }} 年 · {{ formatCount(bar.outputCount) }} 项 ·
                        {{ bar.yearOnYear === null ? '无同比基期' : '同比 ' + yoyText(bar.yearOnYear) }}
                    </title>
                    <text
                        v-if="showYear(bar.index)"
                        class="st-bar-year"
                        x="0"
                        y="24"
                        text-anchor="middle"
                    >{{ bar.year }}</text>
                    <text
                        v-if="bar.outputCount > 0 && showValue(bar.index)"
                        class="st-bar-val"
                        x="0"
                        :y="-bar.height - 7"
                        text-anchor="middle"
                    >{{ formatCount(bar.outputCount) }}</text>
                </g>
            </svg>
            <div v-else class="st-chart-empty">
                <Icon name="trend" :size="28" aria-hidden="true" />
                <span>暂无趋势数据</span>
            </div>
        </div>

        <ol v-if="points.length" class="st-trend-rows" aria-label="历年成果与同比">
            <li v-for="point in points" :key="point.year" class="st-trend-row">
                <span class="st-trend-year mono">{{ point.year }}</span>
                <MeterBar
                    class="st-trend-meter"
                    :label="point.year + ' 年成果数'"
                    :value="point.outputCount"
                    :max="max"
                    size="sm"
                />
                <span class="st-trend-count mono">{{ formatCount(point.outputCount) }}<small>项</small></span>
                <span
                    class="st-yoy"
                    :class="yoyTone(point.yearOnYear)"
                    :aria-label="
                        point.yearOnYear === null ? '无同比基期' : '同比 ' + yoyText(point.yearOnYear)
                    "
                >
                    <template v-if="point.yearOnYear === null">
                        <Icon name="minus" :size="14" aria-hidden="true" />
                        <span>无同比基期</span>
                    </template>
                    <template v-else>
                        <Icon :name="yoyIcon(point.yearOnYear)" :size="14" aria-hidden="true" />
                        <span class="mono">{{ yoyText(point.yearOnYear) }}</span>
                    </template>
                </span>
            </li>
        </ol>
    </div>
</template>