<script setup lang="ts">
/**
 * 页面 06 统计分析：只经网关读取 stats-service 快照接口。
 * 领域必填；各面板独立加载与失败降级，范围、快照标识与数据时间随结果展示。
 * 缺失快照（not_generated）、刷新中、刷新失败与真实零值（ready + no_data）分开呈现。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import FieldForecastPanel from '@/components/FieldForecastPanel.vue'
import PageHeading from '@/components/PageHeading.vue'
import ScholarNetworkGraph from '@/components/ScholarNetworkGraph.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatsSnapshotMeta from '@/components/StatsSnapshotMeta.vue'
import { ApiError, api, toApiError } from '@/api/client'
import type {
    FieldForecast,
    Network,
    NetworkCentrality,
    NetworkPath,
    OutputType,
    Rankings,
    RelatedResults,
    StatsOverview,
    Trends,
} from '@/api/contract'
import { formatAsOf, formatRelatedDate, typeLabel } from '@/api/format'

type PanelStatus = 'idle' | 'loading' | 'ready' | 'forbidden' | 'error'

const route = useRoute()
const router = useRouter()

const field = ref('')
const yearFrom = ref('')
const yearTo = ref('')
const institutionId = ref('')
const startScholarId = ref('')
const targetScholarId = ref('')
const rankType = ref<OutputType | ''>('')
const rankPage = ref(1)
const rankSize = 10
const rankSnapshotId = ref<string | null>(null)
const relatedOutputId = ref('')

const overviewStatus = ref<PanelStatus>('idle')
const overview = ref<StatsOverview | null>(null)
const overviewError = ref<ApiError | null>(null)
const rankStatus = ref<PanelStatus>('idle')
const rankings = ref<Rankings | null>(null)
const rankError = ref<ApiError | null>(null)
const trendsStatus = ref<PanelStatus>('idle')
const trends = ref<Trends | null>(null)
const trendsError = ref<ApiError | null>(null)
const networkStatus = ref<PanelStatus>('idle')
const network = ref<Network | null>(null)
const networkError = ref<ApiError | null>(null)
const pathStatus = ref<PanelStatus>('idle')
const path = ref<NetworkPath | null>(null)
const pathError = ref<ApiError | null>(null)
const centralityStatus = ref<PanelStatus>('idle')
const centrality = ref<NetworkCentrality | null>(null)
const centralityError = ref<ApiError | null>(null)
const forecastStatus = ref<PanelStatus>('idle')
const forecast = ref<FieldForecast | null>(null)
const forecastError = ref<ApiError | null>(null)
const relatedStatus = ref<PanelStatus>('idle')
const related = ref<RelatedResults | null>(null)
const relatedError = ref<ApiError | null>(null)
const analysisSnapshotId = ref<string | null>(null)

/** 每类请求独立编号；刷新或范围切换后，迟到的旧响应不得覆盖新状态。 */
let overviewSeq = 0
let rankSeq = 0
let trendsSeq = 0
let forecastSeq = 0
let networkSeq = 0
let centralitySeq = 0
let pathSeq = 0
let relatedSeq = 0

function adoptSnapshot(snapshotId: string | null | undefined): void {
    if (snapshotId) analysisSnapshotId.value = snapshotId
}

const TYPE_OPTIONS: Array<{ value: OutputType | ''; label: string }> = [
    { value: '', label: '全部类型' },
    { value: 'paper', label: '论文' },
    { value: 'patent', label: '专利' },
    { value: 'project', label: '项目' },
    { value: 'award', label: '获奖' },
]

function queryValue(key: string): string {
    const raw = route.query[key]
    return typeof raw === 'string' ? raw : ''
}

function parseYear(value: string): number | undefined {
    const trimmed = value.trim()
    if (!trimmed) return undefined
    const parsed = Number(trimmed)
    return Number.isInteger(parsed) && parsed > 0 ? parsed : NaN
}

const hasField = computed(() => field.value.trim() !== '')

/** 统一构造统计范围；年份非法时保留 NaN 让服务按 400 校验并在面板显示错误。 */
const scopeQuery = computed(() => {
    if (!hasField.value) return null
    return {
        field: field.value.trim(),
        yearFrom: parseYear(yearFrom.value),
        yearTo: parseYear(yearTo.value),
        institutionId: institutionId.value.trim() || undefined,
    }
})

const rankTotalPages = computed(() => {
    const snapshot = rankings.value?.snapshot
    if (!snapshot) return 1
    return Math.max(1, Math.ceil(snapshot.total / Math.max(1, snapshot.size)))
})

const pathNames = computed(() =>
    (path.value?.scholarIds ?? []).map((id) => ({
        id,
        name: network.value?.snapshot?.result.nodes.find((node) => node.id === id)?.name ?? id,
    })),
)

const selectedNode = computed(
    () => network.value?.snapshot?.result.nodes.find((node) => node.id === startScholarId.value) ?? null,
)

