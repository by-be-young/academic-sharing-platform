<script setup lang="ts">
/**
 * 页面 01 成果检索：条件与页码全部保存在 URL，刷新或令牌续期后由 URL 还原输入。
 * 只经网关访问 /api/v1/search/outputs，多值字段在契约中是 OR，跨字段为 AND。
 * 排版：顶部检索条 → 左侧年份直方图与学科芯片 → 右侧结果（行/卡视图切换、页码条）。
 * 零跳变：重新检索期间保留旧结果并标记「更新中」，失败时才替换为状态面板。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { ApiError, api } from '@/api/client'
import { BROWSE_YEAR_FROM } from '@/api/browse'
import type { SearchResult, SortMode } from '@/api/contract'
import { fieldLabel, typeLabel } from '@/api/format'
import ActionButton from '@/components/ActionButton.vue'
import Chip from '@/components/Chip.vue'
import Icon from '@/components/Icon.vue'
import Segmented from '@/components/Segmented.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import SummaryList from '@/components/SummaryList.vue'
import YearHistogram from '@/components/YearHistogram.vue'
import type { IconName } from '@/components/icons'
import type { SegmentedOption } from '@/components/ui-types'

const route = useRoute()
const router = useRouter()

const PAGE_SIZE = 10
const TYPE_OPTIONS = ['paper', 'patent', 'project', 'award'] as const
const TYPE_ICONS: Record<(typeof TYPE_OPTIONS)[number], IconName> = {
    paper: 'paper',
    patent: 'patent',
    project: 'project',
    award: 'award',
}
const SORT_OPTIONS: Array<{ value: SortMode; label: string; icon: IconName }> = [
    { value: 'relevance', label: '相关性', icon: 'sparkle' },
    { value: 'recency', label: '时间', icon: 'clock' },
    { value: 'citations', label: '被引', icon: 'quote' },
]
const SORT_SEGMENTS: SegmentedOption[] = SORT_OPTIONS.map((option) => ({
    value: option.value,
    label: option.label,
    icon: option.icon,
}))
const VIEW_SEGMENTS: SegmentedOption[] = [
    { value: 'rows', label: '列表', icon: 'rows' },
    { value: 'cards', label: '卡片', icon: 'grid' },
]

const keyword = ref('')
const status = ref<'loading' | 'ready' | 'forbidden' | 'error'>('loading')
const result = ref<SearchResult | null>(null)
const failure = ref<ApiError | null>(null)
/** 保留旧结果期间的更新标记，避免筛选时列表瞬间清空引起跳动 */
const loading = ref(false)
const view = ref<'rows' | 'cards'>('rows')
const jumpValue = ref('')
let sequence = 0

function values(key: string): string[] {
    const raw = route.query[key]
    const list = Array.isArray(raw) ? raw : raw === undefined ? [] : [raw]
    return list.filter((item): item is string => typeof item === 'string' && item !== '')
}

const types = computed(() => values('type'))
const fields = computed(() => values('field'))
const years = computed(() => ({ from: values('yearFrom')[0] ?? '', to: values('yearTo')[0] ?? '' }))
const sort = computed<SortMode>(() => (values('sort')[0] as SortMode) ?? 'relevance')
const page = computed(() => Math.max(1, Number(values('page')[0] ?? 1) || 1))

const windowEnd = 10000 / PAGE_SIZE
const cursor = computed(() => (page.value > windowEnd ? values('cursor')[0] : undefined))
const missingFields = computed(() =>
    fields.value.filter((field) => !result.value?.facets.field.some((bucket) => bucket.value === field)),
)
const invalidYears = computed(() => failure.value?.details.some((item) => item.reason === 'year_to_before_year_from'))
const invalidCursor = computed(() => failure.value?.details.some((item) => item.field === 'cursor'))

const hasConditions = computed(
    () =>
        keyword.value.trim() !== '' ||
        types.value.length > 0 ||
        fields.value.length > 0 ||
        years.value.from !== '' ||
        years.value.to !== '',
)

