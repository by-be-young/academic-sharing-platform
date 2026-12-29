<script setup lang="ts">
/**
 * 页面 03 学者门户：只读消费 /api/v1/scholars/{id}。
 * 左栏是深色档案卡：缩写圈、姓名、机构、ORCID、认领徽章、四类成果占比环与研究领域芯片。
 * 右栏按 URL 的 tab 参数分段：成果时间线（默认）、合作者、完善度；后两者首次切入时按需读取。
 * 研究领域与成果计数各自有 panelStatus，任一板块不可用时其余板块照常展示，不把整页判为失败。
 * 完善度只对有维护权限的已认领学者开放，匿名或无权时显示锁定状态与下一步入口。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { showPortalEntry } from '@/api/permissions'
import { ApiError, api } from '@/api/client'
import type { PanelStateValue, PortalCompleteness, ScholarCard, ScholarPortal } from '@/api/contract'
import { fieldLabel, formatAsOf } from '@/api/format'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import RingGauge from '@/components/RingGauge.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import ScholarTimeline from '@/components/ScholarTimeline.vue'
import Segmented from '@/components/Segmented.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import TimelineRail from '@/components/TimelineRail.vue'
import type { IconName } from '@/components/icons'
import type { RingSegment, SegmentedOption, StatusTone, TimelineEntry } from '@/components/ui-types'

type PortalTab = 'outputs' | 'coauthors' | 'completeness'
type LoadState = 'idle' | 'loading' | 'ready' | 'forbidden' | 'error'

const COAUTHOR_PAGE_SIZE = 20
const TYPE_KEYS = ['paper', 'patent', 'project', 'award'] as const
const TYPE_LABELS = { paper: '论文', patent: '专利', project: '项目', award: '获奖' } as const
const TYPE_TONES: Record<(typeof TYPE_KEYS)[number], RingSegment['tone']> = {
    paper: 'ink',
    patent: 'coast',
    project: 'muted',
    award: 'soft',
}
const TAB_OPTIONS: SegmentedOption[] = [
    { value: 'outputs', label: '成果时间线', icon: 'clock' },
    { value: 'coauthors', label: '合作者', icon: 'network' },
    { value: 'completeness', label: '完善度', icon: 'check' },
]
const MISSING_META: Record<PortalCompleteness['missingItems'][number]['kind'], { label: string; icon: IconName }> = {
    missingField: { label: '缺失字段', icon: 'tag' },
    unlinkedOutput: { label: '未关联成果', icon: 'link' },
    missingSource: { label: '缺少来源', icon: 'source' },
}
const MISSING_KINDS = ['missingField', 'unlinkedOutput', 'missingSource'] as const

const route = useRoute()
const router = useRouter()

const status = ref<'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'>('loading')
const portal = ref<ScholarPortal | null>(null)
const failure = ref<ApiError | null>(null)

const coauthors = ref<ScholarCard[] | null>(null)
const coauthorState = ref<LoadState>('idle')
const coauthorFailure = ref<ApiError | null>(null)
const coauthorPage = ref(1)
const coauthorHasMore = ref(false)
const coauthorMoreFailed = ref(false)

const completeness = ref<PortalCompleteness | null>(null)
const completenessState = ref<LoadState>('idle')
const completenessFailure = ref<ApiError | null>(null)

const scholarId = computed(() => String(route.params.id ?? ''))
const counts = computed(() => portal.value?.outputCounts ?? null)
const fieldsState = computed(() => portal.value?.panelStatus.researchFields.state ?? 'unavailable')
const countsState = computed(() => portal.value?.panelStatus.outputCounts.state ?? 'unavailable')
const claimed = computed(() => portal.value?.scholar.claimState === 'claimed')

const showMaintenance = computed(() => showPortalEntry(scholarId.value))
const visibleTabs = computed(() => TAB_OPTIONS.filter(option => option.value !== 'completeness' || showMaintenance.value))
const tab = computed<PortalTab>(() => {
    const raw = route.query.tab
    return raw === 'coauthors' || (raw === 'completeness' && showMaintenance.value) ? raw : 'outputs'
})

const countSegments = computed<RingSegment[]>(() => {
    const value = counts.value
    if (!value) return []
    return TYPE_KEYS.map((key) => ({ label: TYPE_LABELS[key], value: value[key], tone: TYPE_TONES[key] }))
})
const countTotal = computed(() => TYPE_KEYS.reduce((sum, key) => sum + (counts.value?.[key] ?? 0), 0))

const missingByKind = computed(() => {
    const base: Record<PortalCompleteness['missingItems'][number]['kind'], number> = {
        missingField: 0,
        unlinkedOutput: 0,
        missingSource: 0,
    }
    for (const item of completeness.value?.missingItems ?? []) base[item.kind] += 1
    return base
})

const missingEntries = computed<TimelineEntry[]>(() =>
    (completeness.value?.missingItems ?? []).map((item, index) => {
        if (item.kind === 'missingField') {
            const field = item.field ?? '未注明字段'
            return { key: `f-${field}-${index}`, title: field === 'orcid' ? 'ORCID' : field, meta: '缺失字段', icon: 'tag' }
        }
        const target = item.targetId ? `成果 #${item.targetId}` : '未注明成果'
        return { key: `${item.kind}-${index}`, title: target, meta: MISSING_META[item.kind].label, icon: MISSING_META[item.kind].icon }
    }),
)

const lockedTitle = computed(() =>
    completenessFailure.value?.status === 401 ? '登录后可查看完善度' : '当前账号无权查看完善度',
)
const lockedMessage = computed(() =>
    completenessFailure.value?.status === 401
        ? '完善度只对已认领并通过维护校验的学者展示。'
        : '完善度仅向具备此门户维护权限的学者开放。',
)

let sequence = 0
let coauthorSequence = 0
let completenessSequence = 0

function panelBadge(state: PanelStateValue, asOf: string | null): { label: string; tone: StatusTone; icon: IconName } {
    if (state === 'ready') return { label: '最新', tone: 'neutral', icon: 'check' }
    if (state === 'stale') return { label: `快照 ${formatAsOf(asOf)}`, tone: 'info', icon: 'clock' }
    return { label: '不可用', tone: 'neutral', icon: 'warning' }
}

function toApiError(error: unknown, fallback: string): ApiError {
    return error instanceof ApiError ? error : new ApiError(0, 50001, fallback)
}

async function loadPortal(): Promise<void> {
    const current = ++sequence
    status.value = 'loading'
    failure.value = null
    try {
        const result = await api.getScholarPortal(scholarId.value)
        if (sequence !== current) return
        portal.value = result
        status.value = 'ready'
        ensureTabData()
    } catch (error) {
        if (sequence !== current) return
        const apiError = toApiError(error, '门户读取失败')
        portal.value = null
        failure.value = apiError
        status.value = apiError.isForbidden ? 'forbidden' : apiError.isNotFound ? 'notFound' : 'error'
    }
}

async function loadCoauthors(page = 1): Promise<void> {
    const current = ++coauthorSequence
    coauthorMoreFailed.value = false
    coauthorState.value = 'loading'
    coauthorFailure.value = null
    try {
        const items = await api.getScholarCoauthors(scholarId.value, page, COAUTHOR_PAGE_SIZE)
        if (current !== coauthorSequence) return
        const existing = page === 1 ? [] : (coauthors.value ?? [])
        coauthors.value = [...existing, ...items.filter((item) => !existing.some((known) => known.id === item.id))]
        coauthorPage.value = page
        coauthorHasMore.value = items.length === COAUTHOR_PAGE_SIZE
        coauthorState.value = 'ready'
    } catch (error) {
        if (current !== coauthorSequence) return
        const apiError = toApiError(error, '合作者读取失败')
        if (page > 1 && coauthors.value?.length) {
            coauthorMoreFailed.value = true
            coauthorState.value = 'ready'
            return
        }
        coauthorFailure.value = apiError
        coauthorState.value = apiError.isForbidden ? 'forbidden' : 'error'
    }
}

async function loadCompleteness(): Promise<void> {
    const current = ++completenessSequence
    completenessState.value = 'loading'
    completenessFailure.value = null
    try {
        const result = await api.getPortalCompleteness(scholarId.value)
        if (current !== completenessSequence) return
        completeness.value = result
        completenessState.value = 'ready'
    } catch (error) {
        if (current !== completenessSequence) return
        const apiError = toApiError(error, '完善度读取失败')
        completeness.value = null
        completenessFailure.value = apiError
        completenessState.value = apiError.isForbidden || apiError.status === 401 ? 'forbidden' : 'error'
    }
}

function switchTab(value: string): void {
    const next: PortalTab = value === 'coauthors' || value === 'completeness' ? value : 'outputs'
    if (next === tab.value) return
    const query = { ...route.query }
    if (next === 'outputs') delete query.tab
    else query.tab = next
    void router.replace({ query })
}

/** 切入分段时按需读取；切换学者或首次加载前保持 idle。 */
function ensureTabData(): void {
    if (status.value !== 'ready') return
    if (tab.value === 'coauthors' && coauthorState.value === 'idle') void loadCoauthors(1)
    if (tab.value === 'completeness' && completenessState.value === 'idle') void loadCompleteness()
}