function resetPanelState(): void {
    overviewSeq++
    rankSeq++
    trendsSeq++
    forecastSeq++
    networkSeq++
    centralitySeq++
    pathSeq++
    relatedSeq++
    analysisSnapshotId.value = null
    overview.value = null
    overviewStatus.value = 'idle'
    overviewError.value = null
    rankings.value = null
    rankStatus.value = 'idle'
    rankError.value = null
    rankSnapshotId.value = null
    rankPage.value = 1
    trends.value = null
    trendsStatus.value = 'idle'
    trendsError.value = null
    network.value = null
    networkStatus.value = 'idle'
    networkError.value = null
    path.value = null
    pathStatus.value = 'idle'
    pathError.value = null
    centrality.value = null
    centralityStatus.value = 'idle'
    centralityError.value = null
    forecast.value = null
    forecastStatus.value = 'idle'
    forecastError.value = null
    related.value = null
    relatedStatus.value = 'idle'
    relatedError.value = null
}

/** URL 是范围与深链条件的唯一事实源；从未知路径进入时也不沿用上一次筛选。 */
function syncFromRoute(): void {
    field.value = queryValue('field')
    yearFrom.value = queryValue('yearFrom')
    yearTo.value = queryValue('yearTo')
    institutionId.value = queryValue('institutionId')
    startScholarId.value = queryValue('scholarId')
    targetScholarId.value = queryValue('targetScholarId')
    rankType.value = (queryValue('type') as OutputType | '') || ''
    tiedPageFromRoute()
    relatedOutputId.value = queryValue('outputId')
    rankSnapshotId.value = null
    resetPanelState()
}

function tiedPageFromRoute(): void {
    const parsed = Number(queryValue('rankPage'))
    rankPage.value = Number.isInteger(parsed) && parsed > 0 ? parsed : 1
}

function errorStatus(error: ApiError): PanelStatus {
    return error.isForbidden ? 'forbidden' : 'error'
}

function buildScopeQuery() {
    const query = scopeQuery.value
    return query ? { ...query } : null
}

async function loadOverview(): Promise<void> {
    const query = buildScopeQuery()
    if (!query) return
    const seq = ++overviewSeq
    overviewStatus.value = 'loading'
    overviewError.value = null
    try {
        const data = await api.getStatsOverview(query)
        if (seq !== overviewSeq) return
        overview.value = data
        adoptSnapshot(data.snapshot?.meta.snapshotId)
        overviewStatus.value = 'ready'
    } catch (error) {
        if (seq !== overviewSeq) return
        overviewError.value = toApiError(error, '统计总览读取失败')
        overviewStatus.value = errorStatus(overviewError.value)
    }
}

async function loadRankings(reset: boolean): Promise<void> {
    const query = buildScopeQuery()
    if (!query) return
    if (reset) {
        rankPage.value = 1
        rankSnapshotId.value = null
        if (queryValue('rankPage')) {
            const next = { ...route.query }
            delete next.rankPage
            void router.replace({ query: next })
        }
    }
    const seq = ++rankSeq
    rankStatus.value = 'loading'
    rankError.value = null
    try {
        const data = await api.getInstitutionRankings({
            ...query,
            type: rankType.value || undefined,
            page: rankPage.value,
            size: rankSize,
            snapshotId: rankSnapshotId.value ?? analysisSnapshotId.value ?? undefined,
        })
        if (seq !== rankSeq) return
        rankings.value = data
        rankSnapshotId.value = data.snapshot?.meta.snapshotId ?? rankSnapshotId.value
        adoptSnapshot(data.snapshot?.meta.snapshotId)
        rankStatus.value = 'ready'
    } catch (error) {
        if (seq !== rankSeq) return
        rankError.value = toApiError(error, '机构排名读取失败')
        rankStatus.value = errorStatus(rankError.value)
    }
}

async function loadTrends(): Promise<void> {
    const query = buildScopeQuery()
    if (!query) return
    const seq = ++trendsSeq
    trendsStatus.value = 'loading'
    trendsError.value = null
    try {
        const data = await api.getFieldTrends(query)
        if (seq !== trendsSeq) return
        trends.value = data
        adoptSnapshot(data.snapshot?.meta.snapshotId)
        trendsStatus.value = 'ready'
    } catch (error) {
        if (seq !== trendsSeq) return
        trendsError.value = toApiError(error, '领域趋势读取失败')
        trendsStatus.value = errorStatus(trendsError.value)
    }
}

