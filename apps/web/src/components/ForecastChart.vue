<script setup lang="ts">
import { computed } from 'vue'

import { formatMetric, shortSnapshotId } from '@/api/format'
import { useChartBox } from '@/composables/useChartBox'
import Icon from './Icon.vue'
import MeterBar from './MeterBar.vue'
import type { Forecast } from '@/api/statistics'

/** 预测图按来源区分历史、模型预测和基线参考，并逐年展示回测依据。 */
const props = defineProps<{
    data: Forecast
    /** 仅当网络快照与预测快照一致时由父页传入，用于展示口径 */
    metricVersion?: string
}>()

const { frame, width, height } = useChartBox(640, 250)
const TOP = 34
const BOTTOM = 38

const base = computed(() => Math.max(120, height.value - BOTTOM))
const rise = computed(() => Math.max(60, base.value - TOP))
const compact = computed(() => width.value < 520)

const isReady = computed(() => props.data.state === 'ready')

const horizons = computed(() => props.data.horizons ?? [])
const methodLabels: Record<string, string> = {
    moving_average_3: '三期移动平均',
    weighted_moving_average_3: '三期加权移动平均',
    linear_trend: '线性趋势',
    exponential_smoothing: '指数平滑',
    mean_increment: '平均增量',
    median_increment: '中位数增量',
    last_observation: '沿用末年实绩',
}

function methodLabel(method: string | null): string {
    return method ? (methodLabels[method] ?? method) : '—'
}

type Source = 'history' | 'forecast' | 'baseline'
const sources: Record<Source, string> = {
    history: '历史观测',
    forecast: '预测值',
    baseline: '基线参考值',
}

const future = computed(() => {
    if (!props.data.horizons) {
        return isReady.value ? props.data.forecast.map(point => ({ ...point, kind: 'forecast' as const })) : []
    }
    return horizons.value.flatMap(({ period, value, kind }) =>
        value === null ? [] : [{ period, value, kind: kind === 'baseline' ? 'baseline' as const : 'forecast' as const }],
    )
})

const series = computed(() => [
    ...props.data.history.map(point => ({ ...point, kind: 'history' as const })),
    ...future.value,
])

const max = computed(() => Math.max(1, ...series.value.map((point) => point.value)))
/** Y 轴最高刻度按格式化后的字符数预留左侧空间，四位数与千分位刻度不被裁切 */
const left = computed(() => {
    if (compact.value) return 20
    const tickChars = formatMetric(max.value, 0).length
    return Math.max(32, Math.ceil(16 + tickChars * 7.2))
})
const right = computed(() => (compact.value ? 12 : 20))

const slot = computed(() => (width.value - left.value - right.value) / Math.max(1, series.value.length))

const bars = computed(() => {
    const widthBar = Math.max(8, Math.min(46, slot.value * 0.54))
    return series.value.map((point, index) => ({
        ...point,
        index,
        label: formatMetric(point.value),
        x: left.value + slot.value * (index + 0.5),
        width: widthBar,
        height: Math.max(0, (point.value / max.value) * rise.value),
    }))
})

const historyCount = computed(() => props.data.history.length)
const splitX = computed(() => {
    if (!future.value.length) return null
    const before = bars.value[historyCount.value - 1]
    const after = bars.value[historyCount.value]
    if (!before || !after) return null
    return (before.x + after.x) / 2
})

/** 数值标签按可用宽度与字符数决定是否显示；最新一期预测始终显示。 */
function showValue(bar: { index: number; label: string }): boolean {
    const last = bars.value.length - 1
    if (bar.index === last) return true
    const charWidth = compact.value ? 5.4 : 7.4
    return bar.label.length * charWidth <= slot.value - 1
}

const gridLines = computed(() =>
    [0.25, 0.5, 0.75].map((ratio) => ({
        ratio,
        y: base.value - rise.value * ratio,
        value: Math.round(max.value * ratio),
    })),
)

const historyLast = computed(() => props.data.history.at(-1)?.period)
const forecastFirst = computed(() => future.value[0])
// 今年与最后一个实绩比较，明年与今年预测比较，避免把跨年差值误当作同比。
const targets = computed(() => props.data.forecast.map((point, index) => {
    const previous = index === 0 ? props.data.history.at(-1) : props.data.forecast[index - 1]
    const delta = previous && previous.value > 0 && Number(previous.period) + 1 === Number(point.period)
        ? (point.value - previous.value) / previous.value : null
    return { ...point, delta }
}))

function pctText(value: number): string {
    return `${value > 0 ? '+' : ''}${(value * 100).toFixed(1)}%`
}

const unavailableReason = computed(() =>
    props.data.state === 'insufficient_data' ? '历史数据不足，至少需要 8 个完整年度'
        : props.data.mae != null && props.data.baselineMae != null
            ? `模型平均绝对误差 ${formatMetric(props.data.mae)} 高于基线 ${formatMetric(props.data.baselineMae)}，暂不展示预测值`
            : '模型未通过评估',
)

const errorMax = computed(() => Math.max(1, props.data.mae ?? 0, props.data.baselineMae ?? 0))
const tableCount = computed(() => series.value.length)

