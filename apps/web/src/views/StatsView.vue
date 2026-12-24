<script setup lang="ts">
import PlotFrame from '@/components/PlotFrame.vue'
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import ScholarNetwork from '@/components/ScholarNetwork.vue'
import StatsPanel from '@/components/StatsPanel.vue'
import { statistics, type Scope } from '@/api/statistics'
import { usePanel } from '@/api/usePanel'
import type { OutputType } from '@/api/contract'
import { typeLabel } from '@/api/format'

const route = useRoute()
const field = ref(String(route.query.field ?? ''))
const institution = ref('')
const from = ref('')
const to = ref('')
const scholar = ref(String(route.query.scholar ?? ''))
const type = ref<OutputType | ''>('')
const target = ref('')
const scope = ref<Scope>()
const focus = ref('')
const rankingType = ref<OutputType>()
const overview = usePanel(statistics.getStatsOverview)
const ranking = usePanel(statistics.getInstitutionRankings)
const trends = usePanel(statistics.getFieldTrends)
const graph = usePanel(statistics.getScholarNetwork)
const centrality = usePanel(statistics.getNetworkCentrality)
const path = usePanel(statistics.getNetworkPath)
const forecast = usePanel(statistics.getFieldForecast)
const totals = computed(() => overview.data?.snapshot?.result)
const ranks = computed(() => ranking.data?.snapshot)
const network = computed(() => graph.data?.snapshot)
const points = computed(() => trends.data?.snapshot?.result ?? [])
const trendLabels = computed(() => points.value.map(p => p.year + ' 年 · ' + p.outputCount + ' 项'))
const maximum = computed(() => Math.max(1, ...points.value.map(point => point.outputCount)))
const invalidYears = computed(() => !!from.value && !!to.value && Number(from.value) > Number(to.value))
const types = ['paper', 'patent', 'project', 'award'] as const