async function loadForecast(): Promise<void> {
    const query = buildScopeQuery()
    if (!query) return
    const seq = ++forecastSeq
    forecastStatus.value = 'loading'
    forecastError.value = null
    try {
        const data = await api.getFieldForecast(query.field, {
            yearFrom: query.yearFrom,
            yearTo: query.yearTo,
            snapshotId: analysisSnapshotId.value ?? undefined,
        })
        if (seq !== forecastSeq) return
        forecast.value = data
        adoptSnapshot(data.snapshotId)
        forecastStatus.value = 'ready'
    } catch (error) {
        if (seq !== forecastSeq) return
        forecastError.value = toApiError(error, '领域预测读取失败')
        forecastStatus.value = errorStatus(forecastError.value)
    }
}

async function loadNetwork(): Promise<void> {
    const query = buildScopeQuery()
    if (!query || !startScholarId.value) return
    const seq = ++networkSeq
    networkStatus.value = 'loading'
    networkError.value = null
    try {
        const data = await api.getScholarNetwork(startScholarId.value, {
            ...query,
            snapshotId: analysisSnapshotId.value ?? undefined,
        })
        if (seq !== networkSeq) return
        network.value = data
        adoptSnapshot(data.snapshot?.meta.snapshotId)
        networkStatus.value = 'ready'
    } catch (error) {
        if (seq !== networkSeq) return
        networkError.value = toApiError(error, '合作网络读取失败')
        networkStatus.value = errorStatus(networkError.value)
    }
}

async function loadCentrality(): Promise<void> {
    const query = buildScopeQuery()
    if (!query || !startScholarId.value) return
    const seq = ++centralitySeq
    centralityStatus.value = 'loading'
    centralityError.value = null
    try {
        const data = await api.getNetworkCentrality(startScholarId.value, {
            field: query.field,
            institutionId: query.institutionId,
            snapshotId: analysisSnapshotId.value ?? undefined,
        })
        if (seq !== centralitySeq) return
        centrality.value = data
        adoptSnapshot(data.snapshotId)
        centralityStatus.value = 'ready'
    } catch (error) {
        if (seq !== centralitySeq) return
        centralityError.value = toApiError(error, '中心度读取失败')
        centralityStatus.value = errorStatus(centralityError.value)
    }
}

async function loadPath(): Promise<void> {
    const query = buildScopeQuery()
    if (!query || !startScholarId.value || !targetScholarId.value.trim()) return
    const seq = ++pathSeq
    pathStatus.value = 'loading'
    pathError.value = null
    try {
        const data = await api.getNetworkPath(startScholarId.value, {
            targetScholarId: targetScholarId.value.trim(),
            field: query.field,
            institutionId: query.institutionId,
            snapshotId: analysisSnapshotId.value ?? undefined,
        })
        if (seq !== pathSeq) return
        path.value = data
        adoptSnapshot(data.snapshotId)
        pathStatus.value = 'ready'
    } catch (error) {
        if (seq !== pathSeq) return
        pathError.value = toApiError(error, '合作路径读取失败')
        pathStatus.value = errorStatus(pathError.value)
    }
}

async function loadRelated(): Promise<void> {
    const id = relatedOutputId.value.trim()
    if (!id) {
        relatedStatus.value = 'idle'
        related.value = null
        return
    }
    const seq = ++relatedSeq
    relatedStatus.value = 'loading'
    relatedError.value = null
    try {
        const data = await api.getRelated(id)
        if (seq !== relatedSeq) return
        related.value = data
        relatedStatus.value = 'ready'
    } catch (error) {
        if (seq !== relatedSeq) return
        relatedError.value = toApiError(error, '相关成果读取失败')
        relatedStatus.value = errorStatus(relatedError.value)
    }
}

function loadScopePanels(): void {
    void loadOverview()
    void loadRankings(true)
    void loadTrends()
    void loadForecast()
    if (startScholarId.value) {
        void loadNetwork()
        void loadCentrality()
    }
    void loadRelated()
}

/** 路由范围变化：清空旧范围的选择、页码、快照绑定后再加载。 */
function handleRouteChange(): void {
    syncFromRoute()
    if (!hasField.value) {
        void loadRelated()
        return
    }
    loadScopePanels()
}

watch(() => route.fullPath, handleRouteChange, { immediate: true })

function applyScope(): void {
    const next: Record<string, string> = {}
    if (field.value.trim()) next.field = field.value.trim()
    if (yearFrom.value.trim()) next.yearFrom = yearFrom.value.trim()
    if (yearTo.value.trim()) next.yearTo = yearTo.value.trim()
    if (institutionId.value.trim()) next.institutionId = institutionId.value.trim()
    if (route.query.scholarId && typeof route.query.scholarId === 'string') next.scholarId = route.query.scholarId
    const resolved = router.resolve({ path: '/stats', query: next }).fullPath
    if (resolved === route.fullPath) handleRouteChange()
    else void router.push({ path: '/stats', query: next })
}

function resetScope(): void {
    field.value = ''
    yearFrom.value = ''
    yearTo.value = ''
    institutionId.value = ''
    startScholarId.value = ''
    targetScholarId.value = ''
    rankType.value = ''
    relatedOutputId.value = ''
    void router.push({ path: '/stats' })
}

