<script setup lang="ts">
import { computed } from 'vue'

import Icon from './Icon.vue'
import MeterBar from './MeterBar.vue'
import type { Forecast } from '@/api/statistics'

/**
 * 预测图：历史观测用实心柱、预测值用斜纹柱并附图例，避免只靠颜色区分；
 * 就绪时给出方法、平均绝对误差与基线对比条；不可用时保留历史柱与数值表。
 * 视框固定 640×250，切换状态不改变占位。
 */
const props = defineProps<{
    data: Forecast
    /** 仅当网络快照与预测快照一致时由父页传入，用于展示口径 */
    metricVersion?: string
    /** 重新读取时对旧内容降透明度，占位不变 */
    refreshing?: boolean
}>()

const WIDTH = 640
const HEIGHT = 250
const LEFT = 36
const PLOT_WIDTH = 568
const BASE = 204
const RISE = 156

const isReady = computed(() => props.data.state === 'ready')

const series = computed(() => {
    const history = props.data.history.map((point) => ({ ...point, kind: 'history' as const }))
    const forecast = isReady.value
        ? props.data.forecast.map((point) => ({ ...point, kind: 'forecast' as const }))
        : []
    return [...history, ...forecast]
})

const max = computed(() => Math.max(1, ...series.value.map((point) => point.value)))

const bars = computed(() => {
    const count = Math.max(1, series.value.length)
    const slot = PLOT_WIDTH / count
    const width = Math.max(8, Math.min(46, slot * 0.58))
    return series.value.map((point, index) => ({
        ...point,
        index,
        x: LEFT + slot * (index + 0.5),
        width,
        height: Math.max(0, (point.value / max.value) * RISE),
    }))
})

const historyLast = computed(() => props.data.history.at(-1)?.period)
const forecastFirst = computed(() => (isReady.value ? props.data.forecast[0]?.period : undefined))

const unavailableReason = computed(() =>
    props.data.state === 'insufficient_data' ? '历史数据不足' : '模型未通过评估',
)

const errorMax = computed(() => Math.max(1, props.data.mae ?? 0, props.data.baselineMae ?? 0))

const ariaLabel = computed(() => {
    const parts = props.data.history.map((point) => `${point.period} 年 ${point.value} 项`)
    const future = isReady.value
        ? props.data.forecast.map((point) => `${point.period} 年预测 ${point.value} 项`)
        : []
    const all = [...parts, ...future]
    if (!all.length) return '领域热点预测：暂无观测数据'
    return `领域热点预测：${all.join('，')}`
})
</script>

