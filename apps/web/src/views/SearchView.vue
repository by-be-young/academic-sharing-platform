<script setup lang="ts">
/**
 * 页面 01/02 检索页：条件与页码全部保存在 URL，刷新或令牌续期后由 URL 还原输入。
 * 只经网关访问 /api/v1/search/outputs，多值字段在契约中是 OR，跨字段为 AND。
 */
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import SummaryList from '@/components/SummaryList.vue'
import { ApiError, api } from '@/api/client'
import type { SearchResult, SortMode } from '@/api/contract'
import { typeLabel } from '@/api/format'

const route = useRoute()
const router = useRouter()

const PAGE_SIZE = 10
const TYPE_OPTIONS = ['paper', 'patent', 'project', 'award'] as const
const SORT_OPTIONS: Array<{ value: SortMode; label: string }> = [
    { value: 'relevance', label: '相关性' },
    { value: 'recency', label: '发表时间' },
    { value: 'citations', label: '引用量' },
]

const keyword = ref('')
const status = ref<'idle' | 'loading' | 'ready' | 'forbidden' | 'error'>('idle')
const result = ref<SearchResult | null>(null)
const failure = ref<ApiError | null>(null)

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
const cursor = computed(() => page.value > windowEnd ? values('cursor')[0] : undefined)
const missingFields = computed(() => fields.value.filter(field =>
    !result.value?.facets.field.some(bucket => bucket.value === field)))
const invalidYears = computed(() => failure.value?.details.some(item => item.reason === 'year_to_before_year_from'))
const invalidCursor = computed(() => failure.value?.details.some(item => item.field === 'cursor'))
let sequence = 0

// 页码仅用于展示，窗口外由 URL 保存当前游标，浏览器历史保留上一页的完整请求。
function nextPage(): void {
    const next = page.value + 1
    router.push({
        query: { ...route.query, page: String(next), cursor: next > windowEnd ? result.value?.nextCursor : undefined },
        state: { previousSearch: true },
    })
}

function previousPage(): void {
    if (page.value > windowEnd + 1) {
        router.back()
        return
    }
    router.push({ query: { ...route.query, page: String(page.value - 1), cursor: undefined } })
}

const hasConditions = computed(
    () => keyword.value.trim() !== '' || types.value.length > 0 || fields.value.length > 0 ||
        years.value.from !== '' || years.value.to !== '',
)
const totalPages = computed(() => {
    const total = result.value?.total ?? 0
    const size = result.value?.size ?? PAGE_SIZE
    return Math.max(1, Math.ceil(total / size))
})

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

function submit(): void {
    push({ q: keyword.value.trim() })
}

function reset(): void {
    keyword.value = ''
    router.push({ path: '/search' })
}