function changeRankType(): void {
    void loadRankings(true)
}

function changeRankPage(next: number): void {
    if (next < 1 || next > rankTotalPages.value) return
    rankPage.value = next
    void loadRankings(false)
}

function selectNode(id: string): void {
    if (id === startScholarId.value) return
    startScholarId.value = id
    if (targetScholarId.value === id) targetScholarId.value = ''
    path.value = null
    pathStatus.value = 'idle'
    void loadNetwork()
    void loadCentrality()
}

function queryNetwork(): void {
    if (!startScholarId.value.trim()) return
    void loadNetwork()
    void loadCentrality()
}

function queryPath(): void {
    void loadPath()
}

function applyRelated(): void {
    const next = { ...route.query }
    if (relatedOutputId.value.trim()) next.outputId = relatedOutputId.value.trim()
    else delete next.outputId
    const resolved = router.resolve({ path: '/stats', query: next }).fullPath
    if (resolved === route.fullPath) void loadRelated()
    else void router.push({ path: '/stats', query: next })
}

function pathStateText(state: NetworkPath['state']): string {
    if (state === 'no_path') return '当前范围内未找到合作路径（no_path）。无路径不等于网络加载失败。'
    if (state === 'not_generated') return '统计快照尚未生成，无法计算合作路径。'
    if (state === 'refresh_failed') return '统计快照刷新失败，无法计算合作路径。'
    return '已找到合作路径。'
}

function centralityStateText(state: NetworkCentrality['state']): string {
    if (state === 'not_generated') return '统计快照尚未生成，度中心度未生成。'
    if (state === 'refresh_failed') return '统计快照刷新失败，度中心度不可用。'
    return ''
}

