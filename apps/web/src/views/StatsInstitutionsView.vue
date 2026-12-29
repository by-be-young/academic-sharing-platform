<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import Chip from '@/components/Chip.vue'
import Icon from '@/components/Icon.vue'
import Segmented from '@/components/Segmented.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatsPanel from '@/components/StatsPanel.vue'
import type { SegmentedOption } from '@/components/ui-types'
import type { OutputType } from '@/api/contract'
import { statistics, type Ranking } from '@/api/statistics'
import { usePanel } from '@/api/usePanel'
import { formatCount, typeLabel } from '@/api/format'
import {
    OUTPUT_ICONS,
    OUTPUT_TYPES,
    scopeOf,
    toStatsQuery,
    useStatsScope,
} from '@/composables/useStatsScope'

/**
 * 机构排名子页：条形榜为主视图（长度编码成果量，信号黄段编码已认领量），
 * 可切到等价表格；翻页固定首次响应的 snapshotId，范围或类型变化后丢弃旧快照。
 */
const route = useRoute()
const router = useRouter()
const state = useStatsScope()
const scope = computed(() => scopeOf(state.value))
const rankType = computed<OutputType | ''>(() => state.value.type)

const ranking = usePanel(statistics.getInstitutionRankings, { keep: true })
const view = ref<'bars' | 'table'>('bars')

const viewOptions: SegmentedOption[] = [
    { value: 'bars', label: '条形', icon: 'rank' },
    { value: 'table', label: '表格', icon: 'rows' },
]

const snapshotId = ref<string>()
let run = 0

const ranks = computed(() => ranking.data?.snapshot ?? null)
const rows = computed<Ranking[]>(() => ranks.value?.result ?? [])
const maxCount = computed(() => Math.max(1, ...rows.value.map((row) => row.outputCount)))

async function load(pageNo: number, typed: OutputType | '', keepSnapshot: boolean): Promise<void> {
    const current = scope.value
    if (!current) return
    const token = ++run
    const fixed = keepSnapshot ? snapshotId.value : undefined
    await ranking.load(current, pageNo, typed || undefined, fixed)
    if (token !== run) return
    const snapshot = ranking.data?.snapshot
    if (snapshot) {
        snapshotId.value = snapshot.meta.snapshotId
    } else if (!keepSnapshot) {
        snapshotId.value = undefined
    }
}

watch(
    () => state.value,
    (next) => {
        if (!scope.value) {
            ranking.clear()
            snapshotId.value = undefined
            return
        }
        void load(1, next.type, false)
    },
    { immediate: true },
)

function setType(next: OutputType | ''): void {
    if (next === state.value.type) return
    const query = { ...toStatsQuery(state.value) }
    if (next) query.type = next
    else delete query.type
    void router.replace({ name: String(route.name ?? 'stats-institutions'), query })
}

function turn(pageNo: number): void {
    if (pageNo < 1) return
    void load(pageNo, rankType.value, true)
}

/** 条形宽度：默认相对本页最大值；传入 base 时相对该基准（用于已认领占成果的比例）。 */
function barWidth(value: number, base?: number): string {
    const denominator = base ?? maxCount.value
    if (denominator <= 0) return '0%'
    return `${Math.min(100, Math.max(0, (value / denominator) * 100))}%`
}

function pageCount(): number {
    if (!ranks.value) return 1
    return Math.max(1, Math.ceil(ranks.value.total / ranks.value.size))
}
</script>

