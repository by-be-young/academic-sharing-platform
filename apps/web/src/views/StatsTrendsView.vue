<script setup lang="ts">
import { computed, onBeforeUnmount, watch } from 'vue'

import ForecastChart from '@/components/ForecastChart.vue'
import Icon from '@/components/Icon.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatsPanel from '@/components/StatsPanel.vue'
import TrendChart from '@/components/TrendChart.vue'
import { statistics } from '@/api/statistics'
import { usePanel } from '@/api/usePanel'
import { formatCount } from '@/api/format'
import { scopeOf, useStatsScope } from '@/composables/useStatsScope'

/**
 * 领域趋势子页：领域趋势柱图（同比箭头）+ 领域热点预测面板。
 * 预测在机构范围下必须依赖同一领域的合作网络快照：先读网络，再带其 snapshotId 读取预测；
 * 未填学者 ID 或网络不可用时给出与旧页一致的不可用提示；口径仅在两份快照一致时展示。
 */
const state = useStatsScope()
const scope = computed(() => scopeOf(state.value))

const trends = usePanel(statistics.getFieldTrends, { keep: true })
const graph = usePanel(statistics.getScholarNetwork, { keep: true })
const forecast = usePanel(statistics.getFieldForecast, { keep: true })

let run = 0

async function load(): Promise<void> {
    const current = scope.value
    if (!current) return
    const token = ++run

    void trends.load(current)

    const id = state.value.scholar
    if (!id) {
        graph.clear()
        if (current.institutionId) forecast.clear()
        else void forecast.load(current)
        return
    }

    // 机构范围不能把全领域预测误标为机构预测：先取网络快照再查预测。
    if (current.institutionId) forecast.clear()
    const pending = graph.load(id, current)
    await pending
    if (token !== run) return
    const network = graph.data?.snapshot
    if (!current.institutionId) {
        void forecast.load(current, network?.meta.snapshotId)
        return
    }
    if (network) void forecast.load(current, network.meta.snapshotId)
}

watch(
    () => state.value,
    () => {
        if (!scope.value) {
            trends.clear()
            graph.clear()
            forecast.clear()
            return
        }
        void load()
    },
    { immediate: true },
)

onBeforeUnmount(() => {
    run++
})

const points = computed(() => trends.data?.snapshot?.result ?? [])
const networkSnapshot = computed(() => graph.data?.snapshot ?? null)

/** 趋势概览：用四个摘要块先给出跨度、累计、峰值与最新同比，再读图表与逐年明细。 */
const summary = computed(() => {
    const list = points.value
    if (!list.length) return null
    const total = list.reduce((sum, point) => sum + point.outputCount, 0)
    const peak = list.reduce((best, point) => (point.outputCount > best.outputCount ? point : best), list[0])
    const latest = list[list.length - 1]
    const yoy = latest.yearOnYear
    const yoyText =
        yoy === null ? '—' : `${yoy > 0 ? '+' : ''}${(yoy * 100).toFixed(1)}%`
    return {
        span: `${list[0].year}–${latest.year}`,
        years: list.length,
        total,
        peak,
        latest,
        yoy,
        yoyText,
    }
})

const forecastMetric = computed(() => {
    const data = forecast.data
    const network = networkSnapshot.value
    if (!data?.snapshotId || !network) return undefined
    return network.meta.snapshotId === data.snapshotId ? network.meta.metricVersion : undefined
})

const forecastPending = computed(
    () => forecast.loading || (!!scope.value?.institutionId && !!state.value.scholar && graph.loading),
)

const blockedMessage = computed(() =>
    scope.value?.institutionId
        ? '预测不可用 · 机构范围需填写学者 ID 并取得网络快照。'
        : '预测不可用 · 请调整范围后重试。',
)
</script>

