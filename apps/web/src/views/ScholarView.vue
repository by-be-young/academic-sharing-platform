<script setup lang="ts">
/**
 * 页面 03 学者门户：主档案消费 getScholarPortal，附加列表按 operation 独立加载。
 * 两个板块各自有 panelStatus，任一板块不可用时其余板块照常展示，不把整页判为失败。
 * 成果列表/时间线、合作者与完善提示各自失败只降级自身；完善提示仅在用户主动查看时请求。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import PortalCompleteness from '@/components/PortalCompleteness.vue'
import ScholarOutputList from '@/components/ScholarOutputList.vue'
import StatePanel from '@/components/StatePanel.vue'
import { ApiError, api, toApiError } from '@/api/client'
import type {
    CompletenessItem,
    OutputSummary,
    OutputType,
    ScholarCard,
    ScholarPortal,
} from '@/api/contract'
import { formatAsOf } from '@/api/format'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'forbidden' | 'error'

const route = useRoute()
const router = useRouter()

const PAGE_SIZE = 20
const OUTPUT_TYPES: Array<{ value: OutputType; label: string }> = [
    { value: 'paper', label: '论文' },
    { value: 'patent', label: '专利' },
    { value: 'project', label: '项目' },
    { value: 'award', label: '获奖' },
]

const status = ref<'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'>('loading')
const portal = ref<ScholarPortal | null>(null)
const failure = ref<ApiError | null>(null)

const activeType = ref<OutputType>('paper')
const viewMode = ref<'list' | 'timeline'>('list')
const outputPage = ref(1)
const outputStatus = ref<LoadStatus>('idle')
const outputItems = ref<OutputSummary[]>([])
const outputTotal = ref(0)
const outputSize = ref(PAGE_SIZE)
const outputError = ref<ApiError | null>(null)

const coauthorStatus = ref<LoadStatus>('idle')
const coauthorItems = ref<ScholarCard[]>([])
const coauthorSnapshotId = ref<string | null>(null)
const coauthorPage = ref(1)
const coauthorSize = ref(PAGE_SIZE)
const coauthorTotal = ref(0)
const coauthorError = ref<ApiError | null>(null)

const completenessStatus = ref<LoadStatus>('idle')
const completenessItems = ref<CompletenessItem[]>([])
const completenessError = ref<ApiError | null>(null)

const scholarId = computed(() => String(route.params.id ?? ''))
const counts = computed(() => portal.value?.outputCounts ?? null)
const fieldsState = computed(() => portal.value?.panelStatus.researchFields.state ?? 'unavailable')
const countsState = computed(() => portal.value?.panelStatus.outputCounts.state ?? 'unavailable')

function errorStatus(error: ApiError): LoadStatus {
    return error.isForbidden ? 'forbidden' : 'error'
}

async function load(): Promise<void> {
    status.value = 'loading'
    failure.value = null
    try {
        portal.value = await api.getScholarPortal(scholarId.value)
        status.value = 'ready'
    } catch (error) {
        const apiError = toApiError(error, '门户读取失败')
        failure.value = apiError
        status.value = apiError.isForbidden
            ? 'forbidden'
            : apiError.isNotFound
              ? 'notFound'
              : 'error'
        return
    }
    // 主档案成功后，附加区域各自独立加载。
    resetAdditionalState()
    void loadOutputs()
    void loadCoauthors()
}

function resetAdditionalState(): void {
    activeType.value = 'paper'
    viewMode.value = 'list'
    outputPage.value = 1
    outputStatus.value = 'idle'
    outputItems.value = []
    outputTotal.value = 0
    outputError.value = null
    coauthorStatus.value = 'idle'
    coauthorItems.value = []
    coauthorSnapshotId.value = null
    coauthorPage.value = 1
    coauthorTotal.value = 0
    coauthorError.value = null
    completenessStatus.value = 'idle'
    completenessItems.value = []
    completenessError.value = null
}

async function loadOutputs(): Promise<void> {
    outputStatus.value = 'loading'
    outputError.value = null
    try {
        const query = { type: activeType.value, page: outputPage.value, size: PAGE_SIZE }
        if (viewMode.value === 'timeline') {
            const data = await api.getScholarTimeline(scholarId.value, query)
            outputItems.value = Array.isArray(data.items) ? data.items : []
            outputTotal.value = Number.isFinite(data.total) ? data.total : 0
            outputSize.value = Number.isFinite(data.size) && data.size > 0 ? data.size : PAGE_SIZE
        } else {
            const data = await api.listScholarOutputs(scholarId.value, query)
            outputItems.value = Array.isArray(data.items) ? data.items : []
            outputTotal.value = Number.isFinite(data.total) ? data.total : 0
            outputSize.value = Number.isFinite(data.size) && data.size > 0 ? data.size : PAGE_SIZE
        }
        outputStatus.value = 'ready'
    } catch (error) {
        outputError.value = toApiError(error, '成果读取失败')
        outputStatus.value = errorStatus(outputError.value)
    }
}

async function loadCoauthors(nextPage = coauthorPage.value, fresh = false): Promise<void> {
    coauthorStatus.value = 'loading'
    coauthorError.value = null
    if (fresh) {
        coauthorSnapshotId.value = null
        coauthorPage.value = 1
        nextPage = 1
    }
    try {
        const data = await api.listScholarCoauthors(scholarId.value, {
            snapshotId: coauthorSnapshotId.value ?? undefined,
            page: nextPage,
            size: PAGE_SIZE,
        })
        coauthorItems.value = data.items
        coauthorSnapshotId.value = data.snapshotId ?? coauthorSnapshotId.value
        coauthorPage.value = data.page
        coauthorSize.value = data.size
        coauthorTotal.value = data.total
        coauthorStatus.value = 'ready'
    } catch (error) {
        coauthorError.value = toApiError(error, '合作者读取失败')
        coauthorStatus.value = errorStatus(coauthorError.value)
    }
}

async function loadCompleteness(): Promise<void> {
    completenessStatus.value = 'loading'
    completenessError.value = null
    try {
        const data = await api.getPortalCompleteness(scholarId.value)
        completenessItems.value = Array.isArray(data.missingItems) ? data.missingItems : []
        completenessStatus.value = 'ready'
    } catch (error) {
        completenessError.value = toApiError(error, '完善提示读取失败')
        completenessStatus.value = errorStatus(completenessError.value)
    }
}

function changeType(type: OutputType): void {
    if (activeType.value === type) return
    activeType.value = type
    outputPage.value = 1
    void loadOutputs()
}

function changeView(mode: 'list' | 'timeline'): void {
    if (viewMode.value === mode) return
    viewMode.value = mode
    outputPage.value = 1
    void loadOutputs()
}

function changeOutputPage(nextPage: number): void {
    outputPage.value = nextPage
    void loadOutputs()
}

function changeCoauthorPage(nextPage: number): void {
    if (nextPage < 1 || nextPage > coauthorTotalPages.value) return
    void loadCoauthors(nextPage)
}

const coauthorTotalPages = computed(() =>
    Math.max(1, Math.ceil(coauthorTotal.value / Math.max(1, coauthorSize.value))),
)

function completenessAction(item: CompletenessItem): void {
    void router.push({
        path: '/profile/manage',
        query: {
            scholarId: scholarId.value,
            kind: item.kind,
            ...(item.field ? { field: item.field } : {}),
            ...(item.targetId ? { targetId: item.targetId } : {}),
        },
    })
}

watch(scholarId, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="PROFILE / 03" en="SCHOLAR PROFILE"
            :title="portal ? portal.scholar.name + '的学者门户' : '学者门户'">
            <RouterLink class="text-link" to="/scholars">← 学者目录</RouterLink>
        </PageHeading>

        <StatePanel v-if="status === 'loading'" kind="loading" title="正在读取门户" message="正在从网关读取学者档案与板块状态。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看该门户"
            message="当前身份没有访问该学者门户的权限。">
            <ActionButton to="/scholars" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'notFound'" kind="empty" title="未找到该学者档案"
            message="档案可能已合并、撤下或链接有误。">
            <ActionButton to="/scholars" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="门户暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>

        <div v-else-if="portal" class="detail-layout">
            <aside class="profile-panel dark-panel">
                <div class="record-meta">
                    <span class="mono">#{{ portal.scholar.id }}</span>
                    <span class="tag">{{ portal.scholar.claimState === 'claimed' ? '已认领' : '未认领' }}</span>
                </div>
                <h2>{{ portal.scholar.name }}</h2>
                <p>{{ portal.scholar.institutionNames.join('、') || '机构未详' }}</p>
                <div class="profile-rule" />
                <span class="eyebrow">ORCID</span>
                <p class="mono">{{ portal.scholar.orcid ?? '未提供' }}</p>
                <p class="fine-print">门户版本 {{ portal.version }}</p>
                <ActionButton v-if="portal.scholar.claimState === 'unclaimed'"
                    :to="`/claim?scholar=${portal.scholar.id}`" variant="signal" text="认领此门户" size="sm" />
                <ActionButton v-else :to="`/profile/manage?scholarId=${portal.scholar.id}`" text="维护门户" size="sm" />
                <ActionButton :to="`/stats?scholarId=${portal.scholar.id}`" text="查看合作网络" size="sm" />
            </aside>

            <section class="profile-outputs">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / RESEARCH FIELDS</span>
                        <h2>研究领域</h2>
                    </div>
                    <span class="tag" :class="{ muted: fieldsState !== 'ready' }">
                        {{ fieldsState }}{{ fieldsState === 'stale' ? ' · ' + formatAsOf(portal.panelStatus.researchFields.dataAsOf) : '' }}
                    </span>
                </div>
                <p v-if="fieldsState === 'unavailable'" class="muted">
                    该板块暂时不可用；其余板块不受影响，数据时间 {{ formatAsOf(portal.panelStatus.researchFields.dataAsOf) }}。
                </p>
                <ul v-else class="keyword-links">
                    <li v-for="field in portal.researchFields ?? []" :key="field">
                        <RouterLink :to="{ path: '/search', query: { field } }">{{ field }} ↗</RouterLink>
                    </li>
                </ul>

                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / OUTPUT COUNTS</span>
                        <h2>成果计数</h2>
                    </div>
                    <span class="tag" :class="{ muted: countsState !== 'ready' }">
                        {{ countsState }}{{ countsState === 'stale' ? ' · ' + formatAsOf(portal.panelStatus.outputCounts.dataAsOf) : '' }}
                    </span>
                </div>
                <p v-if="countsState === 'unavailable'" class="muted">
                    该板块暂时不可用；研究领域与门户档案仍可查看。
                </p>
                <div v-else-if="counts" class="profile-count">
                    <div v-for="key in (['paper', 'patent', 'project', 'award'] as const)" :key="key">
                        <strong class="mono">{{ counts[key] }}</strong>
                        <span>{{ { paper: '论文', patent: '专利', project: '项目', award: '获奖' }[key] }}</span>
                    </div>
                </div>
                <p class="fine-print">
                    计数只统计可公开、未归并、未删除的成果；数据时间 {{ formatAsOf(portal.panelStatus.outputCounts.dataAsOf) }}。
                </p>

                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / OUTPUTS</span>
                        <h2>成果浏览</h2>
                    </div>
                    <span class="tag">{{ viewMode === 'timeline' ? '时间线' : '列表' }}</span>
                </div>
                <div class="pill-tabs" aria-label="成果类型">
                    <button
                        v-for="type in OUTPUT_TYPES"
                        :key="type.value"
                        type="button"
                        :class="{ 'is-active': activeType === type.value }"
                        :aria-pressed="activeType === type.value"
                        @click="changeType(type.value)"
                    >
                        {{ type.label }}<template v-if="counts"> · {{ counts[type.value] }}</template>
                    </button>
                </div>
                <div class="pill-tabs" aria-label="成果浏览方式">
                    <button type="button" :class="{ 'is-active': viewMode === 'list' }"
                        :aria-pressed="viewMode === 'list'" @click="changeView('list')">列表</button>
                    <button type="button" :class="{ 'is-active': viewMode === 'timeline' }"
                        :aria-pressed="viewMode === 'timeline'" @click="changeView('timeline')">时间线</button>
                </div>
                <ScholarOutputList :items="outputItems" :total="outputTotal" :page="outputPage"
                    :size="outputSize" :status="outputStatus" :error="outputError" :mode="viewMode"
                    :empty-text="viewMode === 'timeline' ? '暂无时间线记录' : '暂无该类成果'"
                    @retry="loadOutputs" @page="changeOutputPage" />

                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / COAUTHORS</span>
                        <h2>合作者</h2>
                    </div>
                    <span class="tag" :class="{ muted: coauthorStatus !== 'ready' }">{{ coauthorStatus }}</span>
                </div>
                <StatePanel v-if="coauthorStatus === 'loading'" kind="loading" title="正在读取合作者" message="正在读取合作者分页。" />
                <StatePanel v-else-if="coauthorStatus === 'forbidden'" kind="forbidden" title="无权查看合作者"
                    message="当前身份没有访问该学者合作者的权限。" />
                <StatePanel v-else-if="coauthorStatus === 'error'" kind="error" title="合作者暂时不可用"
                    :message="`${coauthorError?.message ?? '请求失败'}（traceId: ${coauthorError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadCoauthors(1, true)" />
                </StatePanel>
                <StatePanel v-else-if="coauthorStatus === 'ready' && coauthorItems.length === 0" kind="empty"
                    title="暂无合作者" message="当前快照内没有可展示的共同署名学者。" />
                <template v-else-if="coauthorStatus === 'ready'">
                    <div class="pill-tabs" aria-label="合作者列表">
                        <RouterLink v-for="item in coauthorItems" :key="item.id" class="text-link"
                            :to="`/scholars/${item.id}`">
                            {{ item.name }}<template v-if="item.institutionNames.length"> · {{ item.institutionNames.join('、') }}</template>
                        </RouterLink>
                    </div>
                    <div v-if="coauthorTotal > coauthorSize" class="pagination">
                        <span>第 {{ coauthorPage }} / {{ coauthorTotalPages }} 页，共 {{ coauthorTotal }} 位；固定快照 {{ coauthorSnapshotId ?? '—' }}</span>
                        <nav aria-label="合作者分页">
                            <button type="button" :disabled="coauthorPage <= 1" aria-label="上一页"
                                @click="changeCoauthorPage(coauthorPage - 1)">‹</button>
                            <button type="button" :disabled="coauthorPage >= coauthorTotalPages" aria-label="下一页"
                                @click="changeCoauthorPage(coauthorPage + 1)">›</button>
                        </nav>
                    </div>
                </template>

                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / COMPLETENESS</span>
                        <h2>资料完善提示</h2>
                    </div>
                </div>
                <p class="fine-print">完善提示是缺失项清单，不是学术评分或排名；只向有维护权限的已认领学者返回。</p>
                <template v-if="portal.scholar.claimState === 'claimed'">
                    <ActionButton v-if="completenessStatus === 'idle'" text="查看资料完善提示" size="sm" @click="loadCompleteness" />
                    <PortalCompleteness :items="completenessItems" :status="completenessStatus"
                        :error="completenessError" @retry="loadCompleteness" @action="completenessAction" />
                </template>
                <p v-else class="muted">认领完成并由服务端授予维护权限后，可在此查看完善提示。</p>
            </section>
        </div>
    </div>
</template>