const totalPages = computed(() => {
    const total = result.value?.total ?? 0
    const size = result.value?.size ?? PAGE_SIZE
    return Math.max(1, Math.ceil(total / size))
})

/** 只统计当前已生效的条件数量，用于页头概况。 */
const activeCount = computed(
    () =>
        types.value.length +
        fields.value.length +
        (years.value.from ? 1 : 0) +
        (years.value.to ? 1 : 0) +
        (keyword.value.trim() ? 1 : 0),
)

const typeChips = computed(() =>
    TYPE_OPTIONS.map((type) => ({
        type,
        label: typeLabel(type),
        icon: TYPE_ICONS[type],
        count: result.value?.facets.type.find((bucket) => bucket.value === type)?.count ?? null,
    })),
)

/** 学科候选：分面排序保留契约顺序，未分类置后，已选但不在分面中的学科补在末尾以便取消。 */
const fieldChips = computed(() => {
    const buckets = result.value?.facets.field ?? []
    const list = buckets
        .filter((bucket) => bucket.value !== 'UNCLASSIFIED')
        .map((bucket) => ({ value: bucket.value, label: fieldLabel(bucket.value), count: bucket.count as number | null }))
    const unclassified = buckets.find((bucket) => bucket.value === 'UNCLASSIFIED')
    if (unclassified) list.push({ value: 'UNCLASSIFIED', label: fieldLabel('UNCLASSIFIED'), count: unclassified.count })
    for (const field of missingFields.value) {
        list.push({ value: field, label: fieldLabel(field), count: null })
    }
    return list
})

/** 学科筛选块限高 152px 内滚动：记录是否确有隐藏内容，用数量徽标的箭头与底部淡出提示可滚动。 */
const fieldListRef = ref<HTMLElement | null>(null)
const fieldListScrollable = ref(false)
const fieldListAtEnd = ref(true)
let fieldListObserver: ResizeObserver | null = null

function syncFieldListScroll(): void {
    const el = fieldListRef.value
    if (!el) {
        fieldListScrollable.value = false
        fieldListAtEnd.value = true
        return
    }
    fieldListScrollable.value = el.scrollHeight > el.clientHeight + 2
    fieldListAtEnd.value = el.scrollTop + el.clientHeight >= el.scrollHeight - 2
}

watch(
    fieldListRef,
    (el) => {
        fieldListObserver?.disconnect()
        if (el && typeof ResizeObserver !== 'undefined') {
            fieldListObserver = new ResizeObserver(syncFieldListScroll)
            fieldListObserver.observe(el)
        }
        void nextTick(syncFieldListScroll)
    },
    { flush: 'post' },
)

watch(
    fieldChips,
    () => {
        void nextTick(syncFieldListScroll)
    },
    { flush: 'post' },
)

onMounted(() => window.addEventListener('resize', syncFieldListScroll))
onBeforeUnmount(() => {
    fieldListObserver?.disconnect()
    window.removeEventListener('resize', syncFieldListScroll)
})

const prevDisabled = computed(
    () =>
        page.value <= 1 ||
        (page.value > windowEnd + 1 && !(router.options.history.state as { previousSearch?: boolean }).previousSearch),
)
const nextDisabled = computed(
    () => page.value >= totalPages.value || (page.value >= windowEnd && !result.value?.nextCursor),
)

const resultKey = computed(() =>
    [
        keyword.value.trim(),
        types.value.join(','),
        fields.value.join(','),
        years.value.from,
        years.value.to,
        sort.value,
        page.value,
        cursor.value ?? '',
        result.value?.items.map((item) => item.id).join(',') ?? '',
    ].join('|'),
)

/** 页码条：首尾页 + 当前页邻域，直跳只覆盖前一万条；深页由下一页按钮或浏览器历史到达。 */
type PageChip = { key: string; kind: 'page' | 'gap'; page?: number }

