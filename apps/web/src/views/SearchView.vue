<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
/**
 * 页面 01 成果检索：条件与页码全部保存在 URL，刷新或令牌续期后由 URL 还原输入。
 * 只经网关访问 /api/v1/search/outputs，多值字段在契约中是 OR，跨字段为 AND。
 * 排版：顶部检索条 → 左侧年份直方图与学科芯片 → 右侧结果（行/卡视图切换、页码条）。
 * 零跳变：重新检索期间保留旧结果并标记「更新中」，失败时才替换为状态面板。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { ApiError, api } from '@/api/client'
import { BROWSE_TYPES } from '@/api/browse'
import type { SearchIn, SearchResult, SortMode, Suggestion } from '@/api/contract'
import { fieldLabel, typeLabel } from '@/api/format'
import { useSuggest } from '@/composables/useSuggest'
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
/** 推荐态固定展示条数：只取一小部分成果作为进入检索前的推荐内容。 */
const RECOMMEND_SIZE = 6
/** 推荐态固定按被引量精选，不随 URL 排序条件变化。 */
const RECOMMEND_SORT: SortMode = 'citations'
/** 检索结果最多展示前 10 页，每页 10 条，共前 100 条；继续浏览需细化关键词或筛选条件。 */
const MAX_SEARCH_PAGES = 10
const MAX_SEARCH_RESULTS = MAX_SEARCH_PAGES * PAGE_SIZE
const TYPE_OPTIONS = ['paper', 'patent', 'project', 'award'] as const
const TYPE_ICONS: Record<(typeof TYPE_OPTIONS)[number], IconName> = {
    paper: 'paper',
    patent: 'patent',
    project: 'project',
    award: 'award',
}
const SEARCH_SCOPE_OPTIONS: Array<{ value: SearchIn; label: string; placeholder: string }> = [
    { value: 'all', label: '全部', placeholder: '标题、作者、关键词' },
    { value: 'title', label: '标题', placeholder: '输入成果标题关键词' },
    { value: 'author', label: '作者', placeholder: '输入作者姓名' },
    { value: 'keyword', label: '关键词/摘要', placeholder: '输入关键词或摘要词' },
    { value: 'institution', label: '机构', placeholder: '输入机构名称' },
]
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
const status = ref<'loading' | 'ready' | 'forbidden' | 'error' | 'capped'>('loading')
const result = ref<SearchResult | null>(null)
const failure = ref<ApiError | null>(null)
/** 每次成功响应递增，仅在结果真正到达时触发一次入场动画，输入或筛选切换过程中不重播。 */
const resultRevision = ref(0)
/** 保留旧结果期间的更新标记，避免筛选时列表瞬间清空引起跳动 */
const loading = ref(false)
const view = ref<'rows' | 'cards'>('rows')
const jumpValue = ref('')
let sequence = 0
/** 默认显示合成样例（恢复 80 万演示数据）；取消勾选后 URL 写入 includeMock=false，仅看真实成果。 */
const includeMock = computed(() => values('includeMock')[0] !== 'false')
const {
    items: suggestItems,
    open: suggestOpen,
    activeIndex: suggestActive,
    query: querySuggest,
    close: closeSuggest,
    onKeydown: onSuggestKeydown,
} = useSuggest({ includeMock: () => includeMock.value })

function values(key: string): string[] {
    const raw = route.query[key]
    const list = Array.isArray(raw) ? raw : raw === undefined ? [] : [raw]
    return list.filter((item): item is string => typeof item === 'string' && item !== '')
}

const types = computed(() => values('type'))
const fields = computed(() => values('field'))
const years = computed(() => ({ from: values('yearFrom')[0] ?? '', to: values('yearTo')[0] ?? '' }))
const sort = computed<SortMode>(() => (values('sort')[0] as SortMode) ?? 'relevance')
const searchIn = computed<SearchIn>(() => {
    const raw = values('searchIn')[0]
    return SEARCH_SCOPE_OPTIONS.some((option) => option.value === raw) ? (raw as SearchIn) : 'all'
})
const searchPlaceholder = computed(
    () => SEARCH_SCOPE_OPTIONS.find((option) => option.value === searchIn.value)?.placeholder ?? '标题、作者、关键词',
)
/** 只使用已生效的 URL 关键词：用于结果高亮、推荐态判定与请求，输入中未提交的文字不影响当前结果。 */
const appliedKeyword = computed(() => (values('q')[0] ?? '').trim())
const highlightTerms = computed(() => appliedKeyword.value.split(/\s+/).filter(Boolean))
const page = computed(() => {
    const raw = Number(values('page')[0] ?? 1)
    // 非法、负数、小数与溢出页码统一回到第 1 页，避免把越界页码透传给网关。
    return Number.isSafeInteger(raw) && raw >= 1 ? raw : 1
})