/** 查询时复制筛选条件，编辑中的表单不能改变翻页和路径口径。 */
async function search() {
    if (!field.value || invalidYears.value) return
    const query: Scope = { field: field.value, institutionId: institution.value || undefined,
        yearFrom: from.value ? Number(from.value) : undefined, yearTo: to.value ? Number(to.value) : undefined }
    scope.value = query
    focus.value = scholar.value
    rankingType.value = type.value || undefined
    target.value = ''
    path.clear()
    graph.clear()
    centrality.clear()
    forecast.clear()
    void overview.load(query)
    void ranking.load(query, 1, rankingType.value)
    void trends.load(query)
    const id = focus.value
    if (id) {
        const pending = graph.load(id, query)
        const current = scope.value
        await pending
        if (scope.value !== current) return
        if (network.value?.dataStatus === 'available') {
            void centrality.load(id, network.value.meta.snapshotId)
        }
    }
    // 机构筛选只能经网络快照传递，避免把全领域预测误标为机构预测。
    if (!query.institutionId || network.value) void forecast.load(query, network.value?.meta.snapshotId)
}
function turn(page: number) {
    if (scope.value && ranks.value) void ranking.load(scope.value, page, rankingType.value, ranks.value.meta.snapshotId)
}
function findPath() {
    if (target.value && network.value) void path.load(focus.value, target.value, network.value.meta.snapshotId)
}
if (field.value) void search()
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="BRIEFING / 06" en="RESEARCH OBSERVATORY" title="统计分析"
            description="按领域查看成果分布、机构排名和历史趋势。填写学者 ID 可同时查询合作网络。" />
        <form class="filter-bar" @submit.prevent="search">
            <label>领域代码<input v-model.trim="field" required name="field" /></label>
            <label>起始年<input v-model="from" type="number" min="1" max="9999" /></label>
            <label>结束年<input v-model="to" type="number" min="1" max="9999" /></label>
            <label>机构 ID<input v-model.trim="institution" name="institution" /></label>
            <label>排名类型<select v-model="type"><option value="">全部成果</option>
                <option v-for="key in types" :key="key" :value="key">{{ typeLabel(key) }}</option>
            </select></label>
            <label>学者 ID<input v-model.trim="scholar" name="scholar" /></label>
            <ActionButton type="submit" variant="signal" text="查询统计" :disabled="!field || invalidYears" />
        </form>
        <p v-if="invalidYears" role="alert">起始年应早于或等于结束年。</p>
        <p v-if="!scope" class="notice">请输入领域代码，查询统计快照。</p>
        <template v-else>
            <p class="snapshot-meta">当前范围 · {{ scope.field }} · {{ scope.yearFrom ?? '不限' }} 至 {{ scope.yearTo ?? '不限' }}
                · {{ scope.institutionId || '全部机构' }} · 排名 {{ rankingType ? typeLabel(rankingType) : '全部成果' }}</p>
            <div class="analysis">
                <StatsPanel title="统计总览" :panel="overview">
                    <template v-if="totals">
                        <div class="profile-count">
                            <div><strong>{{ totals.effectiveOutputs }}</strong>有效成果</div>
                            <div><strong>{{ totals.scholars }}</strong>学者</div>
                            <div><strong>{{ totals.institutions }}</strong>机构</div>
                        </div>
                        <p v-for="key in types" :key="key">{{ typeLabel(key) }} · {{ totals.outputsByType[key] }}</p>
                        <p class="fine-print">年份未知 {{ totals.unknownYearOutputs }} · 机构未知 {{ totals.unknownInstitutionOutputs }}</p>
                    </template>
                </StatsPanel>
                <StatsPanel title="机构排名" :panel="ranking">
                    <template v-if="ranks">
                        <table class="data-table">
                            <thead><tr><th>排名</th><th>机构</th><th>成果</th><th>已认领</th></tr></thead>
                            <tbody><tr v-for="row in ranks.result" :key="row.institutionId">
                                <td>{{ row.rank }}</td><td>{{ row.name }}</td><td>{{ row.outputCount }}</td><td>{{ row.claimedOutputCount }}</td>
                            </tr></tbody>
                        </table>
                        <div v-if="ranks.total > ranks.size" class="section-heading">
                            <ActionButton size="xs" text="上一页" :disabled="ranks.page === 1" @click="turn(ranks.page - 1)" />
                            第 {{ ranks.page }} 页
                            <ActionButton size="xs" text="下一页" :disabled="ranks.page * ranks.size >= ranks.total" @click="turn(ranks.page + 1)" />
                        </div>
                    </template>
                </StatsPanel>
                <StatsPanel title="领域趋势" :panel="trends">
                    <PlotFrame title="领域趋势" :labels="trendLabels" v-slot="{ index, select }">
                        <svg viewBox="0 0 640 240" role="img" aria-label="历年成果数量">
                            <g v-for="(point, i) in points" :key="point.year" class="plot-mark" @click="select(i)"
                                :transform="'translate(' + (i + 0.5) * 640 / points.length + ' 202)'">
                                <rect :x="-240 / points.length" :width="480 / points.length" :y="-180 * point.outputCount / maximum"
                                    :height="180 * point.outputCount / maximum" :fill="index === i ? 'var(--asp-signal)' : 'var(--asp-coast)'" />
                                <text v-if="points.length <= 10 || index === i" y="26" text-anchor="middle" fill="currentColor">{{ point.year }}</text>
                                <rect :x="-320 / points.length" :width="640 / points.length" y="-202" height="240" fill="transparent" />
                            </g>
                        </svg>
                    </PlotFrame>
                    <div v-for="point in points" :key="point.year" class="trend">
                        <span>{{ point.year }}</span><meter min="0" :max="maximum" :value="point.outputCount" :aria-label="point.year + ' 年成果数'" />
                        <span>{{ point.outputCount }} 项 · {{ point.yearOnYear === null ? '无同比基期' : '同比 ' + (point.yearOnYear * 100).toFixed(1) + '%' }}</span>
                    </div>
                </StatsPanel>
                <section class="content-panel">
                    <h2>领域热点预测</h2>
                    <p v-if="forecast.loading || graph.loading" role="status">正在读取预测…</p>
                    <p v-else-if="forecast.message" role="alert">{{ forecast.message }}</p>
                    <template v-else-if="forecast.data">
                        <p class="snapshot-meta">预测快照 {{ forecast.data.snapshotId ?? '暂无' }}</p>
                        <p v-if="forecast.data.history.length" class="snapshot-meta">
                            历史截至 {{ forecast.data.history.at(-1)?.period }}
                            <span v-if="forecast.data.forecast.length"> · 预测起于 {{ forecast.data.forecast[0]?.period }}</span>
                            <span v-if="network && network.meta.snapshotId === forecast.data.snapshotId"> · 口径 {{ network.meta.metricVersion }}</span>
                        </p>
                        <h3>历史观测</h3>
                        <p v-for="point in forecast.data.history" :key="point.period">{{ point.period }} · {{ point.value }}</p>
                        <template v-if="forecast.data.state === 'ready'">
                            <h3>预测值 · {{ forecast.data.method }}</h3>
                            <p v-for="point in forecast.data.forecast" :key="point.period"><span class="tag">预测</span> {{ point.period }} · {{ point.value }}</p>
                            <p>平均绝对误差 {{ forecast.data.mae }} · 基线 {{ forecast.data.baselineMae }}</p>
                        </template>
                        <p v-else>预测不可用 · {{ forecast.data.state === 'insufficient_data' ? '历史数据不足' : '模型未通过评估' }}</p>
                    </template>
                    <p v-else>预测不可用 · 机构范围需填写学者 ID 并取得网络快照。</p>
                </section>
                <StatsPanel v-if="focus" class="wide" :title="'合作网络 · ' + focus" :panel="graph">
                    <template v-if="network">
                        <ScholarNetwork :graph="network.result" :focus="focus" :path="path.data?.scholarIds ?? []" />
                        <p v-if="centrality.loading">正在计算中心度…</p>
                        <p v-else-if="centrality.message" role="alert">{{ centrality.message }}</p>
                        <p v-else>度中心度 · {{ centrality.data?.degreeCentrality ?? '暂无可用快照' }}</p>
                        <form class="filter-bar" @submit.prevent="findPath">
                            <label>终点学者 ID<input v-model.trim="target" name="target" required @input="path.clear" /></label>
                            <ActionButton type="submit" text="查询合作路径" :disabled="!target || path.loading" />
                        </form>
                        <p v-if="path.loading">正在查询路径…</p>
                        <p v-else-if="path.message" role="alert">{{ path.message }}</p>
                        <p v-else-if="path.data?.state === 'no_path'">无路径 · 当前范围内未找到合作关系。</p>
                        <p v-else-if="path.data?.state === 'ready'">合作路径 · {{ path.data.scholarIds.join(' → ') }}</p>
                        <p v-else-if="path.data">路径快照不可用</p>
                    </template>
                </StatsPanel>
            </div>
        </template>
    </div>
</template>

<style scoped>
.analysis { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(100%, 26rem), 1fr)); gap: var(--asp-space-2); }
.analysis > section { min-width: 0; overflow-x: auto; }
.wide { grid-column: 1 / -1; }
.trend { display: flex; align-items: center; gap: var(--asp-space-2); margin-block: var(--asp-space-2); }
.trend meter { flex: 1; min-width: 0; }
</style>