function trendsEmpty(data: Trends): boolean {
    return data.snapshot !== null && data.snapshot.result.length === 0
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="BRIEFING / 08" en="RESEARCH OBSERVATORY" title="研究，呈现新的轮廓"
            description="在明确的数据范围中，观察成果分布与研究之间的连接。统计结果来自已发布快照。" />
        <form class="filter-bar" @submit.prevent="applyScope">
            <div>
                <label for="stats-field">领域代码（必填）</label>
                <input id="stats-field" v-model="field" type="text" placeholder="如 0812" autocomplete="off" />
            </div>
            <div>
                <label for="stats-year-from">起始自然年（UTC）</label>
                <input id="stats-year-from" v-model="yearFrom" type="number" min="1" inputmode="numeric" placeholder="可选" />
            </div>
            <div>
                <label for="stats-year-to">结束自然年（UTC）</label>
                <input id="stats-year-to" v-model="yearTo" type="number" min="1" inputmode="numeric" placeholder="可选" />
            </div>
            <div>
                <label for="stats-institution">署名机构 ID</label>
                <input id="stats-institution" v-model="institutionId" type="text" placeholder="可选" />
            </div>
            <div class="filter-actions">
                <ActionButton text="应用范围" size="sm" variant="signal" type="submit" />
                <button class="text-button" type="button" @click="resetScope">清空范围</button>
            </div>
        </form>

        <StatePanel v-if="!hasField" kind="empty" title="请先选择领域"
            message="统计总览、机构排名、领域趋势与合作网络都要求先提供领域代码，不把全领域当作空字符串提交。" />

        <div v-else class="analytics-grid">
            <section class="content-panel wide-panel" aria-labelledby="stats-overview-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">01 / OVERVIEW</span>
                        <h2 id="stats-overview-title">统计总览</h2>
                    </div>
                    <ActionButton text="重试总览" size="xs" :rail="false" @click="loadOverview" />
                </div>
                <StatePanel v-if="overviewStatus === 'loading'" kind="loading" title="正在读取统计总览" message="正在从网关读取快照。" />
                <StatePanel v-else-if="overviewStatus === 'forbidden'" kind="forbidden" title="无权查看统计总览"
                    message="当前身份没有访问该统计范围的权限。" />
                <StatePanel v-else-if="overviewStatus === 'error'" kind="error" title="统计总览暂时不可用"
                    :message="`${overviewError?.message ?? '请求失败'}（traceId: ${overviewError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadOverview" />
                </StatePanel>
                <template v-else-if="overviewStatus === 'ready' && overview">
                    <StatsSnapshotMeta :meta="overview.snapshot?.meta ?? null" :state="overview.state"
                        :data-status="overview.snapshot?.dataStatus ?? null" />
                    <StatePanel v-if="overview.state === 'not_generated'" kind="empty" title="统计快照尚未生成"
                        message="尚无可用结果；缺失结果不显示为 0。" />
                    <p v-else-if="overview.state === 'refreshing'" class="notice" role="status">
                        快照正在刷新，当前展示上次可用快照{{
                            overview.snapshot ? `（数据截至 ${formatAsOf(overview.snapshot.meta.dataAsOf)}）` : ''
                        }}。
                    </p>
                    <p v-if="overview.state === 'refresh_failed'" class="notice" role="alert">
                        刷新失败，当前展示上次可用快照{{
                            overview.snapshot ? `（数据截至 ${formatAsOf(overview.snapshot.meta.dataAsOf)}）` : ''
                        }}。可重试刷新。
                    </p>
                    <template v-if="overview.snapshot">
                        <p v-if="overview.snapshot.dataStatus === 'no_data'" class="notice" role="status">
                            当前范围已生成快照但没有可统计数据（no_data）；以下计数是服务端真实零值，不是补造。
                        </p>
                        <div class="metric-strip">
                            <div>
                                <span class="eyebrow">OUTPUTS</span>
                                <strong class="mono">{{ overview.snapshot.result.effectiveOutputs }}</strong>
                                <span>项有效成果</span>
                            </div>
                            <div>
                                <span class="eyebrow">SCHOLARS</span>
                                <strong class="mono">{{ overview.snapshot.result.scholars }}</strong>
                                <span>位关联学者</span>
                            </div>
                            <div>
                                <span class="eyebrow">INSTITUTIONS</span>
                                <strong class="mono">{{ overview.snapshot.result.institutions }}</strong>
                                <span>个署名机构</span>
                            </div>
                            <div>
                                <span class="eyebrow">UNKNOWN YEAR</span>
                                <strong class="mono">{{ overview.snapshot.result.unknownYearOutputs }}</strong>
                                <span>项年份未知</span>
                            </div>
                            <div>
                                <span class="eyebrow">UNKNOWN INST.</span>
                                <strong class="mono">{{ overview.snapshot.result.unknownInstitutionOutputs }}</strong>
                                <span>项机构未知</span>
                            </div>
                        </div>
                        <div>
                            <div v-for="type in (['paper', 'patent', 'project', 'award'] as const)" :key="type"
                                class="bar-row">
                                <span>{{ typeLabel(type) }}</span>
                                <div class="data-bar">
                                    <span :style="{
                                        width: overview.snapshot.result.effectiveOutputs
                                            ? (overview.snapshot.result.outputsByType[type] / overview.snapshot.result.effectiveOutputs) * 100 + '%'
                                            : '0%',
                                    }" />
                                </div>
                                <strong class="mono">{{ overview.snapshot.result.outputsByType[type] }}</strong>
                            </div>
                        </div>
                    </template>
                </template>
            </section>

            <section class="content-panel wide-panel" aria-labelledby="stats-rankings-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">02 / INSTITUTION RANKING</span>
                        <h2 id="stats-rankings-title">机构分类排名</h2>
                    </div>
                    <div class="filter-bar compact-filter">
                        <div>
                            <label for="stats-rank-type">成果类型</label>
                            <select id="stats-rank-type" v-model="rankType" @change="changeRankType">
                                <option v-for="option in TYPE_OPTIONS" :key="option.value" :value="option.value">
                                    {{ option.label }}
                                </option>
                            </select>
                        </div>
                        <ActionButton text="重试排名" size="xs" :rail="false" @click="loadRankings(true)" />
                    </div>
                </div>
                <StatePanel v-if="rankStatus === 'loading'" kind="loading" title="正在读取机构排名" message="正在从网关读取固定快照排名。" />
                <StatePanel v-else-if="rankStatus === 'forbidden'" kind="forbidden" title="无权查看机构排名"
                    message="当前身份没有访问该统计范围的权限。" />
                <StatePanel v-else-if="rankStatus === 'error'" kind="error" title="机构排名暂时不可用"
                    :message="`${rankError?.message ?? '请求失败'}（traceId: ${rankError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadRankings(true)" />
                </StatePanel>
                <template v-else-if="rankStatus === 'ready' && rankings">
                    <StatsSnapshotMeta :meta="rankings.snapshot?.meta ?? null" :state="rankings.state"
                        :data-status="rankings.snapshot?.dataStatus ?? null" />
                    <StatePanel v-if="rankings.state === 'not_generated'" kind="empty" title="统计快照尚未生成"
                        message="尚无可用排名；缺失结果不显示为 0。" />
                    <p v-else-if="rankings.state === 'refreshing'" class="notice" role="status">
                        快照正在刷新，当前展示上次可用排名{{
                            rankings.snapshot ? `（数据截至 ${formatAsOf(rankings.snapshot.meta.dataAsOf)}）` : ''
                        }}。
                    </p>
                    <p v-if="rankings.state === 'refresh_failed'" class="notice" role="alert">
                        刷新失败，当前展示上次可用排名{{
                            rankings.snapshot ? `（数据截至 ${formatAsOf(rankings.snapshot.meta.dataAsOf)}）` : ''
                        }}。可重试刷新。
                    </p>
                    <template v-if="rankings.snapshot">
                        <div v-if="rankings.snapshot.result.length" class="table-scroll" tabindex="0" aria-label="机构排名表，可横向滚动">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>名次</th>
                                        <th>署名机构</th>
                                        <th>成果数</th>
                                        <th>已认领成果数</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    <tr v-for="row in rankings.snapshot.result" :key="row.institutionId">
                                        <td>{{ String(row.rank).padStart(2, '0') }}</td>
                                        <th scope="row">{{ row.name }}</th>
                                        <td>{{ row.outputCount }}</td>
                                        <td>{{ row.claimedOutputCount }}</td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>
                        <p v-else class="notice" role="status">
                            当前筛选范围与类型下没有机构排名结果（{{ rankings.snapshot.dataStatus }}）。
                        </p>
                        <div v-if="rankings.snapshot.total > rankings.snapshot.size" class="pagination">
                            <span>第 {{ rankings.snapshot.page }} / {{ rankTotalPages }} 页，共 {{ rankings.snapshot.total }} 条；后续页使用快照 {{ rankings.snapshot.meta.snapshotId }}</span>
                            <nav aria-label="机构排名分页">
                                <button type="button" :disabled="rankPage <= 1" aria-label="上一页" @click="changeRankPage(rankPage - 1)">‹</button>
                                <button type="button" :disabled="rankPage >= rankTotalPages" aria-label="下一页" @click="changeRankPage(rankPage + 1)">›</button>
                            </nav>
                        </div>
                        <p class="fine-print">
                            署名单位来自成果署名关系；同一成果同一机构仅计一次，含未认领作者，同分并列按服务返回展示。后续页固定首个快照标识。
                        </p>
                    </template>
                </template>
            </section>

            <section class="content-panel" aria-labelledby="stats-trends-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">03 / FIELD TRENDS</span>
                        <h2 id="stats-trends-title">领域趋势</h2>
                    </div>
                    <ActionButton text="重试趋势" size="xs" :rail="false" @click="loadTrends" />
                </div>
                <StatePanel v-if="trendsStatus === 'loading'" kind="loading" title="正在读取领域趋势" message="正在从网关读取年度统计。" />
                <StatePanel v-else-if="trendsStatus === 'forbidden'" kind="forbidden" title="无权查看领域趋势"
                    message="当前身份没有访问该统计范围的权限。" />
                <StatePanel v-else-if="trendsStatus === 'error'" kind="error" title="领域趋势暂时不可用"
                    :message="`${trendsError?.message ?? '请求失败'}（traceId: ${trendsError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadTrends" />
                </StatePanel>
                <template v-else-if="trendsStatus === 'ready' && trends">
                    <StatsSnapshotMeta :meta="trends.snapshot?.meta ?? null" :state="trends.state"
                        :data-status="trends.snapshot?.dataStatus ?? null" />
                    <StatePanel v-if="trends.state === 'not_generated'" kind="empty" title="统计快照尚未生成"
                        message="尚无可用的领域趋势；缺失结果不显示为 0。" />
                    <p v-else-if="trends.state === 'refreshing'" class="notice" role="status">
                        快照正在刷新，当前展示上次可用趋势{{
                            trends.snapshot ? `（数据截至 ${formatAsOf(trends.snapshot.meta.dataAsOf)}）` : ''
                        }}。
                    </p>
                    <p v-if="trends.state === 'refresh_failed'" class="notice" role="alert">
                        刷新失败，当前展示上次可用趋势{{
                            trends.snapshot ? `（数据截至 ${formatAsOf(trends.snapshot.meta.dataAsOf)}）` : ''
                        }}。
                    </p>
                    <template v-if="trends.snapshot">
                        <p v-if="trendsEmpty(trends)" class="notice" role="status">
                            当前范围没有年度趋势数据（{{ trends.snapshot.dataStatus }}）。
                        </p>
                        <div v-else class="table-scroll" tabindex="0" aria-label="领域年度趋势表">
                            <table class="data-table">
                                <thead>
                                    <tr>
                                        <th>年度</th>
                                        <th>成果数</th>
                                        <th>同比</th>
                                    </tr>
                                </thead>
                                <tbody>
                                    <tr v-for="point in trends.snapshot.result" :key="point.year">
                                        <th scope="row">{{ point.year }}</th>
                                        <td>{{ point.outputCount }}</td>
                                        <td>
                                            {{
                                                point.comparisonStatus === 'no_base_period'
                                                    ? '无基期'
                                                    : point.yearOnYear === null
                                                      ? '—'
                                                      : point.yearOnYear
                                            }}
                                        </td>
                                    </tr>
                                </tbody>
                            </table>
                        </div>
                        <p class="fine-print">上年为 0 时同比为空并标注“无基期”，不填造数值；历史趋势与独立预测分开呈现。</p>
                    </template>
                </template>
            </section>

            <section class="content-panel dark-panel" aria-labelledby="stats-forecast-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">04 / FORECAST</span>
                        <h2 id="stats-forecast-title">领域热度预测</h2>
                    </div>
                    <ActionButton text="重试预测" size="xs" :rail="false" @click="loadForecast" />
                </div>
                <p class="fine-print">预测只接收领域与年份范围，不接收机构条件；历史观测与预测值用不同表格与图例展示。</p>
                <StatePanel v-if="forecastStatus === 'loading'" kind="loading" title="正在读取领域预测" message="正在从网关读取预测评估。" />
                <StatePanel v-else-if="forecastStatus === 'forbidden'" kind="forbidden" title="无权查看领域预测"
                    message="当前身份没有访问该预测的权限。" />
                <StatePanel v-else-if="forecastStatus === 'error'" kind="error" title="领域预测暂时不可用"
                    :message="`${forecastError?.message ?? '请求失败'}（traceId: ${forecastError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadForecast" />
                </StatePanel>
                <FieldForecastPanel v-else-if="forecastStatus === 'ready' && forecast" :data="forecast" />
            </section>

            <section class="content-panel wide-panel" aria-labelledby="stats-network-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">05 / COLLABORATION NETWORK</span>
                        <h2 id="stats-network-title">合作网络、路径与中心度</h2>
                    </div>
                    <ActionButton text="重试网络" size="xs" :rail="false" @click="queryNetwork" />
                </div>
                <form class="filter-bar" @submit.prevent="queryNetwork">
                    <div>
                        <label for="stats-start-scholar">起点学者 ID</label>
                        <input id="stats-start-scholar" v-model="startScholarId" type="text" placeholder="如 scholar-1" />
                    </div>
                    <div>
                        <label for="stats-target-scholar">终点学者 ID（路径）</label>
                        <input id="stats-target-scholar" v-model="targetScholarId" type="text" placeholder="可选" />
                    </div>
                    <div class="filter-actions">
                        <ActionButton text="查询网络与中心度" size="sm" type="submit" />
                        <ActionButton text="查询路径" size="sm" @click="queryPath" />
                    </div>
                </form>
                <p class="fine-print">
                    合作网络共用上方领域/年份/机构范围；路径与中心度只接收领域和机构筛选，不接收年份参数，结果按其实际范围展示。
                </p>
                <StatePanel v-if="!startScholarId.trim()" kind="empty" title="请选择或输入起点学者"
                    message="填写起点学者 ID 后读取合作网络；可通过 /stats?scholarId=:id 从学者门户进入。" />
                <template v-else>
                    <StatePanel v-if="networkStatus === 'loading'" kind="loading" title="正在读取合作网络" message="正在从网关读取同一快照下的合作网络。" />
                    <StatePanel v-else-if="networkStatus === 'forbidden'" kind="forbidden" title="无权查看合作网络"
                        message="当前身份没有访问该网络范围的权限。" />
                    <StatePanel v-else-if="networkStatus === 'error'" kind="error" title="合作网络暂时不可用"
                        :message="`${networkError?.message ?? '请求失败'}（traceId: ${networkError?.traceId ?? '—'}）`">
                        <ActionButton text="重试" size="sm" @click="queryNetwork" />
                    </StatePanel>
                    <template v-else-if="networkStatus === 'ready' && network">
                        <StatsSnapshotMeta :meta="network.snapshot?.meta ?? null" :state="network.state"
                            :data-status="network.snapshot?.dataStatus ?? null" />
                        <StatePanel v-if="network.state === 'not_generated'" kind="empty" title="统计快照尚未生成"
                            message="尚无可用合作网络；缺失结果不显示为 0。" />
                        <p v-else-if="network.state === 'refreshing'" class="notice" role="status">
                            快照正在刷新，当前展示上次可用网络{{
                                network.snapshot ? `（数据截至 ${formatAsOf(network.snapshot.meta.dataAsOf)}）` : ''
                            }}。
                        </p>
                        <p v-if="network.state === 'refresh_failed'" class="notice" role="alert">
                            刷新失败，当前展示上次可用网络{{
                                network.snapshot ? `（数据截至 ${formatAsOf(network.snapshot.meta.dataAsOf)}）` : ''
                            }}。
                        </p>
                        <template v-if="network.snapshot">
                            <p class="fine-print">
                                图规模：{{ network.snapshot.result.nodes.length }} 个展示节点、{{ network.snapshot.result.edges.length }} 条边；
                                计算节点数 {{ network.snapshot.result.calculationNodeCount }}（中心度分母依据完整筛选图，不由页面可见节点重算）。
                            </p>
                            <ScholarNetworkGraph :nodes="network.snapshot.result.nodes" :edges="network.snapshot.result.edges"
                                :selected-id="startScholarId" @select="selectNode" />
                        </template>
                    </template>
                    <div class="notice" aria-live="polite">
                        <strong>当前节点：{{ (selectedNode?.name ?? startScholarId) || '—' }}</strong>
                        <p v-if="centralityStatus === 'loading'">正在读取度中心度……</p>
                        <p v-else-if="centralityStatus === 'forbidden'">无权查看该节点的度中心度。</p>
                        <p v-else-if="centralityStatus === 'error'">
                            中心度暂时不可用：{{ centralityError?.message ?? '请求失败' }}（traceId:
                            {{ centralityError?.traceId ?? '—' }}）
                            <button class="text-button" type="button" @click="loadCentrality">重试</button>
                        </p>
                        <template v-else-if="centralityStatus === 'ready' && centrality">
                            <p v-if="centrality.state !== 'ready'">{{ centralityStateText(centrality.state) }}</p>
                            <p v-else>
                                度中心度 <strong class="mono">{{ centrality.degreeCentrality?.toFixed(3) ?? '—' }}</strong>
                                （快照 {{ centrality.snapshotId ?? '—' }}）
                            </p>
                        </template>
                        <p v-else>输入起点学者后读取中心度。</p>
                    </div>
                    <div class="path-result" aria-live="polite">
                        <h3>合作路径</h3>
                        <StatePanel v-if="pathStatus === 'loading'" kind="loading" title="正在读取合作路径" message="正在从网关计算最短路径。" />
                        <StatePanel v-else-if="pathStatus === 'forbidden'" kind="forbidden" title="无权查询合作路径"
                            message="当前身份没有访问该路径范围的权限。" />
                        <StatePanel v-else-if="pathStatus === 'error'" kind="error" title="合作路径暂时不可用"
                            :message="`${pathError?.message ?? '请求失败'}（traceId: ${pathError?.traceId ?? '—'}）`">
                            <ActionButton text="重试" size="sm" @click="loadPath" />
                        </StatePanel>
                        <template v-else-if="pathStatus === 'ready' && path">
                            <p class="notice" role="status">
                                {{ pathStateText(path.state) }}
                                <template v-if="path.state === 'ready'">
                                    共 {{ Math.max(0, path.scholarIds.length - 1) }} 条合作边（快照 {{ path.snapshotId ?? '—' }}）：
                                    <template v-for="(item, index) in pathNames" :key="item.id">
                                        <RouterLink class="text-link" :to="`/scholars/${item.id}`">{{ item.name }}</RouterLink>
                                        <span v-if="index < pathNames.length - 1"> → </span>
                                    </template>
                                </template>
                            </p>
                        </template>
                        <p v-else class="muted">选择起点与终点后查询路径。</p>
                    </div>
                </template>
            </section>

            <section class="content-panel wide-panel" aria-labelledby="stats-related-title">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">06 / RELATED OUTPUTS</span>
                        <h2 id="stats-related-title">相关成果</h2>
                    </div>
                    <ActionButton text="重试相关成果" size="xs" :rail="false" @click="loadRelated" />
                </div>
                <form class="filter-bar" @submit.prevent="applyRelated">
                    <div>
                        <label for="stats-related-id">已有成果 ID</label>
                        <input id="stats-related-id" v-model="relatedOutputId" type="text" placeholder="如 paper-1" />
                    </div>
                    <div class="filter-actions">
                        <ActionButton text="查看相关成果" size="sm" type="submit" />
                    </div>
                </form>
                <p class="fine-print">相关成果只在提供明确成果 ID 后调用，依据为公开标题与关键词；推荐结果不计入统计总数。</p>
                <StatePanel v-if="relatedStatus === 'loading'" kind="loading" title="正在读取相关成果" message="正在从网关读取相关成果。" />
                <StatePanel v-else-if="relatedStatus === 'forbidden'" kind="forbidden" title="无权查看相关成果"
                    message="当前身份没有访问该成果相关推荐的权限。" />
                <StatePanel v-else-if="relatedStatus === 'error'" kind="error" title="相关成果暂时不可用"
                    :message="`${relatedError?.message ?? '请求失败'}（traceId: ${relatedError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadRelated" />
                </StatePanel>
                <StatePanel v-else-if="relatedStatus === 'ready' && related && related.items.length === 0" kind="empty"
                    title="暂无相关成果" message="当前成果没有可展示的相关推荐。" />
                <div v-else-if="relatedStatus === 'ready' && related" class="output-list">
                    <article v-for="item in related.items" :key="item.id" class="output-row">
                        <div class="output-content">
                            <div class="record-meta"><span class="tag">{{ typeLabel(item.type) }}</span><span>{{ formatRelatedDate(item.relatedDate) }}</span></div>
                            <h3><RouterLink :to="`/outputs/${item.id}`">{{ item.title }}</RouterLink></h3>
                        </div>
                    </article>
                </div>
                <p v-else class="muted">输入已有成果 ID 后查看相关成果。</p>
            </section>
        </div>
    </div>
</template>
