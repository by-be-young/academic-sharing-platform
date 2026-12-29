<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
/**
 * 页面 02 学者目录：调用 /api/v1/search/scholars（q 必填）。
 * 结果只含公开档案卡；未认领档案带徽章，不按认领状态过滤。
 * 卡片以缩写圈、机构图标与认领徽章表达身份，结果过多时提示细化姓名而不是伪造分页。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { ApiError, api } from '@/api/client'
import { BROWSE_SORT, BROWSE_YEAR_FROM } from '@/api/browse'
import type { ScholarSearch, Suggestion } from '@/api/contract'
import ActionButton from '@/components/ActionButton.vue'
import Chip from '@/components/Chip.vue'
import HighlightText from '@/components/HighlightText.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { navigateShared } from '@/composables/viewTransition'
import { useSuggest } from '@/composables/useSuggest'

interface AuthorChip {
    id: string
    name: string
}

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const status = ref<'idle' | 'loading' | 'ready' | 'forbidden' | 'error'>('idle')
const result = ref<ScholarSearch | null>(null)
const failure = ref<ApiError | null>(null)
const authorChips = ref<AuthorChip[]>([])
const bootstrapping = ref(false)
const terms = computed(() => (typeof route.query.q === 'string' ? route.query.q.trim() : ''))
const highlightTerms = computed(() => terms.value.split(/\s+/).filter(Boolean))
/** 默认显示合成学者；取消勾选后 URL 写入 includeMock=false，仅看真实学者。 */
const includeMock = computed(() => {
    const raw = route.query.includeMock
    const value = Array.isArray(raw) ? raw[0] : raw
    return value !== 'false'
})
/** 认领状态与机构筛选：状态单选，机构可多选 OR，与姓名关键词按 AND 组合。 */
const claimState = computed<'claimed' | 'unclaimed' | ''>(() => {
    const raw = route.query.claimState
    const value = Array.isArray(raw) ? raw[0] : raw
    return value === 'claimed' || value === 'unclaimed' ? value : ''
})
const selectedInstitutions = computed(() => {
    const raw = route.query.institutionId
    const values = Array.isArray(raw) ? raw : raw ? [raw] : []
    return values.filter((value): value is string => typeof value === 'string' && value !== '')
})
const institutionBuckets = computed(() => {
    const facet = result.value?.facets?.find((item) => item.name === 'institutionId')
    return facet?.buckets ?? []
})
const truncated = computed(() => !!result.value && result.value.total > result.value.items.length)
let run = 0
/** 用户主动清空关键词后停在空态，不再被自动检索首位作者填回默认姓名。 */
let clearedByUser = false
/** 学者检索只接受学者实体联想，成果标题候选不混入姓名输入。 */
const {
    items: suggestItems,
    open: suggestOpen,
    activeIndex: suggestActive,
    query: querySuggest,
    close: closeSuggest,
    onKeydown: onSuggestKeydown,
} = useSuggest({ filter: (item) => item.entityType === 'scholar', includeMock: () => includeMock.value })

function queryFor(name: string): Record<string, string | string[]> {
    return {
        q: name,
        ...(includeMock.value ? {} : { includeMock: 'false' }),
        ...(claimState.value ? { claimState: claimState.value } : {}),
        ...(selectedInstitutions.value.length ? { institutionId: selectedInstitutions.value } : {}),
    }
}

function setClaimState(value: string): void {
    const query: Record<string, string | string[]> = { ...queryFor(terms.value) }
    if (!value || value === claimState.value) delete query.claimState
    else query.claimState = value
    router.push({ query })
}

function toggleInstitution(value: string): void {
    const current = selectedInstitutions.value
    const next = current.includes(value) ? current.filter((item) => item !== value) : [...current, value]
    const query: Record<string, string | string[]> = { ...queryFor(terms.value) }
    if (next.length) query.institutionId = next
    else delete query.institutionId
    router.push({ query })
}

function clearScholarFilters(): void {
    const query: Record<string, string | string[]> = { ...queryFor(terms.value) }
    delete query.claimState
    delete query.institutionId
    router.push({ query })
}

