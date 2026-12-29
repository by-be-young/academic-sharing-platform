<script setup lang="ts">
import { computed, watch } from 'vue'

import Icon from '@/components/Icon.vue'
import MeterBar from '@/components/MeterBar.vue'
import RingGauge from '@/components/RingGauge.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatsPanel from '@/components/StatsPanel.vue'
import type { RingSegment } from '@/components/ui-types'
import { statistics } from '@/api/statistics'
import { usePanel } from '@/api/usePanel'
import { formatCount, typeLabel } from '@/api/format'
import {
    OUTPUT_ICONS,
    OUTPUT_TYPES,
    scopeOf,
    useStatsScope,
} from '@/composables/useStatsScope'

/**
 * 统计总览子页：有效成果、学者、机构三个指标块，
 * 用灰阶占比环与带图标的类型行表达四类成果构成，另列年份未知与机构未知两项口径提示。
 */
const state = useStatsScope()
const scope = computed(() => scopeOf(state.value))
const overview = usePanel(statistics.getStatsOverview, { keep: true })

watch(
    scope,
    (current) => {
        if (current) void overview.load(current)
        else overview.clear()
    },
    { immediate: true },
)

const totals = computed(() => overview.data?.snapshot?.result ?? null)

const TONES = ['ink', 'coast', 'muted', 'soft'] as const

const typeSegments = computed<RingSegment[]>(() => {
    const data = totals.value
    if (!data) return []
    return OUTPUT_TYPES.map((key, index) => ({
        label: typeLabel(key),
        value: data.outputsByType[key] ?? 0,
        tone: TONES[index % TONES.length],
    }))
})

function share(value: number, base: number): string {
    if (base <= 0) return '—'
    return `${Math.round((value / base) * 100)}%`
}

function typeCount(key: (typeof OUTPUT_TYPES)[number]): number {
    return totals.value?.outputsByType[key] ?? 0
}

function meterMax(): number {
    return Math.max(1, totals.value?.effectiveOutputs ?? 1)
}
</script>

<template>
    <div class="st-page">
        <StatePanel
            v-if="!scope"
            kind="empty"
            art="search"
            title="等待领域条件"
            message="在上方输入领域代码并查询，查看该领域的成果总量、类型构成与统计口径。"
        />

        <StatsPanel method="overview" v-else title="统计总览" icon="stats" :panel="overview" variant="panel">
            <template v-if="totals">
                <div class="st-kpis">
                    <article class="st-kpi is-primary">
                        <span class="st-kpi-glyph" aria-hidden="true"><Icon name="paper" :size="22" /></span>
                        <span class="st-kpi-label">有效成果</span>
                        <strong class="st-kpi-value mono">{{ formatCount(totals.effectiveOutputs) }}</strong>
                    </article>
                    <article class="st-kpi">
                        <span class="st-kpi-glyph" aria-hidden="true"><Icon name="user" :size="22" /></span>
                        <span class="st-kpi-label">学者</span>
                        <strong class="st-kpi-value mono">{{ formatCount(totals.scholars) }}</strong>
                    </article>
                    <article class="st-kpi">
                        <span class="st-kpi-glyph" aria-hidden="true"><Icon name="building" :size="22" /></span>
                        <span class="st-kpi-label">机构</span>
                        <strong class="st-kpi-value mono">{{ formatCount(totals.institutions) }}</strong>
                    </article>
                </div>

                <div class="st-split">
                    <div class="st-split-ring">
                        <RingGauge
                            :segments="typeSegments"
                            label="成果类型构成"
                            :value="formatCount(totals.effectiveOutputs)"
                            caption="有效成果"
                            :size="176"
                            :stroke="12"
                            :legend="false"
                            unit=" 项"
                        />
                    </div>

                    <ul class="st-type-list" aria-label="各类型成果数量与占比">
                        <li
                            v-for="(key, index) in OUTPUT_TYPES"
                            :key="key"
                            class="st-type-row"
                            :class="`is-tone-${index}`"
                        >
                            <span class="st-type-icon" aria-hidden="true">
                                <Icon :name="OUTPUT_ICONS[key]" :size="18" />
                            </span>
                            <span class="st-type-name">{{ typeLabel(key) }}</span>
                            <MeterBar
                                class="st-type-meter"
                                :label="typeLabel(key) + '占有效成果比例'"
                                :value="typeCount(key)"
                                :max="meterMax()"
                                size="sm"
                            />
                            <strong class="st-type-val mono">{{ formatCount(typeCount(key)) }}</strong>
                            <span class="st-type-share mono">{{ share(typeCount(key), totals.effectiveOutputs) }}</span>
                        </li>
                    </ul>
                </div>

                <div class="st-unknowns" aria-label="口径提示">
                    <div class="st-unknown">
                        <span class="st-unknown-glyph" aria-hidden="true"><Icon name="calendar" :size="18" /></span>
                        <span class="st-unknown-label">年份未知</span>
                        <strong class="st-unknown-value mono">{{ formatCount(totals.unknownYearOutputs) }}</strong>
                    </div>
                    <div class="st-unknown">
                        <span class="st-unknown-glyph" aria-hidden="true"><Icon name="building" :size="18" /></span>
                        <span class="st-unknown-label">机构未知</span>
                        <strong class="st-unknown-value mono">{{ formatCount(totals.unknownInstitutionOutputs) }}</strong>
                    </div>
                </div>
            </template>
        </StatsPanel>
    </div>
</template>