const missingFields = computed(() =>
    fields.value.filter((field) => !result.value?.facets.field.some((bucket) => bucket.value === field)),
)
const invalidYears = computed(() => failure.value?.details.some((item) => item.reason === 'year_to_before_year_from'))

const hasConditions = computed(
    () =>
        appliedKeyword.value !== '' ||
        types.value.length > 0 ||
        fields.value.length > 0 ||
        years.value.from !== '' ||
        years.value.to !== '',
)
/** 无任何已生效条件时为推荐态：只展示一页固定数量的精选成果，不展示全库总数与分页。 */
const isRecommendation = computed(() => !hasConditions.value)

const totalPages = computed(() => {
    const total = Math.max(0, Number(result.value?.total) || 0)
    const rawSize = Number(result.value?.size)
    const size = Number.isFinite(rawSize) && rawSize > 0 ? rawSize : PAGE_SIZE
    return Math.max(1, Math.min(Math.ceil(total / size), MAX_SEARCH_PAGES))
})

/** 只统计当前已生效的条件数量，用于页头概况。 */
const activeCount = computed(
    () =>
        types.value.length +
        fields.value.length +
        (years.value.from ? 1 : 0) +
        (years.value.to ? 1 : 0) +
        (appliedKeyword.value ? 1 : 0) +
        (!includeMock.value ? 1 : 0),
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

const prevDisabled = computed(() => page.value <= 1)
const nextDisabled = computed(() => page.value >= totalPages.value)

/** 从年份分面提取可用年份上下界；忽略零计数、非整数与非正年份。 */
function facetYearBounds(buckets: SearchResult['facets']['year']): { min: number; max: number } | null {
    const years = buckets
        .map((bucket) => ({ year: Number(bucket.value), count: bucket.count }))
        .filter((item) => Number.isInteger(item.year) && item.year > 0 && item.count > 0)
    if (!years.length) return null
    return {
        min: Math.min(...years.map((item) => item.year)),
        max: Math.max(...years.map((item) => item.year)),
    }
}
/**
 * 年份输入的可调范围只取未带年份筛选时的分面：年份分面计数与筛选后的结果集一致，
 * 带年份筛选后分面会收缩到当前区间，若跟着收缩输入会被收束回原值而无法再调整。
 * 尚无完整范围（例如直接打开带年份条件的链接）时保留宽松范围，不限制调整。
 */
const yearBounds = ref<{ min: number; max: number } | null>(null)
const yearMin = computed(() => yearBounds.value?.min ?? 1)
const yearMax = computed(() => yearBounds.value?.max ?? 9999)

/** 页码条：首末页 + 当前页及前后各两页；当前页在首三页或末三页时固定展示首/末五页，少于 8 页全部列出。 */
type PageChip = { key: string; kind: 'page' | 'gap'; page?: number }

const pageItems = computed<PageChip[]>(() => {
    const total = totalPages.value
    const current = page.value
    if (total <= 7) {
        return Array.from({ length: total }, (_, index) => ({
            key: `p${index + 1}`,
            kind: 'page' as const,
            page: index + 1,
        }))
    }
    const numbers = new Set<number>()
    const add = (value: number): void => {
        if (value >= 1 && value <= total) numbers.add(value)
    }
    if (current <= 3) {
        for (let value = 1; value <= 5; value += 1) add(value)
        add(total)
    } else if (current >= total - 2) {
        add(1)
        for (let value = total - 4; value <= total; value += 1) add(value)
    } else {
        add(1)
        add(total)
        for (let value = current - 2; value <= current + 2; value += 1) add(value)
    }
    const sorted = [...numbers].sort((a, b) => a - b)
    const items: PageChip[] = []
    let previous: number | undefined
    for (const value of sorted) {
        if (previous !== undefined && value - previous > 1) {
            // 缺口只有一个页码时直接补上，不显示省略号。
            if (value - previous === 2) {
                items.push({ key: `p${previous + 1}`, kind: 'page', page: previous + 1 })
            } else {
                items.push({ key: `g${previous}-${value}`, kind: 'gap' })
            }
        }
        items.push({ key: `p${value}`, kind: 'page', page: value })
        previous = value
    }
    return items
})

const jumpTarget = computed<number | null>(() => {
    const value = Number(jumpValue.value)
    if (!Number.isInteger(value) || value < 1 || value > totalPages.value) return null
    return value === page.value ? null : value
})

// 线性页码直接写入 URL，深页也能用浏览器前进后退、刷新和直接访问复现。
function nextPage(): void {
    if (nextDisabled.value) return
    router.push({ query: { ...route.query, page: String(page.value + 1), cursor: undefined } })
}

function previousPage(): void {
    if (prevDisabled.value) return
    router.push({ query: { ...route.query, page: String(page.value - 1), cursor: undefined } })
}

function goToPage(target: number): void {
    if (target === page.value || target < 1 || target > totalPages.value) return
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
    closeSuggest()
}

function onKeywordInput(): void {
    querySuggest(keyword.value)
}

function onKeywordFocus(): void {
    if (keyword.value.trim() && !suggestOpen.value) querySuggest(keyword.value)
}

function onSuggestFocusOut(event: FocusEvent): void {
    const next = event.relatedTarget as Node | null
    if (!next || !(event.currentTarget as HTMLElement).contains(next)) closeSuggest()
}

function onKeywordKeydown(event: KeyboardEvent): void {
    const chosen = onSuggestKeydown(event)
    if (chosen) applySuggestion(chosen)
}

function applySuggestion(item: Suggestion): void {
    keyword.value = item.text
    closeSuggest()
    submit()
}

/** 年份输入：空值或低于数据可用年份时落到最小可用年份，超过最大可用年份时收束到最大年份。 */
function onYearInput(which: 'from' | 'to', event: Event): void {
    const input = event.target as HTMLInputElement
    const raw = input.value.trim()
    if (!raw) {
        input.value = ''
        push(which === 'from' ? { yearFrom: '' } : { yearTo: '' })
        return
    }
    const parsed = Number(raw)
    if (!Number.isFinite(parsed)) {
        input.value = which === 'from' ? years.value.from : years.value.to
        return
    }
    const clamp = Math.min(yearMax.value, Math.max(yearMin.value, Math.trunc(parsed)))
    const next = String(clamp)
    if (input.value !== next) input.value = next
    push(which === 'from' ? { yearFrom: next } : { yearTo: next })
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

/** 学科方向支持横向多选（同维度 OR），再次点击已选项取消。 */
function toggleField(value: string): void {
    toggleMulti('field', value)
}

/** 把大类与细分学科分层展示，用户可直观看到树形层级。 */
const fieldGroups = computed(() => {
    const sub = (value: string) => /^OA-F\d+$/.test(value)
    const major = fieldChips.value.filter((chip) => !sub(chip.value))
    const minor = fieldChips.value.filter((chip) => sub(chip.value))
    return [
        { key: 'major', label: '学科大类', chips: major },
        { key: 'minor', label: '细分学科', chips: minor },
    ].filter((group) => group.chips.length > 0)
})

function onYearRange(range: { from: string; to: string }): void {
    push({ yearFrom: range.from, yearTo: range.to })
}

function onSort(value: string): void {
    push({ sort: value === 'relevance' ? '' : value })
}

function onSearchIn(value: string): void {
    push({ searchIn: value === 'all' ? '' : value })
}

function onIncludeMock(event: Event): void {
    const checked = (event.target as HTMLInputElement).checked
    closeSuggest()
    push({ includeMock: checked ? '' : 'false' })
}

function onView(value: string): void {
    view.value = value === 'cards' ? 'cards' : 'rows'
}

function submit(): void {
    closeSuggest()
    push({ q: keyword.value.trim() })
}

function clearKeyword(): void {
    keyword.value = ''
    closeSuggest()
    push({ q: '' })
}

function reset(): void {
    keyword.value = ''
    closeSuggest()
    router.push({ path: '/archive/outputs' })
}

async function load(): Promise<void> {
    const current = ++sequence
    failure.value = null
    if (hasConditions.value && page.value > MAX_SEARCH_PAGES) {
        result.value = null
        status.value = 'capped'
        loading.value = false
        return
    }
    loading.value = true
    if (!result.value) status.value = 'loading'
    const browsing = isRecommendation.value
    const filterFrom = years.value.from
    const filterTo = years.value.to
    try {
        const response = await api.searchOutputs({
            q: browsing ? undefined : appliedKeyword.value || undefined,
            searchIn: searchIn.value === 'all' ? undefined : searchIn.value,
            includeMock: includeMock.value,
            // 推荐态不发送空查询：以四类成果类型的 OR 作为合法兜底，固定取第一页少量精选成果，仅随请求发送。
            type: types.value.length ? types.value : browsing ? [...BROWSE_TYPES] : undefined,
            field: fields.value.length ? fields.value : undefined,
            yearFrom: filterFrom ? Number(filterFrom) : undefined,
            yearTo: filterTo ? Number(filterTo) : undefined,
            sort: browsing ? RECOMMEND_SORT : sort.value,
            page: browsing ? 1 : page.value,
            size: browsing ? RECOMMEND_SIZE : PAGE_SIZE,
            facets: ['type', 'field', 'year'],
        })
        if (current !== sequence) return
        // 网关或代理返回缺字段信封时按错误态处理，避免模板访问不存在字段导致整页崩溃。
        if (
            !response || !Array.isArray(response.items) || !response.facets ||
            !Array.isArray(response.facets.type) || !Array.isArray(response.facets.field) ||
            !Array.isArray(response.facets.year)
        ) {
            throw new ApiError(0, 50001, '检索响应格式异常')
        }
        result.value = response
        if (!filterFrom && !filterTo) yearBounds.value = facetYearBounds(response.facets.year)
        resultRevision.value += 1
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
                    <dd v-if="isRecommendation">推荐</dd>
                    <dd v-else class="mono">{{ activeCount }}</dd>
                </div>
                <div v-if="!isRecommendation">
                    <dt>命中</dt>
                    <dd class="mono">{{ status === 'ready' ? (result?.total ?? 0) : '—' }}</dd>
                </div>
                <div v-if="!isRecommendation">
                    <dt>页</dt>
                    <dd class="mono">
                        <template v-if="status !== 'capped'">
                            {{ page }}<span class="arc-stat-dim">/{{ totalPages }}</span>
                        </template>
                        <template v-else>—</template>
                    </dd>
                </div>
            </dl>
        </header>

        <div class="arc-search-shell" @focusout="onSuggestFocusOut">
            <form class="arc-searchbar" role="search" @submit.prevent="submit">
                <span class="arc-searchbar-icon" aria-hidden="true"><Icon name="search" :size="20" /></span>
                <label class="sr-only" for="archive-scope">检索范围</label>
                <select
                    id="archive-scope"
                    class="arc-search-scope"
                    :value="searchIn"
                    aria-label="检索范围"
                    @change="onSearchIn(($event.target as HTMLSelectElement).value)"
                >
                    <option v-for="option in SEARCH_SCOPE_OPTIONS" :key="option.value" :value="option.value">
                        {{ option.label }}
                    </option>
                </select>
                <label class="sr-only" for="archive-query">检索关键词</label>
                <input
                    id="archive-query"
                    v-model="keyword"
                    type="search"
                    role="combobox"
                    aria-autocomplete="list"
                    aria-controls="archive-suggest-list"
                    :aria-expanded="suggestOpen"
                    :aria-activedescendant="suggestActive >= 0 ? `archive-suggest-${suggestActive}` : undefined"
                    :placeholder="searchPlaceholder"
                    autocomplete="off"
                    @input="onKeywordInput"
                    @focus="onKeywordFocus"
                    @keydown="onKeywordKeydown"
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
            <ul
                v-if="suggestOpen && suggestItems.length"
                id="archive-suggest-list"
                class="arc-suggest"
                role="listbox"
                aria-label="搜索联想"
            >
                <li v-for="(item, index) in suggestItems" :key="item.entityType + item.entityId" role="presentation">
                    <button
                        :id="`archive-suggest-${index}`"
                        type="button"
                        class="arc-suggest-item"
                        :class="{ 'is-active': index === suggestActive }"
                        role="option"
                        :aria-selected="index === suggestActive"
                        @mousedown.prevent
                        @click="applySuggestion(item)"
                    >
                        <Icon :name="item.entityType === 'scholar' ? 'user' : 'paper'" :size="15" aria-hidden="true" />
                        <span class="arc-suggest-text">{{ item.text }}</span>
                        <span class="arc-suggest-kind">{{ item.entityType === 'scholar' ? '学者' : '成果' }}</span>
                    </button>
                </li>
            </ul>
        </div>

        <div class="arc-typebar" role="group" aria-label="成果类型">
            <Chip
                label="全部"
                :count="!isRecommendation && result && status === 'ready' ? result.total : undefined"
                :icon="'archive'"
                :pressed="types.length === 0"
                @toggle="push({ type: [] })"
            />
            <Chip
                v-for="chip in typeChips"
                :key="chip.type"
                :label="chip.label"
                :icon="chip.icon"
                :count="!isRecommendation ? chip.count ?? undefined : undefined"
                :pressed="types.includes(chip.type)"
                @toggle="toggleMulti('type', chip.type)"
            />
            <label class="arc-mock-toggle" for="archive-include-mock">
                <input
                    id="archive-include-mock"
                    type="checkbox"
                    :checked="includeMock"
                    @change="onIncludeMock"
                />
                <span>显示合成数据</span>
            </label>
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
                            :min="yearMin"
                            :max="yearMax"
                            placeholder="起"
                            @change="onYearInput('from', $event)"
                        />
                        <span aria-hidden="true">–</span>
                        <input
                            :value="years.to"
                            type="number"
                            inputmode="numeric"
                            :min="yearMin"
                            :max="yearMax"
                            placeholder="止"
                            aria-label="结束年份"
                            @change="onYearInput('to', $event)"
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
                        :aria-label="`学科方向，共 ${fieldChips.length} 项，可多选，可拖动底部调整高度`"
                        title="可拖动底部调整高度"
                        @scroll.passive="syncFieldListScroll"
                    >
                        <div v-for="group in fieldGroups" :key="group.key" class="arc-chip-group">
                            <span class="arc-chip-group-label">{{ group.label }}</span>
                            <div class="arc-chip-group-items">
                                <Chip
                                    v-for="chip in group.chips"
                                    :key="chip.value"
                                    :label="chip.label"
                                    :count="!isRecommendation ? chip.count ?? undefined : undefined"
                                    :pressed="fields.includes(chip.value)"
                                    @toggle="toggleField(chip.value)"
                                />
                            </div>
                        </div>
                    </div>
                    <p v-else class="arc-rail-empty">—</p>
                </div>
            </aside>

            <section class="arc-results results-panel" aria-label="检索结果">
                <div class="arc-results-head">
                    <div class="arc-results-count">
                        <template v-if="isRecommendation">
                            <strong class="mono">{{ status === 'ready' ? String(result?.items.length ?? 0).padStart(2, '0') : '—' }}</strong>
                            <span>项推荐</span>
                            <StatusBadge
                                v-if="status === 'ready'"
                                tone="neutral"
                                icon="sparkle"
                                label="按被引量精选"
                            />
                        </template>
                        <template v-else>
                            <strong class="mono">{{ status === 'ready' ? String(result?.total ?? 0).padStart(2, '0') : '—' }}</strong>
                            <span>项成果</span>
                        </template>
                        <StatusBadge
                            v-if="loading && status === 'ready'"
                            tone="info"
                            icon="running"
                            label="更新中"
                        />
                    </div>
                    <div class="arc-results-tools">
                        <Segmented
                            v-if="!isRecommendation"
                            :model-value="sort"
                            :options="SORT_SEGMENTS"
                            label="排序方式"
                            size="sm"
                            @update:model-value="onSort"
                        />
                        <MethodHelp topic="search" />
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
                    v-else-if="status === 'capped'"
                    kind="empty"
                    art="search"
                    title="仅展示前 100 条结果"
                    message="当前页码超出可浏览范围，请返回第一页，或细化关键词与筛选条件。"
                >
                    <ActionButton text="返回第一页" size="sm" @click="push({})" />
                </StatePanel>
                <StatePanel
                    v-else-if="invalidYears"
                    kind="error"
                    title="起始年份应早于或等于结束年份"
                    message="请修改年份区间，修改后将自动检索。"
                />
                <StatePanel
                    v-else-if="status === 'error' && !failure"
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
                            <div :key="resultRevision" class="arc-swap">
                                <SummaryList :items="result.items" :view="view" :highlight="highlightTerms" />
                            </div>
                        </div>
                        <footer v-if="!isRecommendation && result.total > 0" class="arc-pager">
                            <p class="arc-pager-info">
                                <span>第 <strong class="mono">{{ page }}</strong> / {{ totalPages }} 页</span>
                                <span>共 <strong class="mono">{{ result.total }}</strong> 项</span>
                                <span v-if="result.total > MAX_SEARCH_RESULTS">
                                    仅展示前 <strong class="mono">{{ MAX_SEARCH_RESULTS }}</strong> 条
                                </span>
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
                                    :max="totalPages"
                                    placeholder="页"
                                    title="跳转到指定页"
                                />
                                <button type="submit" class="arc-page-btn arc-page-go" :disabled="jumpTarget === null">
                                    跳转
                                </button>
                            </form>
                        </footer>
                        <p v-if="isRecommendation" class="arc-rec-note">输入关键词或选择筛选条件，检索更多成果。</p>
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