function search(): void {
    closeSuggest()
    const name = keyword.value.trim()
    // 提交空关键词与点清空等效：清空输入并停在空态，不再自动选回首位作者。
    clearedByUser = !name
    router.push({ query: name ? (queryFor(name) as Record<string, string>) : (includeMock.value ? {} : { includeMock: 'false' }) })
}

function clearKeyword(): void {
    keyword.value = ''
    search()
}

function onIncludeMock(event: Event): void {
    const checked = (event.target as HTMLInputElement).checked
    closeSuggest()
    const query: Record<string, string> = { ...route.query } as Record<string, string>
    if (checked) delete query.includeMock
    else query.includeMock = 'false'
    router.push({ query })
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
    search()
}

/** 保留真实 href，组合键与中键可继续在新标签页打开。 */
function scholarHref(id: string): string {
    return router.resolve({ name: 'scholar-detail', params: { id } }).href
}

/** 机构字段可能缺失或含空项，统一过滤后展示，避免异常响应触发模板错误。 */
function institutionText(names: unknown): string {
    return Array.isArray(names) ? names.filter((name): name is string => typeof name === 'string' && name !== '').join('、') : ''
}

/** 缩写圈从目录卡变形到学者门户的档案卡；组合键与中键保留浏览器默认行为。 */
function openScholar(event: MouseEvent, id: string): void {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
        return
    }
    event.preventDefault()
    void navigateShared(
        `scholar:${id}`,
        () => router.push({ name: 'scholar-detail', params: { id } }),
        { name: 'scholar-detail', params: { id } },
    )
}

/** 读取最近线上成果并按作者去重，取前 8 位作为速览候选；请求失败或已被新检索取代时返回 null。 */
async function fetchAuthorChips(token: number): Promise<AuthorChip[] | null> {
    try {
        const recent = await api.searchOutputs({
            yearFrom: BROWSE_YEAR_FROM,
            sort: BROWSE_SORT,
            size: 8,
            includeMock: includeMock.value,
        })
        if (token !== run) return null
        const seen = new Set<string>()
        const chips: AuthorChip[] = []
        for (const item of recent.items ?? []) {
            for (const author of item.authors ?? []) {
                if (!author.id || !author.name || seen.has(author.id)) continue
                seen.add(author.id)
                chips.push({ id: author.id, name: author.name })
                if (chips.length >= 8) break
            }
            if (chips.length >= 8) break
        }
        return chips
    } catch {
        return null
    }
}

/**
 * 无关键词进入目录时读取最近线上成果，去重收集作者作为“最近成果作者速览”，
 * 并自动用首位作者姓名发起一次合法检索（学者检索 q 必填）。
 * 若最近成果没有作者信息或请求失败，则降级为提示输入姓名的空态。
 */
async function bootstrapAuthors(token: number): Promise<void> {
    bootstrapping.value = true
    status.value = 'idle'
    result.value = null
    const chips = await fetchAuthorChips(token)
    if (token !== run) return
    bootstrapping.value = false
    if (!chips) return
    authorChips.value = chips
}

/** 清空后切换合成数据范围时静默刷新速览作者，不改变当前空态，也不自动发起检索。 */
async function refreshAuthorChips(token: number): Promise<void> {
    const chips = await fetchAuthorChips(token)
    if (token !== run || !chips) return
    authorChips.value = chips
}

async function load(): Promise<void> {
    const token = ++run
    closeSuggest()
    keyword.value = terms.value
    if (!terms.value) {
        status.value = 'idle'
        result.value = null
        failure.value = null
        // 用户清空或提交空关键词：保持输入框为空并停在空态，速览作者仍可点选。
        if (clearedByUser) {
            void refreshAuthorChips(token)
            return
        }
        // 直接进入目录（无 q）时只展示速览作者，不自动填入默认姓名发起检索。
        if (authorChips.value.length) return
        await bootstrapAuthors(token)
        return
    }
    clearedByUser = false
    status.value = 'loading'
    failure.value = null
    try {
        const response = await api.searchScholars({
            q: terms.value,
            page: 1,
            size: 20,
            includeMock: includeMock.value,
            ...(claimState.value ? { claimState: claimState.value } : {}),
            ...(selectedInstitutions.value.length ? { institutionId: selectedInstitutions.value } : {}),
            facets: ['institutionId'],
        })
        if (token !== run) return
        if (!response || !Array.isArray(response.items)) {
            throw new ApiError(0, 50001, '学者检索响应格式异常')
        }
        result.value = response
        status.value = 'ready'
    } catch (error) {
        if (token !== run) return
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '学者检索失败')
        failure.value = apiError
        result.value = null
        status.value = apiError.isForbidden ? 'forbidden' : 'error'
    }
}