watch(
    scholarId,
    () => {
        coauthorSequence += 1
        completenessSequence += 1
        coauthors.value = null
        coauthorState.value = 'idle'
        coauthorFailure.value = null
        coauthorPage.value = 1
        coauthorHasMore.value = false
        completeness.value = null
        completenessState.value = 'idle'
        completenessFailure.value = null
        void loadPortal()
    },
    { immediate: true },
)

watch(tab, () => ensureTabData(), { immediate: true })
</script>

<template>
    <div class="wrap arc-page">
        <StatePanel
            v-if="status === 'loading'"
            kind="loading"
            title="正在读取门户"
            message="正在从网关读取学者档案与板块状态。"
        />
        <StatePanel
            v-else-if="status === 'forbidden'"
            kind="forbidden"
            title="无权查看该门户"
            message="当前身份没有访问该学者门户的权限。"
        >
            <ActionButton :to="{ name: 'scholars' }" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'notFound'"
            kind="empty"
            title="未找到该学者档案"
            message="档案可能已合并、撤下或链接有误。"
        >
            <ActionButton :to="{ name: 'scholars' }" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'error'"
            kind="error"
            title="门户暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`"
        >
            <ActionButton text="重试" size="sm" @click="loadPortal" />
        </StatePanel>

        <template v-else-if="portal">
            <header class="arc-masthead">
                <div class="arc-masthead-main">
                    <span class="eyebrow">ARCHIVE / 03 · SCHOLAR PROFILE</span>
                    <h1>学者门户</h1>
                </div>
                <div class="arc-masthead-actions">
                    <ActionButton
                        v-if="showMaintenance"
                        :to="{ name: 'profile-manage', query: { scholar: portal.scholar.id } }"
                        text="维护门户"
                        size="sm"
                    />
                    <ActionButton
                        v-if="!claimed"
                        :to="{ name: 'claim', params: { id: portal.scholar.id } }"
                        variant="signal"
                        text="认领门户"
                        size="sm"
                    />
                </div>
            </header>

            <div class="arc-profile-layout">
                <aside class="arc-profile-card dark-panel" aria-label="学者档案">
                    <div class="arc-profile-id">
                        <ScholarAvatar :name="portal.scholar.name" size="lg" :data-vt="`scholar:${portal.scholar.id}`" />
                        <div class="arc-profile-id-text">
                            <StatusBadge
                                :tone="claimed ? 'success' : 'signal'"
                                :icon="claimed ? 'claim' : 'unclaimed'"
                                :label="claimed ? '已认领' : '未认领'"
                                size="md"
                            />
                            <h2>{{ portal.scholar.name }}</h2>
                            <p class="arc-profile-inst">
                                <Icon name="building" :size="16" />
                                <span>{{ portal.scholar.institutionNames.join('、') || '机构未详' }}</span>
                            </p>
                        </div>
                    </div>

                    <dl class="arc-profile-facts">
                        <div>
                            <dt>学者编号</dt>
                            <dd class="mono">#{{ portal.scholar.id }}</dd>
                        </div>
                        <div>
                            <dt>ORCID</dt>
                            <dd class="mono">{{ portal.scholar.orcid ?? '未提供' }}</dd>
                        </div>
                        <div>
                            <dt>门户版本</dt>
                            <dd class="mono">v{{ portal.version }}</dd>
                        </div>
                    </dl>

                    <div class="arc-profile-rule" />

                    <section class="arc-profile-block" aria-labelledby="portal-counts">
                        <div class="arc-profile-block-head">
                            <h3 id="portal-counts">成果计数</h3>
                            <StatusBadge
                                :tone="panelBadge(countsState, portal.panelStatus.outputCounts.dataAsOf).tone"
                                :icon="panelBadge(countsState, portal.panelStatus.outputCounts.dataAsOf).icon"
                                :label="panelBadge(countsState, portal.panelStatus.outputCounts.dataAsOf).label"
                            />
                        </div>
                        <p v-if="countsState === 'unavailable'" class="arc-profile-note">
                            该板块暂时不可用；研究领域与门户档案仍可查看。
                        </p>
                        <template v-else-if="counts">
                            <RingGauge
                                :segments="countSegments"
                                label="四类成果构成"
                                :size="176"
                                :stroke="11"
                                :value="countTotal"
                                caption="项公开成果"
                                unit=" 项"
                            />
                            <p class="arc-profile-note">
                                计数只统计可公开、未归并、未删除的成果；数据时间
                                {{ formatAsOf(portal.panelStatus.outputCounts.dataAsOf) }}。
                            </p>
                        </template>
                    </section>

                    <div class="arc-profile-rule" />

                    <section class="arc-profile-block" aria-labelledby="portal-fields">
                        <div class="arc-profile-block-head">
                            <h3 id="portal-fields">研究领域</h3>
                            <StatusBadge
                                :tone="panelBadge(fieldsState, portal.panelStatus.researchFields.dataAsOf).tone"
                                :icon="panelBadge(fieldsState, portal.panelStatus.researchFields.dataAsOf).icon"
                                :label="panelBadge(fieldsState, portal.panelStatus.researchFields.dataAsOf).label"
                            />
                        </div>
                        <p v-if="fieldsState === 'unavailable'" class="arc-profile-note">
                            该板块暂时不可用；其余板块不受影响，数据时间
                            {{ formatAsOf(portal.panelStatus.researchFields.dataAsOf) }}。
                        </p>
                        <ul v-else-if="portal.researchFields?.length" class="arc-profile-fields">
                            <li v-for="field in portal.researchFields" :key="field">
                                <RouterLink
                                    class="arc-profile-chip"
                                    :title="`${fieldLabel(field)} · ${field}`"
                                    :to="{ name: 'search', query: { field } }"
                                >
                                    <span>{{ fieldLabel(field) }}</span>
                                    <Icon name="external" :size="16" />
                                </RouterLink>
                            </li>
                        </ul>
                        <p v-else class="arc-profile-note">暂无公开研究领域。</p>
                    </section>
                </aside>

                <section class="arc-profile-main" aria-label="门户内容">
                    <div class="arc-profile-tabs">
                        <Segmented :model-value="tab" :options="visibleTabs" label="门户内容分段" @update:model-value="switchTab" />
                        <ActionButton
                            class="arc-profile-search"
                            text="按姓名检索成果"
                            size="sm"
                            @click="router.push({ name: 'search', query: { q: portal.scholar.name } })"
                        />
                    </div>

                    <div v-if="tab === 'outputs'" class="arc-panel arc-tab-panel" aria-label="成果时间线">
                        <ScholarTimeline :key="scholarId" :id="scholarId" />
                    </div>

                    <div v-else-if="tab === 'coauthors'" class="arc-panel arc-tab-panel" aria-label="合作者">
                        <SkeletonBlock v-if="coauthorState === 'loading' && !coauthors?.length" variant="row" :count="4" label="正在读取合作者" />
                        <StatePanel
                            v-else-if="coauthorState === 'forbidden'"
                            kind="forbidden"
                            title="无权查看合作者"
                            message="当前身份没有访问该学者合作者的权限。"
                        />
                        <StatePanel
                            v-else-if="coauthorState === 'error'"
                            kind="error"
                            title="合作者暂时不可用"
                            :message="`${coauthorFailure?.message ?? '请求失败'}（traceId: ${coauthorFailure?.traceId ?? '—'}）`"
                        >
                            <ActionButton text="重试" size="sm" @click="loadCoauthors(1)" />
                        </StatePanel>
                        <StatePanel
                            v-else-if="coauthorState === 'ready' && !coauthors?.length"
                            kind="empty"
                            title="暂无公开合作者"
                            message="该学者的公开成果暂未形成合作者记录。"
                        />
                        <template v-else-if="coauthors?.length">
                            <ul class="arc-coauthor-list">
                                <li v-for="person in coauthors" :key="person.id">
                                    <RouterLink
                                        class="arc-coauthor"
                                        :to="{ name: 'scholar-detail', params: { id: person.id } }"
                                    >
                                        <ScholarAvatar :name="person.name" size="sm" />
                                        <span class="arc-coauthor-main">
                                            <strong>{{ person.name }}</strong>
                                            <small>
                                                <Icon name="building" :size="16" />
                                                {{ person.institutionNames.join('、') || '机构未详' }}
                                            </small>
                                        </span>
                                        <StatusBadge
                                            :tone="person.claimState === 'claimed' ? 'success' : 'neutral'"
                                            :icon="person.claimState === 'claimed' ? 'claim' : 'unclaimed'"
                                            :label="person.claimState === 'claimed' ? '已认领' : '未认领'"
                                        />
                                    </RouterLink>
                                </li>
                            </ul>
                            <footer v-if="coauthorHasMore || coauthorMoreFailed" class="arc-load-more">
                                <p v-if="coauthorMoreFailed" role="alert" class="arc-hint">
                                    <Icon name="warning" :size="16" />
                                    更多合作者暂时无法读取，已显示前 {{ coauthors.length }} 位。
                                </p>
                                <ActionButton
                                    v-if="coauthorHasMore"
                                    text="加载更多"
                                    size="sm"
                                    :disabled="coauthorState === 'loading'"
                                    @click="loadCoauthors(coauthorPage + 1)"
                                />
                            </footer>
                        </template>
                    </div>

                    <div v-else class="arc-panel arc-tab-panel" aria-label="档案完善度">
                        <SkeletonBlock v-if="completenessState === 'loading'" variant="text" :count="3" label="正在读取完善度" />
                        <StatePanel
                            v-else-if="completenessState === 'forbidden'"
                            kind="forbidden"
                            :title="lockedTitle"
                            :message="lockedMessage"
                        >
                            <ActionButton v-if="completenessFailure?.status === 401" to="/login" text="登录账号" size="sm" />
                        </StatePanel>
                        <StatePanel
                            v-else-if="completenessState === 'error'"
                            kind="error"
                            title="完善度暂时不可用"
                            :message="`${completenessFailure?.message ?? '请求失败'}（traceId: ${completenessFailure?.traceId ?? '—'}）`"
                        >
                            <ActionButton text="重试" size="sm" @click="loadCompleteness" />
                        </StatePanel>
                        <template v-else-if="completenessState === 'ready' && completeness">
                            <ul class="arc-completeness-tiles" aria-label="待补充项统计">
                                <li v-for="kind in MISSING_KINDS" :key="kind">
                                    <Icon :name="MISSING_META[kind].icon" :size="20" />
                                    <strong class="mono">{{ missingByKind[kind] }}</strong>
                                    <span>{{ MISSING_META[kind].label }}</span>
                                </li>
                            </ul>
                            <div v-if="!completeness.missingItems.length" class="arc-completeness-done">
                                <span class="arc-done-mark" aria-hidden="true"><Icon name="check" :size="20" /></span>
                                <div>
                                    <p class="arc-done-title">档案信息完整</p>
                                    <p class="arc-done-note">没有待补充的字段、未关联成果或缺失来源。</p>
                                </div>
                            </div>
                            <TimelineRail v-else :items="missingEntries" label="待补充项" />
                        </template>
                        <p v-else class="arc-hint">
                            <Icon name="info" :size="16" />
                            完善度仅对有维护权限的学者展示。
                        </p>
                    </div>
                </section>
            </div>
        </template>
    </div>
</template>