<template>
    <div class="st-forecast" :class="{ 'is-refreshing': refreshing }">
        <ul class="st-meta" aria-label="预测快照信息">
            <li class="st-meta-item">
                <Icon name="database" :size="14" aria-hidden="true" />
                <span>预测快照 <span class="mono">{{ data.snapshotId ?? '暂无' }}</span></span>
            </li>
            <li v-if="historyLast" class="st-meta-item">
                <Icon name="calendar" :size="14" aria-hidden="true" />
                <span>历史截至 <span class="mono">{{ historyLast }}</span></span>
            </li>
            <li v-if="forecastFirst" class="st-meta-item">
                <Icon name="forecast" :size="14" aria-hidden="true" />
                <span>预测起于 <span class="mono">{{ forecastFirst }}</span></span>
            </li>
            <li v-if="metricVersion" class="st-meta-item">
                <Icon name="tag" :size="14" aria-hidden="true" />
                <span>口径 <span class="mono">{{ metricVersion }}</span></span>
            </li>
        </ul>

        <div class="st-chart-frame">
            <svg
                v-if="bars.length"
                class="st-chart-svg"
                :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
                role="img"
                :aria-label="ariaLabel"
            >
                <defs>
                    <pattern
                        id="st-forecast-hatch"
                        width="7"
                        height="7"
                        patternUnits="userSpaceOnUse"
                        patternTransform="rotate(45)"
                    >
                        <line x1="0" y1="0" x2="0" y2="7" stroke="currentColor" stroke-width="2.4" />
                    </pattern>
                </defs>
                <line :x1="24" :y1="BASE" :x2="612" :y2="BASE" class="st-axis" />
                <g
                    v-for="bar in bars"
                    :key="bar.kind + '-' + bar.period"
                    class="st-trend-bar"
                    :style="{ '--i': bar.index }"
                    :transform="`translate(${bar.x} ${BASE})`"
                >
                    <rect
                        v-if="bar.height > 0"
                        class="st-bar-rect"
                        :class="bar.kind === 'forecast' ? 'is-forecast' : 'is-history'"
                        :x="-bar.width / 2"
                        :y="-bar.height"
                        :width="bar.width"
                        :height="bar.height"
                        rx="1"
                        :fill="bar.kind === 'forecast' ? 'url(#st-forecast-hatch)' : undefined"
                    />
                    <title>
                        {{ bar.period }} · {{ bar.value }} ·
                        {{ bar.kind === 'forecast' ? '预测' : '历史观测' }}
                    </title>
                    <text class="st-bar-year" x="0" y="26" text-anchor="middle">{{ bar.period }}</text>
                    <text v-if="bar.value > 0" class="st-bar-val" x="0" :y="-bar.height - 6" text-anchor="middle">
                        {{ bar.value }}
                    </text>
                </g>
            </svg>
            <div v-else class="st-chart-empty">
                <Icon name="forecast" :size="28" aria-hidden="true" />
                <span>暂无历史观测</span>
            </div>
        </div>

        <ul v-if="isReady" class="st-legend" aria-label="图例">
            <li><i class="st-swatch is-history" aria-hidden="true" /><span>历史观测</span></li>
            <li><i class="st-swatch is-forecast" aria-hidden="true" /><span>预测值</span></li>
        </ul>

        <template v-if="isReady">
            <div class="st-forecast-head">
                <span class="st-forecast-glyph" aria-hidden="true"><Icon name="sparkle" :size="18" /></span>
                <span>预测值 · <strong>{{ data.method ?? '未标注方法' }}</strong></span>
            </div>
            <p class="sr-only">平均绝对误差 {{ data.mae ?? '—' }} · 基线 {{ data.baselineMae ?? '—' }}</p>
            <div class="st-errors">
                <div class="st-error-row">
                    <span class="st-error-label">平均绝对误差</span>
                    <MeterBar
                        v-if="data.mae !== null"
                        class="st-error-meter"
                        label="平均绝对误差"
                        :value="data.mae"
                        :max="errorMax"
                        size="sm"
                    />
                    <strong class="st-error-val mono">{{ data.mae ?? '—' }}</strong>
                </div>
                <div class="st-error-row">
                    <span class="st-error-label">基线</span>
                    <MeterBar
                        v-if="data.baselineMae !== null"
                        class="st-error-meter"
                        label="基线误差"
                        :value="data.baselineMae"
                        :max="errorMax"
                        size="sm"
                    />
                    <strong class="st-error-val mono">{{ data.baselineMae ?? '—' }}</strong>
                </div>
            </div>
        </template>

        <p v-else class="st-unavailable" role="status">
            <Icon name="warning" :size="18" aria-hidden="true" />
            <span>预测不可用 · {{ unavailableReason }}</span>
        </p>

        <table v-if="bars.length" class="st-mini-table">
            <caption class="sr-only">历史观测与预测值</caption>
            <thead>
                <tr>
                    <th scope="col">时段</th>
                    <th scope="col">值</th>
                    <th scope="col">来源</th>
                </tr>
            </thead>
            <tbody>
                <tr v-for="point in data.history" :key="'h-' + point.period">
                    <td class="mono">{{ point.period }}</td>
                    <td class="mono">{{ point.value }}</td>
                    <td>
                        <span class="st-src is-history">
                            <Icon name="clock" :size="13" aria-hidden="true" />历史观测
                        </span>
                    </td>
                </tr>
                <template v-if="isReady">
                    <tr v-for="point in data.forecast" :key="'f-' + point.period" class="is-forecast">
                        <td class="mono">{{ point.period }}</td>
                        <td class="mono">{{ point.value }}</td>
                        <td>
                            <span class="st-src is-forecast">
                                <Icon name="forecast" :size="13" aria-hidden="true" />预测
                            </span>
                        </td>
                    </tr>
                </template>
            </tbody>
        </table>
    </div>
</template>