async function load(): Promise<void> {
    const current = ++sequence
    failure.value = null
    result.value = null
    if (!hasConditions.value) {
        status.value = 'idle'
        return
    }
    status.value = 'loading'
    if (page.value > windowEnd && !cursor.value) {
        status.value = 'error'
        return
    }
    try {
        const response = await api.searchOutputs({
            q: keyword.value.trim() || undefined,
            type: types.value.length ? types.value : undefined,
            field: fields.value.length ? fields.value : undefined,
            yearFrom: years.value.from ? Number(years.value.from) : undefined,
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
        status.value = failure.value.isForbidden ? 'forbidden' : 'error'
    }
}

watch(() => route.fullPath, () => {
    syncFromRoute()
    void load()
}, { immediate: true })

function selectValue(event: Event): string {
    return (event.target as HTMLSelectElement).value
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="ARCHIVE / 01" en="RESEARCH ARCHIVE" title="成果档案"
            description="从一个问题开始，沿着研究的脉络发现更多。" />
        <form class="search-toolbar" @submit.prevent="submit">
            <label class="sr-only" for="archive-query">检索关键词</label>
            <span class="search-symbol" aria-hidden="true">⌕</span>
            <input id="archive-query" v-model="keyword" type="search" placeholder="标题、作者、关键词" />
            <ActionButton text="检索成果" size="sm" variant="signal" :rail="false" type="submit" />
        </form>

        <div class="archive-layout">
            <aside class="filter-rail" aria-label="成果筛选">
                <div class="rail-heading">
                    <span class="eyebrow">FILTER BY TYPE</span>
                    <button class="text-button" type="button" @click="reset">重置</button>
                </div>
                <button class="category-item" :class="{ 'is-selected': types.length === 0 }" type="button"
                    :aria-pressed="types.length === 0" @click="push({ type: [] })">
                    <span><strong>全部类型</strong><small>ALL OUTPUTS</small></span>
                    <span class="mono">{{ result?.total ?? '—' }}</span>
                </button>
                <button v-for="type in TYPE_OPTIONS" :key="type" class="category-item"
                    :class="{ 'is-selected': types.includes(type) }" :aria-pressed="types.includes(type)"
                    type="button" @click="toggleMulti('type', type)">
                    <span><strong>{{ typeLabel(type) }}</strong><small>{{ type.toUpperCase() }}</small></span>
                    <span class="mono">{{
                        result?.facets.type.find((bucket) => bucket.value === type)?.count ?? '—'
                    }}</span>
                </button>

                <div class="rail-fields">
                    <label for="year-from">年份区间</label>
                    <div class="year-range">
                        <input id="year-from" :value="years.from" type="number" inputmode="numeric" min="1"
                            max="9999" placeholder="起" @change="push({ yearFrom: selectValue($event) })" />
                        <span aria-hidden="true">–</span>
                        <input :value="years.to" type="number" inputmode="numeric" min="1" max="9999"
                            placeholder="止" aria-label="结束年份"
                            @change="push({ yearTo: selectValue($event) })" />
                    </div>
                    <label for="sort-select">排序</label>
                    <select id="sort-select" :value="sort" @change="push({ sort: selectValue($event) })">
                        <option v-for="option in SORT_OPTIONS" :key="option.value" :value="option.value">
                            {{ option.label }}
                        </option>
                    </select>
                    <label for="field-select">学科方向</label>
                    <select id="field-select" :value="fields[0] ?? ''"
                        @change="push({ field: selectValue($event) ? [selectValue($event)] : [] })">
                        <option value="">全部学科</option>
                        <option v-for="field in missingFields" :key="field" :value="field">{{ field }}</option>
                        <option v-for="bucket in result?.facets.field ?? []" :key="bucket.value" :value="bucket.value">
                            {{ bucket.value === 'UNCLASSIFIED' ? '未分类' : bucket.value }}（{{ bucket.count }}）
                        </option>
                    </select>
                    <button v-if="fields.length" type="button" class="text-button" @click="push({ field: [] })">
                        清除学科（{{ fields.join('、') }}）
                    </button>
                </div>
                <div class="rail-note">
                    <span class="eyebrow">ABOUT THIS ARCHIVE</span>
                    <p>多选类型按 OR 匹配，与年份、学科之间按 AND 组合。分面计数来自当前结果集。</p>
                </div>
            </aside>

            <section class="results-panel" aria-label="检索结果">
                <div class="results-toolbar">
                    <span>检索结果 <strong class="mono">{{
                        status === 'ready' ? String(result?.total ?? 0).padStart(2, '0') : '—'
                    }}</strong></span>
                    <span class="mono muted">{{ result?.effectiveSort ?? sort }}</span>
                </div>

                <StatePanel v-if="status === 'loading'" kind="loading" title="正在检索" message="正在从网关读取检索结果。" />
                <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权访问该检索范围"
                    message="当前身份没有访问该条件组合的权限。可调整条件或重新登录后再试。">
                    <ActionButton text="重置检索条件" size="sm" @click="reset" />
                </StatePanel>
                <StatePanel v-else-if="invalidYears" kind="error" title="起始年份应早于或等于结束年份"
                    message="请修改年份区间，修改后将自动检索。" />
                <StatePanel v-else-if="status === 'error' && (invalidCursor || !failure)" kind="error"
                    title="分页游标缺失或已失效" message="请保留当前条件重新检索。">
                    <ActionButton text="返回第一页" size="sm" @click="push({})" />
                </StatePanel>
                <StatePanel v-else-if="status === 'error'" kind="error" title="检索暂时不可用"
                    :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="load" />
                </StatePanel>
                <StatePanel v-else-if="status === 'idle'" kind="empty" title="你想探索什么？"
                    message="输入关键词，或选择一个成果类型、学科方向与年份。" />
                <template v-else>
                    <SummaryList v-if="result && result.items.length" :items="result.items" />
                    <StatePanel v-else kind="empty" title="没有找到匹配的成果"
                        message="试试更短的关键词，或放宽年份与类型筛选。" />
                    <div v-if="result && result.total > 0" class="pagination">
                        <span class="muted">第 {{ page }} / {{ totalPages }} 页，共
                            {{ result.total }} 项</span>
                        <nav aria-label="结果分页">
                            <button :disabled="page <= 1 || (page > windowEnd + 1 && !router.options.history.state.previousSearch)" type="button" aria-label="上一页"
                                @click="previousPage">←</button>
                            <button :disabled="page >= totalPages || (page >= windowEnd && !result.nextCursor)" type="button" aria-label="下一页"
                                @click="nextPage">→</button>
                        </nav>
                    </div>
                </template>
            </section>
        </div>
    </div>
</template>