<template>
    <div class="st-page">
        <StatePanel
            v-if="!scope"
            kind="empty"
            art="search"
            title="等待领域条件"
            message="在上方输入领域代码并查询，查看机构成果排名与认领情况。"
        />

        <StatsPanel method="ranking" v-else title="机构排名" icon="rank" :panel="ranking" variant="row">
            <template v-if="ranks">
                <div class="st-toolbar">
                    <div class="st-rank-types" role="group" aria-label="排名类型">
                        <Chip
                            label="全部成果"
                            icon="grid"
                            :pressed="rankType === ''"
                            @toggle="setType('')"
                        />
                        <Chip
                            v-for="key in OUTPUT_TYPES"
                            :key="key"
                            :label="typeLabel(key)"
                            :icon="OUTPUT_ICONS[key]"
                            :pressed="rankType === key"
                            @toggle="setType(key)"
                        />
                    </div>
                    <Segmented v-model="view" :options="viewOptions" label="排名视图" size="sm" />
                </div>

                <div v-if="!rows.length" class="st-empty" role="status">
                    <div class="st-empty-art" aria-hidden="true">
                        <span class="st-empty-building"><Icon name="building" :size="20" /></span>
                        <span class="st-empty-bars">
                            <i v-for="(height, index) in [46, 72, 34, 58]" :key="index" :style="{ height: height + '%' }" />
                        </span>
                    </div>
                    <div class="st-empty-copy">
                        <span class="st-empty-eyebrow">机构维度 · 暂无排行</span>
                        <strong>当前范围暂无机构排名</strong>
                        <p>成果的机构字段均为“未知”，机构排名只统计已知机构。</p>
                        <div class="st-empty-links">
                            <RouterLink
                                class="st-empty-link"
                                :to="{ name: 'stats-overview', query: toStatsQuery(state) }"
                            >
                                <Icon name="stats" :size="15" aria-hidden="true" />
                                <span>看成果总览</span>
                            </RouterLink>
                            <RouterLink
                                class="st-empty-link"
                                :to="{ name: 'stats-trends', query: toStatsQuery(state) }"
                            >
                                <Icon name="trend" :size="15" aria-hidden="true" />
                                <span>看年度趋势</span>
                            </RouterLink>
                        </div>
                    </div>
                </div>

                <template v-else>
                    <ul v-if="view === 'bars'" class="st-legend st-rank-legend" aria-label="条形图例">
                        <li><i class="st-swatch is-bar" aria-hidden="true" /><span>成果总量</span></li>
                        <li><i class="st-swatch is-claimed" aria-hidden="true" /><span>已认领</span></li>
                    </ul>

                    <ol v-if="view === 'bars'" class="st-bars" aria-label="机构成果排名">
                        <li
                            v-for="(row, index) in rows"
                            :key="row.institutionId"
                            class="st-bar-row"
                            :style="{ '--i': index }"
                        >
                            <span class="st-bar-rank mono" :class="{ 'is-top': row.rank <= 3 }">
                                {{ row.rank }}
                            </span>
                            <div class="st-bar-main">
                                <div class="st-bar-line">
                                    <span class="st-bar-name">{{ row.name }}</span>
                                    <span class="st-bar-nums">
                                        <strong class="mono">{{ formatCount(row.outputCount) }}</strong>
                                        <small>项</small>
                                        <span
                                            class="st-bar-claimed"
                                            :title="`已认领 ${formatCount(row.claimedOutputCount)} 项`"
                                        >
                                            <Icon name="claim" :size="14" aria-hidden="true" />
                                            <span class="mono">{{ formatCount(row.claimedOutputCount) }}</span>
                                            <span class="sr-only">已认领</span>
                                        </span>
                                    </span>
                                </div>
                                <div
                                    class="st-bar-track"
                                    role="img"
                                    :aria-label="`${row.name}：${formatCount(row.outputCount)} 项成果，其中已认领 ${formatCount(row.claimedOutputCount)} 项`"
                                >
                                    <span
                                        class="st-bar-fill"
                                        :style="{ width: barWidth(row.outputCount) }"
                                    >
                                        <span
                                            class="st-bar-claimed-fill"
                                            :style="{ width: barWidth(row.claimedOutputCount, row.outputCount) }"
                                        />
                                    </span>
                                </div>
                            </div>
                        </li>
                    </ol>

                    <div v-else class="st-table-wrap">
                        <table class="data-table st-table">
                            <thead>
                                <tr>
                                    <th scope="col">排名</th>
                                    <th scope="col">机构</th>
                                    <th scope="col">成果</th>
                                    <th scope="col">已认领</th>
                                </tr>
                            </thead>
                            <tbody>
                                <tr v-for="row in rows" :key="row.institutionId">
                                    <td class="mono">{{ row.rank }}</td>
                                    <td>{{ row.name }}</td>
                                    <td class="mono">
                                        <span class="st-cell-label">成果 </span>{{ formatCount(row.outputCount) }}
                                    </td>
                                    <td class="mono">
                                        <span class="st-cell-label">已认领 </span>{{ formatCount(row.claimedOutputCount) }}
                                    </td>
                                </tr>
                            </tbody>
                        </table>
                    </div>

                    <div v-if="ranks.total > ranks.size" class="st-pager">
                        <span class="st-pager-total">
                            共 <strong class="mono">{{ formatCount(ranks.total) }}</strong> 家机构
                        </span>
                        <div class="st-pager-buttons">
                            <button
                                type="button"
                                class="st-page-btn"
                                :disabled="ranks.page === 1 || ranking.loading"
                                @click="turn(ranks.page - 1)"
                            >
                                <Icon name="back" :size="16" aria-hidden="true" />
                                <span>上一页</span>
                            </button>
                            <span class="st-page-num mono">{{ ranks.page }} / {{ pageCount() }}</span>
                            <button
                                type="button"
                                class="st-page-btn"
                                :disabled="ranks.page * ranks.size >= ranks.total || ranking.loading"
                                @click="turn(ranks.page + 1)"
                            >
                                <span>下一页</span>
                                <Icon name="forward" :size="16" aria-hidden="true" />
                            </button>
                        </div>
                    </div>
                </template>
            </template>
        </StatsPanel>
    </div>
</template>