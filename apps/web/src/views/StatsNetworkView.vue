<script setup lang="ts">
import { computed, inject, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'

import Icon from '@/components/Icon.vue'
import MeterBar from '@/components/MeterBar.vue'
import ScholarNetwork from '@/components/ScholarNetwork.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatsPanel from '@/components/StatsPanel.vue'
import { statistics } from '@/api/statistics'
import { usePanel } from '@/api/usePanel'
import { formatDegree } from '@/api/format'
import {
    scopeOf,
    STATS_ADVANCED_KEY,
    STATS_SCHOLAR_NAME_KEY,
    useStatsScope,
} from '@/composables/useStatsScope'

/**
 * 合作网络子页：未指定学者时给出引导；指定后读取该领域范围的合作网络快照，
 * 再以同一 snapshotId 计算度中心度与查询合作路径（路径结果可回到学者门户）。
 * 范围或学者变化时丢弃旧路径与中心度，避免跨范围复用派生结果。
 */
const state = useStatsScope()
const openAdvanced = inject(STATS_ADVANCED_KEY, null)
const scholarName = inject(STATS_SCHOLAR_NAME_KEY, null)

const scope = computed(() => scopeOf(state.value))
const focus = computed(() => state.value.scholar)
const networkTitle = computed(() => {
    const name = scholarName?.value
    return '合作网络 · ' + (name || focus.value)
})

const graph = usePanel(statistics.getScholarNetwork, { keep: true })
const centrality = usePanel(statistics.getNetworkCentrality, { keep: true })
const path = usePanel(statistics.getNetworkPath)

const target = ref('')
let run = 0
let lastFocus = ''

async function load(): Promise<void> {
    const current = scope.value
    const id = focus.value

    target.value = ''
    path.clear()
    centrality.clear()

    if (!current || !id) {
        run++
        lastFocus = ''
        graph.clear()
        return
    }

    const token = ++run
    // 换学者时立即清空旧网络，避免把上一位学者的图挂在新标题下；同一位学者重查保留旧图并标记更新中。
    if (lastFocus !== id) graph.clear()
    lastFocus = id

    const pending = graph.load(id, current)
    await pending
    if (token !== run) return

    const snapshot = graph.data?.snapshot
    if (snapshot && snapshot.dataStatus === 'available') {
        void centrality.load(id, snapshot.meta.snapshotId)
    }
}

watch(
    () => state.value,
    () => {
        void load()
    },
    { immediate: true },
)

const network = computed(() => graph.data?.snapshot?.result ?? null)
const centralityNumber = computed(() => {
    const value = centrality.data?.degreeCentrality
    return typeof value === 'number' && Number.isFinite(value) ? value : null
})
const centralityValue = computed(() => {
    if (!centrality.data) return '暂无可用快照'
    return centralityNumber.value === null ? '暂无可用快照' : formatDegree(centralityNumber.value)
})

function findPath(): void {
    const snapshot = graph.data?.snapshot
    if (!target.value || !snapshot) return
    void path.load(focus.value, target.value, snapshot.meta.snapshotId)
}
</script>

<template>
    <div class="st-page">
        <StatePanel
            v-if="!scope"
            kind="empty"
            art="search"
            title="等待领域条件"
            message="在上方选择学科方向并查询，再选择学者查看合作网络。"
        />

        <StatePanel
            v-else-if="!focus"
            kind="empty"
            art="search"
            title="尚未指定学者"
            message="打开范围条的筛选，点选最近成果作者或按姓名搜索学者，即可查看合作网络、度中心度与合作路径。"
        >
            <button v-if="openAdvanced" type="button" class="st-search" @click="openAdvanced('scholar')">
                <Icon name="filter" :size="16" aria-hidden="true" />
                <span>选择学者</span>
            </button>
        </StatePanel>

        <StatsPanel
            v-else
            method="network"
            :title="networkTitle"
            icon="network"
            :panel="graph"
            variant="panel"
            class="st-network-panel"
        >
            <template v-if="network">
                <ScholarNetwork
                    :graph="network"
                    :focus="focus"
                    :path="path.data?.scholarIds ?? []"
                />

                <div class="st-net-grid">
                    <div class="st-net-card" aria-live="polite">
                        <div class="st-net-card-head">
                            <span class="st-kpi-glyph" aria-hidden="true"><Icon name="share" :size="20" /></span>
                            <span class="st-kpi-label">度中心度</span>
                            <span class="st-net-card-unit mono">0–1</span>
                        </div>
                        <p v-if="centrality.loading" class="st-note is-loading" role="status">
                            <Icon name="refresh" :size="16" class="is-spin" aria-hidden="true" />
                            <span>正在计算中心度…</span>
                        </p>
                        <p v-else-if="centrality.message" class="st-alert" role="alert">
                            <Icon name="warning" :size="16" aria-hidden="true" />
                            <span>{{ centrality.message }}</span>
                        </p>
                        <template v-else>
                            <strong class="st-net-degree mono">{{ centralityValue }}</strong>
                            <MeterBar
                                v-if="centralityNumber !== null"
                                class="st-net-degree-meter"
                                label="度中心度占满刻度比例"
                                :value="centralityNumber"
                                :max="1"
                                size="sm"
                            />
                        </template>
                        <span class="st-net-hint">
                            基于 <span class="mono">{{ network.calculationNodeCount }}</span> 人网络快照
                        </span>
                    </div>

                    <form class="st-net-path" @submit.prevent="findPath">
                        <div class="st-net-target">
                            <span id="st-net-target-label" class="st-net-target-label">
                                <Icon name="link" :size="16" aria-hidden="true" />终点学者 ID
                            </span>
                            <span class="st-net-target-row">
                                <input
                                    v-model.trim="target"
                                    name="target"
                                    aria-labelledby="st-net-target-label"
                                    placeholder="输入终点学者 ID"
                                    autocomplete="off"
                                    required
                                    @input="path.clear()"
                                />
                                <button
                                    type="submit"
                                    class="st-search"
                                    :disabled="!target || path.loading"
                                >
                                    <Icon name="search" :size="16" aria-hidden="true" />
                                    <span>查询合作路径</span>
                                </button>
                            </span>
                        </div>

                        <p v-if="path.loading" class="st-note is-loading" role="status">
                            <Icon name="refresh" :size="16" class="is-spin" aria-hidden="true" />
                            <span>正在查询路径…</span>
                        </p>
                        <p v-else-if="path.message" class="st-alert" role="alert">
                            <Icon name="warning" :size="16" aria-hidden="true" />
                            <span>{{ path.message }}</span>
                        </p>
                        <div v-else-if="path.data?.state === 'no_path'" class="st-note" role="status">
                            <Icon name="unclaimed" :size="16" aria-hidden="true" />
                            <span>无路径 · 当前范围内未找到合作关系。</span>
                        </div>
                        <p v-else-if="path.data?.state === 'ready'" class="st-path-result">
                            <span class="st-path-label">合作路径 ·</span>
                            <span class="st-path-chain">
                                <template
                                    v-for="(id, index) in path.data.scholarIds"
                                    :key="id + '-' + index"
                                >
                                    <RouterLink
                                        class="st-path-node mono"
                                        :to="{ name: 'scholar-detail', params: { id } }"
                                    >{{ id }}</RouterLink>
                                    <template v-if="index < path.data.scholarIds.length - 1">
                                        <Icon name="forward" :size="14" aria-hidden="true" />
                                        <span class="sr-only"> → </span>
                                    </template>
                                </template>
                            </span>
                        </p>
                        <p v-else-if="path.data" class="st-note" role="status">
                            <Icon name="warning" :size="16" aria-hidden="true" />
                            <span>路径快照不可用</span>
                        </p>
                    </form>
                </div>
            </template>

            <template #error-help>
                <div class="st-net-error-help" role="status">
                    <p class="st-net-error-text">
                        <Icon name="filter" :size="16" aria-hidden="true" />
                        <span>可缩小上方年份范围，或调整筛选更换学者后重新查询。</span>
                    </p>
                    <button v-if="openAdvanced" type="button" class="st-empty-link" @click="openAdvanced('scholar')">
                        <Icon name="filter" :size="14" aria-hidden="true" />
                        <span>调整范围</span>
                    </button>
                </div>
            </template>
        </StatsPanel>
    </div>
</template>