<template>
    <div class="st-page">
        <StatePanel
            v-if="!scope"
            kind="empty"
            art="search"
            title="等待领域条件"
            message="在上方输入领域代码并查询，查看历年成果趋势与领域热点预测。"
        />

        <template v-else>
            <StatsPanel title="领域趋势" icon="trend" :panel="trends" variant="chart">
                <ul v-if="summary" class="st-summary-strip" aria-label="趋势概览">
                    <li class="st-summary-tile">
                        <span class="st-summary-glyph" aria-hidden="true"><Icon name="calendar" :size="16" /></span>
                        <span class="st-summary-copy">
                            <span class="st-summary-label">年份跨度</span>
                            <strong class="st-summary-value mono">{{ summary.span }}</strong>
                        </span>
                        <span class="st-summary-tag mono">{{ summary.years }} 年</span>
                    </li>
                    <li class="st-summary-tile">
                        <span class="st-summary-glyph" aria-hidden="true"><Icon name="stats" :size="16" /></span>
                        <span class="st-summary-copy">
                            <span class="st-summary-label">区间累计</span>
                            <strong class="st-summary-value mono">{{ formatCount(summary.total) }}</strong>
                        </span>
                        <span class="st-summary-tag">项</span>
                    </li>
                    <li class="st-summary-tile">
                        <span class="st-summary-glyph is-signal" aria-hidden="true"><Icon name="award" :size="16" /></span>
                        <span class="st-summary-copy">
                            <span class="st-summary-label">峰值年份</span>
                            <strong class="st-summary-value mono">{{ summary.peak.year }}</strong>
                        </span>
                        <span class="st-summary-tag mono">{{ formatCount(summary.peak.outputCount) }} 项</span>
                    </li>
                    <li class="st-summary-tile">
                        <span
                            class="st-summary-glyph"
                            :class="summary.yoy === null ? '' : summary.yoy > 0 ? 'is-up' : summary.yoy < 0 ? 'is-down' : ''"
                            aria-hidden="true"
                        >
                            <Icon :name="summary.yoy === null ? 'minus' : summary.yoy >= 0 ? 'arrow-up' : 'arrow-down'" :size="16" />
                        </span>
                        <span class="st-summary-copy">
                            <span class="st-summary-label">最新同比 · {{ summary.latest.year }}</span>
                            <strong
                                class="st-summary-value mono"
                                :class="summary.yoy === null ? '' : summary.yoy > 0 ? 'is-up' : summary.yoy < 0 ? 'is-down' : ''"
                            >{{ summary.yoyText }}</strong>
                        </span>
                        <span class="st-summary-tag mono">{{ formatCount(summary.latest.outputCount) }} 项</span>
                    </li>
                </ul>
                <TrendChart :points="points" />
            </StatsPanel>

            <section class="content-panel st-panel st-forecast-panel" aria-label="领域热点预测">
                <header class="st-panel-head">
                    <span class="st-panel-glyph" aria-hidden="true"><Icon name="forecast" :size="20" /></span>
                    <h2 class="st-panel-title">领域热点预测</h2>
                    <span v-if="forecastPending && forecast.data" class="st-panel-busy" role="status">
                        <Icon name="refresh" :size="14" class="is-spin" aria-hidden="true" />
                        <span>更新中</span>
                    </span>
                </header>

                <template v-if="forecastPending">
                    <p class="st-note is-loading" role="status">
                        <Icon name="refresh" :size="16" class="is-spin" aria-hidden="true" />
                        <span>正在读取预测…</span>
                    </p>
                    <SkeletonBlock v-if="!forecast.data" variant="chart" label="正在读取预测" />
                </template>

                <p v-if="forecast.message && !forecastPending" class="st-alert" role="alert">
                    <Icon name="warning" :size="16" aria-hidden="true" />
                    <span>{{ forecast.message }}</span>
                </p>

                <ForecastChart
                    v-if="forecast.data"
                    :data="forecast.data"
                    :metric-version="forecastMetric"
                    :refreshing="forecastPending"
                />

                <p
                    v-else-if="!forecastPending && !forecast.message"
                    class="st-unavailable"
                    role="status"
                >
                    <Icon name="warning" :size="18" aria-hidden="true" />
                    <span>{{ blockedMessage }}</span>
                </p>
            </section>
        </template>
    </div>
</template>