const pageItems = computed<PageChip[]>(() => {
    const total = totalPages.value
    const direct = Math.min(total, windowEnd)
    const current = page.value
    const items: PageChip[] = []
    const addPage = (value: number): void => {
        items.push({ key: `p${value}`, kind: 'page', page: value })
    }
    const addGap = (at: number): void => {
        if (items.length && items[items.length - 1]!.kind === 'gap') return
        items.push({ key: `g${at}`, kind: 'gap' })
    }
    const has = (value: number): boolean => items.some((item) => item.page === value)

    if (total <= 7) {
        for (let value = 1; value <= total; value += 1) addPage(value)
        return items
    }
    addPage(1)
    const anchor = Math.min(current, direct)
    const start = Math.max(2, anchor - 1)
    const end = Math.min(direct - 1, anchor + 1)
    if (start > 2) addGap(2)
    for (let value = start; value <= end; value += 1) addPage(value)
    if (end < direct - 1) addGap(end + 1)
    if (!has(direct)) {
        addGap(direct - 1)
        addPage(direct)
    }
    if (total > windowEnd && current > windowEnd && !has(current)) addPage(current)
    return items
})

const jumpTarget = computed<number | null>(() => {
    const value = Number(jumpValue.value)
    if (!Number.isInteger(value) || value < 1 || value > totalPages.value || value > windowEnd) return null
    return value === page.value ? null : value
})

// 页码仅用于展示，窗口外由 URL 保存当前游标，浏览器历史保留上一页的完整请求。
function nextPage(): void {
    if (nextDisabled.value) return
    const next = page.value + 1
    router.push({
        query: { ...route.query, page: String(next), cursor: next > windowEnd ? result.value?.nextCursor : undefined },
        state: { previousSearch: true },
    })
}

function previousPage(): void {
    if (prevDisabled.value) return
    if (page.value > windowEnd + 1) {
        router.back()
        return
    }
    router.push({ query: { ...route.query, page: String(page.value - 1), cursor: undefined } })
}

function goToPage(target: number): void {
    if (target === page.value || target > windowEnd) return
    router.push({ query: { ...route.query, page: target > 1 ? String(target) : undefined, cursor: undefined } })
}

function jumpTo(): void {
    const target = jumpTarget.value
    if (target === null) return
    jumpValue.value = ''
    goToPage(target)
}

/** URL 是唯一事实源：路由变化（含浏览器前进后退、刷新）都重建输入。 */
function syncFromRoute(): void {
    const raw = route.query.q
    keyword.value = typeof raw === 'string' ? raw : ''
}

function push(next: Record<string, string | string[]>): void {
    const params: Record<string, string | string[]> = { ...route.query } as Record<string, string | string[]>
    delete params.page
    delete params.cursor
    for (const [key, value] of Object.entries(next)) {
        if (value === '' || (Array.isArray(value) && value.length === 0)) delete params[key]
        else params[key] = value
    }
    router.push({ query: params })
}

function toggleMulti(key: 'type' | 'field', value: string): void {
    const current = values(key)
    const next = current.includes(value) ? current.filter((item) => item !== value) : [...current, value]
    push({ [key]: next })
}

/** 学科单选：点已选中的学科即取消，其余情况直接替换。 */
function toggleField(value: string): void {
    push({ field: fields.value.includes(value) ? [] : [value] })
}

function onYearRange(range: { from: string; to: string }): void {
    push({ yearFrom: range.from, yearTo: range.to })
}

function onSort(value: string): void {
    push({ sort: value === 'relevance' ? '' : value })
}

function onView(value: string): void {
    view.value = value === 'cards' ? 'cards' : 'rows'
}

function submit(): void {
    push({ q: keyword.value.trim() })
}

function clearKeyword(): void {
    keyword.value = ''
    push({ q: '' })
}

function reset(): void {
    keyword.value = ''
    router.push({ path: '/archive/outputs' })
}