watch(
    () => [route.query.q, route.query.includeMock, route.query.claimState, route.query.institutionId],
    () => void load(),
    { immediate: true },
)
</script>

<template>
    <div class="wrap arc-page">
        <header class="arc-masthead">
            <div class="arc-masthead-main">
                <span class="eyebrow">ARCHIVE / 02 · SCHOLAR DIRECTORY</span>
                <h1>学者目录<MethodHelp topic="scholars" /></h1>
            </div>
            <dl class="arc-masthead-stats" aria-label="当前检索概况">
                <div>
                    <dt>命中</dt>
                    <dd class="mono">{{ status === 'ready' ? (result?.total ?? 0) : '—' }}</dd>
                </div>
                <div>
                    <dt>显示</dt>
                    <dd class="mono">{{ result?.items.length ?? 0 }}</dd>
                </div>
            </dl>
        </header>

        <div class="arc-search-shell" @focusout="onSuggestFocusOut">
            <form class="arc-searchbar" role="search" @submit.prevent="search">
                <span class="arc-searchbar-icon" aria-hidden="true"><Icon name="search" :size="20" /></span>
                <label class="sr-only" for="scholar-query">检索学者</label>
                <input
                    id="scholar-query"
                    v-model="keyword"
                    type="search"
                    role="combobox"
                    aria-autocomplete="list"
                    aria-controls="scholar-suggest-list"
                    :aria-expanded="suggestOpen"
                    :aria-activedescendant="suggestActive >= 0 ? `scholar-suggest-${suggestActive}` : undefined"
                    :placeholder="authorChips[0] ? `按姓名检索学者，例如 ${authorChips[0].name}` : '输入姓名检索学者'"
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
                <ActionButton text="查找学者" size="sm" variant="signal" :rail="false" type="submit" />
            </form>
            <ul
                v-if="suggestOpen && suggestItems.length"
                id="scholar-suggest-list"
                class="arc-suggest"
                role="listbox"
                aria-label="学者联想"
            >
                <li v-for="(item, index) in suggestItems" :key="item.entityType + item.entityId" role="presentation">
                    <button
                        :id="`scholar-suggest-${index}`"
                        type="button"
                        class="arc-suggest-item"
                        :class="{ 'is-active': index === suggestActive }"
                        role="option"
                        :aria-selected="index === suggestActive"
                        @mousedown.prevent
                        @click="applySuggestion(item)"
                    >
                        <Icon name="user" :size="15" aria-hidden="true" />
                        <span class="arc-suggest-text">{{ item.text }}</span>
                        <span class="arc-suggest-kind">学者</span>
                    </button>
                </li>
            </ul>
        </div>

        <div class="arc-search-options">
            <label class="arc-mock-toggle" for="scholar-include-mock">
                <input
                    id="scholar-include-mock"
                    type="checkbox"
                    :checked="includeMock"
                    @change="onIncludeMock"
                />
                <span>显示合成数据</span>
            </label>
        </div>

        <div class="arc-scholar-filters" role="group" aria-label="学者筛选">
            <div class="arc-chip-group">
                <span class="arc-chip-group-label">认领状态</span>
                <div class="arc-chip-group-items">
                    <Chip label="全部" icon="user" :pressed="claimState === ''" @toggle="setClaimState('')" />
                    <Chip label="已认领" icon="claim" :pressed="claimState === 'claimed'" @toggle="setClaimState('claimed')" />
                    <Chip label="未认领" icon="unclaimed" :pressed="claimState === 'unclaimed'" @toggle="setClaimState('unclaimed')" />
                </div>
            </div>
            <div v-if="institutionBuckets.length || selectedInstitutions.length" class="arc-chip-group">
                <span class="arc-chip-group-label">机构</span>
                <div class="arc-chip-group-items">
                    <Chip
                        v-for="bucket in institutionBuckets"
                        :key="bucket.value"
                        :label="bucket.value"
                        :count="bucket.count"
                        :pressed="selectedInstitutions.includes(bucket.value)"
                        @toggle="toggleInstitution(bucket.value)"
                    />
                    <Chip
                        v-for="id in selectedInstitutions.filter((item) => !institutionBuckets.some((bucket) => bucket.value === item))"
                        :key="id"
                        :label="id"
                        :pressed="true"
                        @toggle="toggleInstitution(id)"
                    />
                </div>
            </div>
            <button
                v-if="claimState || selectedInstitutions.length"
                type="button"
                class="arc-clear"
                @click="clearScholarFilters"
            >
                清除筛选
            </button>
        </div>

        <nav v-if="authorChips.length" class="arc-author-strip" aria-label="最近成果作者速览">
            <span class="arc-author-strip-label">
                <Icon name="user" :size="15" aria-hidden="true" />
                <span>最近成果作者</span>
            </span>
            <div class="arc-author-chips">
                <RouterLink
                    v-for="author in authorChips"
                    :key="author.id"
                    :to="{ name: 'scholars', query: queryFor(author.name) }"
                    class="arc-author-chip"
                    :class="{ 'is-active': author.name === terms }"
                    :aria-current="author.name === terms ? 'page' : undefined"
                >
                    <ScholarAvatar :name="author.name" size="sm" />
                    <span class="arc-author-chip-name">{{ author.name }}</span>
                </RouterLink>
            </div>
        </nav>

        <div v-if="status === 'loading' || bootstrapping" class="arc-scholar-grid" aria-hidden="true">
            <SkeletonBlock v-for="card in 6" :key="card" variant="card" :count="1" label="正在检索学者" />
        </div>
        <StatePanel
            v-else-if="status === 'forbidden'"
            kind="forbidden"
            title="无权检索学者"
            message="当前身份没有访问学者检索的权限。"
        >
            <ActionButton text="返回成果档案" size="sm" to="/archive/outputs" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'error'"
            kind="error"
            title="学者检索暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`"
        >
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'idle'"
            kind="empty"
            art="search"
            :title="authorChips.length ? '输入姓名检索学者' : '暂时没有可速览的作者'"
            :message="authorChips.length
                ? '在上方检索框输入学者姓名后点「查找学者」，或从「最近成果作者」中点选一位。'
                : '最近成果暂未提供可识别的作者姓名；请在上方输入学者姓名进行检索。'"
        />
        <StatePanel
            v-else-if="!result || result.items.length === 0"
            kind="empty"
            art="search"
            title="没有匹配的学者"
            message="试试更短的姓名，或确认是否使用了全名。"
        />

        <template v-else>
            <div class="arc-scholar-grid">
                <a
                    v-for="(scholar, index) in result.items"
                    :key="scholar.id"
                    :href="scholarHref(scholar.id)"
                    class="arc-scholar scholar-card"
                    @click="openScholar($event, scholar.id)"
                >
                    <span class="arc-scholar-index mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
                    <div class="arc-scholar-top">
                        <ScholarAvatar :name="scholar.name" size="md" :data-vt="`scholar:${scholar.id}`" />
                        <StatusBadge
                            :tone="scholar.claimState === 'claimed' ? 'success' : 'neutral'"
                            :icon="scholar.claimState === 'claimed' ? 'claim' : 'unclaimed'"
                            :label="scholar.claimState === 'claimed' ? '已认领' : '未认领'"
                        />
                    </div>
                    <h2 class="arc-scholar-name"><HighlightText :text="scholar.name" :terms="highlightTerms" /></h2>
                    <p class="arc-scholar-inst">
                        <Icon name="building" :size="16" />
                        <span>{{ institutionText(scholar.institutionNames) || '机构未详' }}</span>
                    </p>
                    <div class="arc-scholar-foot">
                        <span class="mono arc-scholar-id">#{{ scholar.id }}</span>
                        <span class="arc-card-arrow" aria-hidden="true"><Icon name="forward" :size="20" /></span>
                    </div>
                    <span class="arc-scholar-rule" aria-hidden="true" />
                </a>
            </div>
            <p v-if="truncated" class="arc-hint">
                <Icon name="info" :size="16" />
                仅显示前 {{ result.items.length }} 位，共 {{ result.total }} 位；请补充姓名关键词缩小范围。
            </p>
        </template>
    </div>
</template>