<script setup lang="ts">
import { computed } from 'vue'

import Icon from './Icon.vue'
import MeterBar from './MeterBar.vue'
import type { Trend } from '@/api/statistics'

/**
 * 领域趋势图：柱体自基线生长，最新一年用信号黄强调；
 * 下方逐行给出年份、长度条、数量与同比方向箭头，柱图与行列表互为等价文本。
 * 视框固定 640×250，数据变化或加载完成时不改变占位。
 */
const props = defineProps<{ points: readonly Trend[] }>()

const WIDTH = 640
const HEIGHT = 250
const LEFT = 40
const PLOT_WIDTH = 560
const BASE = 204
const RISE = 158

const max = computed(() => Math.max(1, ...props.points.map((point) => point.outputCount)))

const bars = computed(() => {
    const count = Math.max(1, props.points.length)
    const slot = PLOT_WIDTH / count
    const width = Math.max(8, Math.min(46, slot * 0.56))
    return props.points.map((point, index) => ({
        ...point,
        index,
        x: LEFT + slot * (index + 0.5),
        width,
        height: Math.max(0, (point.outputCount / max.value) * RISE),
    }))
})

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
        <div class="st-chart-frame">
            <svg
                v-if="bars.length"
                class="st-chart-svg"
                :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
                role="img"
                :aria-label="ariaLabel"
            >
                <line :x1="24" :y1="BASE" :x2="616" :y2="BASE" class="st-axis" />
                <g
                    v-for="bar in bars"
                    :key="bar.year"
                    class="st-trend-bar"
                    :style="{ '--i': bar.index }"
                    :transform="`translate(${bar.x} ${BASE})`"
                >
                    <rect
                        v-if="bar.height > 0"
                        class="st-bar-rect"
                        :class="{ 'is-latest': bar.index === bars.length - 1 }"
                        :x="-bar.width / 2"
                        :y="-bar.height"
                        :width="bar.width"
                        :height="bar.height"
                        rx="1"
                    />
                    <title>
                        {{ bar.year }} 年 · {{ bar.outputCount }} 项 ·
                        {{ bar.yearOnYear === null ? '无同比基期' : '同比 ' + yoyText(bar.yearOnYear) }}
                    </title>
                    <text class="st-bar-year" x="0" y="26" text-anchor="middle">{{ bar.year }}</text>
                    <text v-if="bar.outputCount > 0" class="st-bar-val" x="0" :y="-bar.height - 6" text-anchor="middle">
                        {{ bar.outputCount }}
                    </text>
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
                <span class="st-trend-count mono">{{ point.outputCount }}<small>项</small></span>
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