async function load(): Promise<void> {
    const current = ++sequence
    failure.value = null
    if (page.value > windowEnd && !cursor.value) {
        loading.value = false
        result.value = null
        status.value = 'error'
        return
    }
    loading.value = true
    if (!result.value) status.value = 'loading'
    const browsing = !hasConditions.value
    try {
        const response = await api.searchOutputs({
            q: keyword.value.trim() || undefined,
            type: types.value.length ? types.value : undefined,
            field: fields.value.length ? fields.value : undefined,
            // 空条件浏览：契约禁止空查询，用 yearFrom=1 覆盖全部有年份的成果，仅随请求发送。
            yearFrom: years.value.from ? Number(years.value.from) : browsing ? BROWSE_YEAR_FROM : undefined,
            yearTo: years.value.to ? Number(years.value.to) : undefined,
            sort: sort.value,
            ...(cursor.value ? { cursor: cursor.value } : { page: page.value }),
            size: PAGE_SIZE,
            facets: ['type', 'field', 'year', 'institutionId'],
        })
        if (current !== sequence) return
        result.value = response
        status.value = 'ready'
    } catch (error) {
        if (current !== sequence) return
        failure.value = error instanceof ApiError ? error : new ApiError(0, 50001, '检索失败')
        result.value = null
        status.value = failure.value.isForbidden ? 'forbidden' : 'error'
    } finally {
        if (current === sequence) loading.value = false
    }
}

watch(
    () => route.fullPath,
    () => {
        syncFromRoute()
        void load()
    },
    { immediate: true },
)

function selectValue(event: Event): string {
    return (event.target as HTMLInputElement).value
}
</script>