const ariaLabel = computed(() => {
    const all = series.value.map(point => `${point.period} 年${sources[point.kind]} ${formatMetric(point.value)} 项`)
    if (!all.length) return '领域热点预测：暂无观测数据'
    return `领域热点预测：${all.join('，')}`
})
</script>

<template>
    <div class="st-forecast">
        <ul class="st-meta" aria-label="预测快照信息">
            <li class="st-meta-item">
                <Icon name="database" :size="14" aria-hidden="true" />
                <span aria-label="预测快照编号">
                    预测快照
                    <span class="mono" :title="data.snapshotId ?? ''">{{ shortSnapshotId(data.snapshotId) }}</span>
                </span>
            </li>
            <li v-if="historyLast" class="st-meta-item">
                <Icon name="calendar" :size="14" aria-hidden="true" />
                <span>历史截至 <span class="mono">{{ historyLast }}</span></span>
            </li>
            <li v-if="forecastFirst" class="st-meta-item">
                <Icon name="forecast" :size="14" aria-hidden="true" />
                <span>{{ forecastFirst.kind === 'baseline' ? '参考起于' : '预测起于' }} <span class="mono">{{ forecastFirst.period }}</span></span>
            </li>
            <li v-if="metricVersion" class="st-meta-item">
                <Icon name="tag" :size="14" aria-hidden="true" />
                <span>口径 <span class="mono">{{ metricVersion }}</span></span>
            </li>
            <li v-if="data.methodVersion" class="st-meta-item">
                <span>模型版本 <span class="mono">{{ data.methodVersion }}</span></span>
            </li>
        </ul>

        <p class="st-note">今年和明年的收录数据尚不完整，回测和推算使用往年实绩，并按目标年的步长分别评估。</p>
        <div ref="frame" class="st-chart-frame">
            <svg
                v-if="bars.length"
                class="st-chart-svg"
                :class="{ 'is-compact': compact }"
                :viewBox="`0 0 ${width} ${height}`"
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
                <g class="st-chart-grid" aria-hidden="true">
                    <template v-for="line in gridLines" :key="line.ratio">
                        <line :x1="left - 6" :x2="width - right + 6" :y1="line.y" :y2="line.y" class="st-grid" />
                        <text
                            v-if="!compact"
                            class="st-axis-tick"
                            :x="left - 12"
                            :y="line.y + 4"
                            text-anchor="end"
                        >{{ formatMetric(line.value, 0) }}</text>
                    </template>
                    <text
                        v-if="!compact"
                        class="st-axis-tick"
                        :x="left - 12"
                        :y="base - rise + 4"
                        text-anchor="end"
                    >{{ formatMetric(max, 0) }}</text>
                </g>
                <line :x1="left - 6" :y1="base" :x2="width - right + 6" :y2="base" class="st-axis" />
                <template v-if="splitX !== null">
                    <line
                        class="st-forecast-split"
                        :x1="splitX"
                        :x2="splitX"
                        y1="18"
                        :y2="base"
                    />
                    <text class="st-forecast-split-label" :x="splitX" y="13" text-anchor="middle">推算</text>
                </template>
                <g
                    v-for="bar in bars"
                    :key="bar.kind + '-' + bar.period"
                    class="st-trend-bar"
                    :style="{ '--i': bar.index }"
                    :transform="`translate(${bar.x} ${base})`"
                >
                    <rect
                        v-if="bar.height > 0"
                        class="st-bar-rect"
                        :class="'is-' + bar.kind"
                        :x="-bar.width / 2"
                        :y="-bar.height"
                        :width="bar.width"
                        :height="bar.height"
                        rx="3"
                        :fill="bar.kind === 'forecast' ? 'url(#st-forecast-hatch)' : bar.kind === 'baseline' ? 'none' : undefined"
                        :stroke="bar.kind === 'baseline' ? 'currentColor' : undefined"
                        :stroke-dasharray="bar.kind === 'baseline' ? '3 2' : undefined"
                    />
                    <title>
                        {{ bar.period }} · {{ bar.label }} ·
                        {{ sources[bar.kind] }}
                    </title>
                    <text class="st-bar-year" x="0" y="24" text-anchor="middle">{{ bar.period }}</text>
                    <text
                        v-if="bar.value > 0 && showValue(bar)"
                        class="st-bar-val"
                        x="0"
                        :y="-bar.height - 7"
                        text-anchor="middle"
                    >{{ bar.label }}</text>
                </g>
            </svg>
            <div v-else class="st-chart-empty">
                <Icon name="forecast" :size="28" aria-hidden="true" />
                <span>暂无历史观测</span>
            </div>
        </div>

        <ul v-if="future.length" class="st-legend" aria-label="图例">
            <li><i class="st-swatch is-history" aria-hidden="true" /><span>历史观测</span></li>
            <li v-if="future.some(point => point.kind === 'forecast')">
                <i class="st-swatch is-forecast" aria-hidden="true" /><span>预测值</span>
            </li>
            <li v-if="future.some(point => point.kind === 'baseline')">
                <i class="st-swatch st-baseline-swatch" aria-hidden="true" /><span>基线参考值</span>
            </li>
        </ul>

        <template v-if="horizons.length">
            <div class="st-errors" aria-label="分年度预测评估">
                <section v-for="target in horizons" :key="target.period" class="st-error-card">
                    <div class="st-error-row">
                        <strong>{{ target.period }} 年 · {{ target.steps }} 步</strong>
                        <span v-if="target.value !== null">{{ formatMetric(target.value) }} 项</span>
                    </div>
                    <p v-if="target.reason === 'insufficient_history'">
                        历史数据不足，{{ target.steps }} 步回测至少需要 {{ target.steps === 2 ? 8 : 7 + target.steps }} 个完整年度。
                    </p>
                    <template v-else>
                        <p><strong>{{ target.kind === 'model' ? '预测值' : '基线参考值' }}</strong> · {{ methodLabel(target.method) }}</p>
                        <p v-if="target.reason === 'lowest_mae_within_baseline'">候选模型 MAE 最低，且不高于同一步长基线。</p>
                        <p v-else>候选模型均未通过验证。最佳候选是{{ methodLabel(target.bestModel) }}。</p>
                        <p>模型 MAE {{ formatMetric(target.mae) }} · 基线 MAE {{ formatMetric(target.baselineMae) }}</p>
                        <p>回测 {{ target.validationYears.length }} 期（{{ target.validationYears[0] }}–{{ target.validationYears.at(-1) }}）</p>
                    </template>
                </section>
            </div>
        </template>
        <template v-else-if="isReady">
            <div class="st-forecast-head">
                <span class="st-forecast-glyph" aria-hidden="true"><Icon name="sparkle" :size="18" /></span>
                <span class="st-forecast-method">
                    预测值 · <strong>{{ data.method ?? '未标注方法' }}</strong>
                </span>
                <span v-for="target in targets" :key="target.period" class="st-forecast-target">
                    <span class="st-forecast-period mono">{{ target.period }}</span>
                    <strong class="mono">{{ formatMetric(target.value) }}</strong>
                    <small>项</small>
                    <span
                        v-if="target.delta !== null"
                        class="st-forecast-delta mono"
                        :class="target.delta >= 0 ? 'is-up' : 'is-down'"
                    >
                        <Icon :name="target.delta >= 0 ? 'arrow-up' : 'arrow-down'" :size="12" aria-hidden="true" />
                        {{ pctText(target.delta) }}
                    </span>
                </span>
            </div>
            <p class="sr-only">
                平均绝对误差 {{ formatMetric(data.mae) }} · 基线 {{ formatMetric(data.baselineMae) }}
            </p>
            <div class="st-errors" aria-label="预测误差对比">
                <div class="st-error-card">
                    <div class="st-error-row">
                        <span class="st-error-label">平均绝对误差</span>
                        <strong class="st-error-val mono">{{ formatMetric(data.mae) }}</strong>
                    </div>
                    <MeterBar
                        v-if="data.mae !== null"
                        class="st-error-meter"
                        label="平均绝对误差"
                        :value="data.mae"
                        :max="errorMax"
                        size="sm"
                    />
                </div>
                <div class="st-error-card">
                    <div class="st-error-row">
                        <span class="st-error-label">基线</span>
                        <strong class="st-error-val mono">{{ formatMetric(data.baselineMae) }}</strong>
                    </div>
                    <MeterBar
                        v-if="data.baselineMae !== null"
                        class="st-error-meter"
                        label="基线误差"
                        :value="data.baselineMae"
                        :max="errorMax"
                        size="sm"
                    />
                </div>
            </div>
        </template>

        <p v-else class="st-unavailable" role="status">
            <Icon name="warning" :size="18" aria-hidden="true" />
            <span>预测不可用 · {{ unavailableReason }}</span>
        </p>

        <details v-if="bars.length" class="st-data-details">
            <summary>
                <Icon name="rows" :size="16" aria-hidden="true" />
                <span>数据表</span>
                <span class="st-node-count mono">{{ tableCount }} 期</span>
            </summary>
            <div class="st-table-wrap">
                <table class="st-mini-table">
                    <caption class="sr-only">历史观测与推算值</caption>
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
                            <td class="mono">{{ formatMetric(point.value) }}</td>
                            <td>
                                <span class="st-src is-history">
                                    <Icon name="clock" :size="13" aria-hidden="true" />历史观测
                                </span>
                            </td>
                        </tr>
                        <template v-if="future.length">
                            <tr v-for="point in future" :key="'f-' + point.period" :class="'is-' + point.kind">
                                <td class="mono">{{ point.period }}</td>
                                <td class="mono">{{ formatMetric(point.value) }}</td>
                                <td>
                                    <span class="st-src is-forecast">
                                        <Icon name="forecast" :size="13" aria-hidden="true" />{{ sources[point.kind] }}
                                    </span>
                                </td>
                            </tr>
                        </template>
                    </tbody>
                </table>
            </div>
        </details>
    </div>
</template>
<style scoped>
.st-baseline-swatch { border: 1px dashed currentColor; }
</style>