<template>
    <div class="wrap arc-page">
        <header class="arc-masthead">
            <div class="arc-masthead-main">
                <span class="eyebrow">ARCHIVE / 01 · RESEARCH OUTPUTS</span>
                <h1>成果档案</h1>
            </div>
            <dl class="arc-masthead-stats" aria-label="当前检索概况">
                <div>
                    <dt>条件</dt>
                    <dd v-if="!hasConditions">全部</dd>
                    <dd v-else class="mono">{{ activeCount }}</dd>
                </div>
                <div>
                    <dt>命中</dt>
                    <dd class="mono">{{ status === 'ready' ? (result?.total ?? 0) : '—' }}</dd>
                </div>
                <div>
                    <dt>页</dt>
                    <dd class="mono">{{ page }}<span class="arc-stat-dim">/{{ totalPages }}</span></dd>
                </div>
            </dl>
        </header>

        <form class="arc-searchbar" role="search" @submit.prevent="submit">
            <span class="arc-searchbar-icon" aria-hidden="true"><Icon name="search" :size="20" /></span>
            <label class="sr-only" for="archive-query">检索关键词</label>
            <input
                id="archive-query"
                v-model="keyword"
                type="search"
                placeholder="标题、作者、关键词"
                autocomplete="off"
            />
            <button
                v-if="keyword.trim()"
                type="button"
                class="arc-searchbar-clear"
                aria-label="清空关键词"
                @click="clearKeyword"
            >
                <Icon name="close" :size="16" />
            </button>
            <ActionButton text="检索" size="sm" variant="signal" :rail="false" type="submit" />
        </form>

        <div class="arc-typebar" role="group" aria-label="成果类型">
            <Chip
                label="全部"
                :count="result && status === 'ready' ? result.total : undefined"
                :icon="'archive'"
                :pressed="types.length === 0"
                @toggle="push({ type: [] })"
            />
            <Chip
                v-for="chip in typeChips"
                :key="chip.type"
                :label="chip.label"
                :icon="chip.icon"
                :count="chip.count ?? undefined"
                :pressed="types.includes(chip.type)"
                @toggle="toggleMulti('type', chip.type)"
            />
        </div>

        <div class="arc-search-layout">
            <aside class="arc-rail" aria-label="成果筛选">
                <div class="arc-rail-block">
                    <div class="arc-rail-head">
                        <span class="eyebrow">YEAR</span>
                        <span class="arc-rail-title">年份</span>
                        <button
                            v-if="years.from || years.to"
                            type="button"
                            class="arc-clear"
                            @click="push({ yearFrom: '', yearTo: '' })"
                        >
                            清除
                        </button>
                    </div>
                    <YearHistogram
                        :buckets="result?.facets.year ?? []"
                        :from="years.from"
                        :to="years.to"
                        @select="onYearRange"
                    />
                    <div class="arc-year-range year-range">
                        <label class="sr-only" for="year-from">起始年份</label>
                        <input
                            id="year-from"
                            :value="years.from"
                            type="number"
                            inputmode="numeric"
                            min="1"
                            max="9999"
                            placeholder="起"
                            @change="push({ yearFrom: selectValue($event) })"
                        />
                        <span aria-hidden="true">–</span>
                        <input
                            :value="years.to"
                            type="number"
                            inputmode="numeric"
                            min="1"
                            max="9999"
                            placeholder="止"
                            aria-label="结束年份"
                            @change="push({ yearTo: selectValue($event) })"
                        />
                    </div>
                </div>

                <div class="arc-rail-block">
                    <div class="arc-rail-head">
                        <span class="eyebrow">FIELD</span>
                        <span class="arc-rail-title">学科方向</span>
                        <span
                            v-if="fieldChips.length"
                            class="arc-rail-count mono"
                            :title="`共 ${fieldChips.length} 个学科方向，列表可滚动`"
                        >
                            {{ fieldChips.length }}
                            <Icon
                                v-if="fieldListScrollable"
                                name="expand"
                                :size="12"
                                :class="{ 'is-end': fieldListAtEnd }"
                                aria-hidden="true"
                            />
                        </span>
                        <button v-if="fields.length" type="button" class="arc-clear" @click="push({ field: [] })">
                            清除
                        </button>
                    </div>
                    <div
                        v-if="fieldChips.length"
                        ref="fieldListRef"
                        class="arc-chips"
                        :class="{ 'is-scrollable': fieldListScrollable && !fieldListAtEnd }"
                        role="group"
                        :aria-label="`学科方向，共 ${fieldChips.length} 项，可滚动`"
                        @scroll.passive="syncFieldListScroll"
                    >
                        <Chip
                            v-for="chip in fieldChips"
                            :key="chip.value"
                            :label="chip.label"
                            :count="chip.count ?? undefined"
                            :pressed="fields.includes(chip.value)"
                            @toggle="toggleField(chip.value)"
                        />
                    </div>
                    <p v-else class="arc-rail-empty">—</p>
                </div>
            </aside>

            <section class="arc-results results-panel" aria-label="检索结果">
                <div class="arc-results-head">
                    <div class="arc-results-count">
                        <strong class="mono">{{ status === 'ready' ? String(result?.total ?? 0).padStart(2, '0') : '—' }}</strong>
                        <span>项成果</span>
                        <StatusBadge
                            v-if="!hasConditions && status === 'ready'"
                            tone="neutral"
                            icon="archive"
                            label="全部已知年份"
                        />
                        <StatusBadge
                            v-if="loading && status === 'ready'"
                            tone="info"
                            icon="running"
                            label="更新中"
                        />
                    </div>
                    <div class="arc-results-tools">
                        <Segmented
                            :model-value="sort"
                            :options="SORT_SEGMENTS"
                            label="排序方式"
                            size="sm"
                            @update:model-value="onSort"
                        />
                        <Segmented
                            :model-value="view"
                            :options="VIEW_SEGMENTS"
                            label="结果视图"
                            size="sm"
                            @update:model-value="onView"
                        />
                    </div>
                </div>

                <StatePanel
                    v-if="status === 'loading'"
                    kind="loading"
                    title="正在检索"
                    message="正在从网关读取检索结果。"
                />
                <StatePanel
                    v-else-if="status === 'forbidden'"
                    kind="forbidden"
                    title="无权访问该检索范围"
                    message="当前身份没有访问该条件组合的权限。可调整条件或重新登录后再试。"
                >
                    <ActionButton text="重置检索条件" size="sm" @click="reset" />
                </StatePanel>
                <StatePanel
                    v-else-if="invalidYears"
                    kind="error"
                    title="起始年份应早于或等于结束年份"
                    message="请修改年份区间，修改后将自动检索。"
                />
                <StatePanel
                    v-else-if="status === 'error' && (invalidCursor || !failure)"
                    kind="error"
                    title="分页游标缺失或已失效"
                    message="请保留当前条件重新检索。"
                >
                    <ActionButton text="返回第一页" size="sm" @click="push({})" />
                </StatePanel>
                <StatePanel
                    v-else-if="status === 'error'"
                    kind="error"
                    title="检索暂时不可用"
                    :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`"
                >
                    <ActionButton text="重试" size="sm" @click="load" />
                </StatePanel>

                <template v-else>
                    <template v-if="result && result.items.length">
                        <div class="arc-results-body" :class="{ 'is-updating': loading }" :aria-busy="loading">
                            <div :key="resultKey" class="arc-swap">
                                <SummaryList :items="result.items" :view="view" />
                            </div>
                        </div>
                        <footer v-if="result.total > 0" class="arc-pager pagination">
                            <p class="arc-pager-info">
                                <span>第 <strong class="mono">{{ page }}</strong> / {{ totalPages }} 页</span>
                                <span>共 <strong class="mono">{{ result.total }}</strong> 项</span>
                            </p>
                            <nav class="arc-pager-nav" aria-label="结果分页">
                                <button
                                    type="button"
                                    class="arc-page-btn"
                                    :disabled="prevDisabled"
                                    aria-label="上一页"
                                    @click="previousPage"
                                >
                                    <Icon name="back" :size="16" />
                                </button>
                                <template v-for="item in pageItems" :key="item.key">
                                    <span v-if="item.kind === 'gap'" class="arc-page-gap" aria-hidden="true">…</span>
                                    <button
                                        v-else
                                        type="button"
                                        class="arc-page-btn arc-page-num"
                                        :class="{ 'is-current': item.page === page }"
                                        :aria-current="item.page === page ? 'page' : undefined"
                                        :disabled="item.page === page"
                                        @click="goToPage(item.page!)"
                                    >
                                        <span class="mono">{{ item.page }}</span>
                                    </button>
                                </template>
                                <button
                                    type="button"
                                    class="arc-page-btn"
                                    :disabled="nextDisabled"
                                    aria-label="下一页"
                                    @click="nextPage"
                                >
                                    <Icon name="forward" :size="16" />
                                </button>
                            </nav>
                            <form class="arc-pager-jump" @submit.prevent="jumpTo">
                                <label class="sr-only" for="page-jump">跳转页码</label>
                                <input
                                    id="page-jump"
                                    v-model="jumpValue"
                                    class="mono"
                                    type="number"
                                    inputmode="numeric"
                                    min="1"
                                    :max="Math.min(totalPages, windowEnd)"
                                    placeholder="页"
                                    :title="totalPages > windowEnd ? '超过一万条的深页请用下一页连续翻页' : '跳转到指定页'"
                                />
                                <button type="submit" class="arc-page-btn arc-page-go" :disabled="jumpTarget === null">
                                    跳转
                                </button>
                            </form>
                        </footer>
                    </template>
                    <StatePanel
                        v-else
                        kind="empty"
                        art="search"
                        title="没有找到匹配的成果"
                        message="试试更短的关键词，或放宽年份与类型筛选。"
                    >
                        <ActionButton text="重置检索条件" size="sm" @click="reset" />
                    </StatePanel>
                </template>
            </section>
        </div>
    </div>
</template>