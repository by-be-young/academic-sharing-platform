<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import ApiFeedback from '@/components/ApiFeedback.vue'
import ApiPager from '@/components/ApiPager.vue'
import FacetChoices from '@/components/FacetChoices.vue'
import OutputList from '@/components/OutputList.vue'
import PageHeading from '@/components/PageHeading.vue'
import { outputTypes } from '@/api/contracts'
import { gateway } from '@/api/gateway'
import { institutionsIn, many, nextOutputPage, one, outputSelection } from '@/api/searchQuery'
import { useGatewayResource } from '@/composables/useGatewayResource'

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const yearFrom = ref('')
const yearTo = ref('')
const suggestionInput = ref('')
watch(() => one(route.query, 'q'), (value) => { keyword.value = value }, { immediate: true })
watch(() => one(route.query, 'yearFrom') || one(route.query, 'year'), (value) => {
    yearFrom.value = value
}, { immediate: true })
watch(() => one(route.query, 'yearTo') || one(route.query, 'year'), (value) => {
    yearTo.value = value
}, { immediate: true })
const selection = computed(() => outputSelection(route.query))
const { data: result, loading, error, reload } = useGatewayResource(() => {
    const selected = selection.value
    return selected.state === 'ready' ? (signal) => gateway.searchOutputs(selected.query, signal).then((r) => r.data) : null
})
const next = computed(() => result.value && nextOutputPage(result.value))
const suggestions = useGatewayResource(() => {
    const prefix = suggestionInput.value.trim()
    if (!prefix) return null
    return async (signal) => {
        await new Promise<void>((done) => setTimeout(done, 220))
        if (signal.aborted) return []
        return (await gateway.suggestSearch(prefix, signal)).data
    }
})
const activeSort = computed(() => {
    const raw = one(route.query, 'sort')
    return result.value?.effectiveSort ?? (['citations', 'recency'].includes(raw) ? raw : 'relevance')
})
const expiredCursor = computed(() => error.value?.status === 400 && Boolean(one(route.query, 'cursor')))
const typeSelection = computed(() => many(route.query, 'type'))
const typeCounts = computed(() => new Map(result.value?.facets.type.map((item) => [item.value, item.count])))
const known = ref({ field: [] as string[], institutionId: [] as string[], year: [] as string[] })
watch(result, (item) => {
    if (!item) return
    for (const name of ['field', 'institutionId', 'year'] as const) {
        known.value[name] = [...new Set([...known.value[name], ...item.facets[name].map((bucket) => bucket.value)])]
    }
})
function facetOptions(name: 'field' | 'institutionId') {
    const live = new Map(result.value?.facets[name].map((item) => [item.value, item.count]))
    const selected = name === 'institutionId' ? institutionsIn(route.query) : many(route.query, name)
    return [...new Set([...known.value[name], ...selected])].map((value) => ({
        value, label: value, count: live.get(value),
    }))
}
function changeFilters(values: LocationQueryRaw) {
    const { page, cursor, ...unchanged } = route.query
    void router.push({ query: { ...unchanged, ...values } })
}
function submitKeyword(value = keyword.value) {
    suggestionInput.value = ''
    keyword.value = value
    changeFilters({ q: value.trim() || undefined })
}
function updateSuggestions(event: Event) {
    if (!(event instanceof InputEvent) || !event.isComposing) {
        suggestionInput.value = (event.target as HTMLInputElement).value
    }
}
function toggleType(type: string) {
    const selected = typeSelection.value
    changeFilters({ type: selected.includes(type) ? selected.filter((value) => value !== type) : [...selected, type] })
}
function applyYears() {
    changeFilters({ year: undefined, yearFrom: yearFrom.value || undefined, yearTo: yearTo.value || undefined })
}
function goPage(page: { page?: string; cursor?: string }) {
    const query = { ...route.query, page: page.page, cursor: page.cursor }
    void router.push({ query })
}
function selectValue(event: Event) {
    return (event.target as HTMLSelectElement).value
}
function retrySearch() {
    if (expiredCursor.value) goPage({})
    else reload()
}
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="ARCHIVE / 01" en="RESEARCH ARCHIVE" title="成果档案"
            description="按关键词、类型、学科与机构检索公开成果。" />
        <form class="search-toolbar" @submit.prevent="submitKeyword()">
            <label class="sr-only" for="archive-query">检索关键词</label>
            <span class="search-symbol" aria-hidden="true">⌕</span>
            <input id="archive-query" v-model="keyword" type="search" placeholder="标题、作者、关键词"
                @input="updateSuggestions" @keydown.esc="suggestionInput = ''" />
            <ActionButton text="检索成果" size="sm" variant="signal" :rail="false" type="submit" />
        </form>
        <ul v-if="suggestions.data.value?.length" class="archive-suggestions" aria-label="搜索联想">
            <li v-for="item in suggestions.data.value" :key="item.entityType + item.entityId">
                <button type="button" class="text-button" @click="submitKeyword(item.text)">{{ item.text }}</button>
            </li>
        </ul>

        <div class="archive-layout">
            <aside class="filter-rail" aria-label="成果筛选">
                <div class="rail-heading">
                    <span class="eyebrow">成果类型</span>
                    <button class="text-button" type="button" @click="router.push({ query: {} })">重置</button>
                </div>
                <button class="category-item" :class="{ 'is-selected': !typeSelection.length }" type="button"
                    :aria-pressed="!typeSelection.length" @click="changeFilters({ type: undefined })">
                    <span><strong>全部类型</strong><small>ALL OUTPUTS</small></span>
                    <span v-if="result" class="mono">{{ result.total }}</span>
                </button>
                <button v-for="type in outputTypes" :key="type.value" class="category-item" type="button"
                    :class="{ 'is-selected': typeSelection.includes(type.value) }" :aria-pressed="typeSelection.includes(type.value)"
                    @click="toggleType(type.value)">
                    <span><strong>{{ type.label }}</strong><small>{{ type.en }}</small></span>
                    <span v-if="result" class="mono">{{ typeCounts.get(type.value) ?? 0 }}</span>
                </button>
                <FacetChoices label="学科领域" :values="many(route.query, 'field')" :options="facetOptions('field')"
                    @change="changeFilters({ field: $event })" />
                <FacetChoices label="机构" :values="institutionsIn(route.query)" :options="facetOptions('institutionId')"
                    @change="changeFilters({ inst: $event, institutionId: undefined })" />
                <form class="archive-years" @submit.prevent="applyYears">
                    <label for="archive-year-from">起始年份</label>
                    <input id="archive-year-from" v-model="yearFrom" type="number" min="1" max="9999" :list="known.year.length ? 'archive-years' : undefined" />
                    <label for="archive-year-to">结束年份</label>
                    <input id="archive-year-to" v-model="yearTo" type="number" min="1" max="9999" :list="known.year.length ? 'archive-years' : undefined" />
                    <datalist id="archive-years"><option v-for="year in known.year" :key="year" :value="year" /></datalist>
                    <ActionButton text="应用年份" size="xs" :rail="false" type="submit" />
                </form>
                <dl v-if="result?.facets.year.length" class="archive-year-facet">
                    <div v-for="bucket in result.facets.year" :key="bucket.value">
                        <dt>{{ bucket.value }}</dt><dd class="mono">{{ bucket.count }}</dd>
                    </div>
                </dl>
            </aside>

            <section class="results-panel" aria-label="检索结果">
                <div class="results-toolbar">
                    <span>检索结果 <strong v-if="result" class="mono">{{ result.total }}</strong></span>
                    <label class="sort-label">排序
                        <select :value="activeSort"
                            @change="changeFilters({ sort: selectValue($event) === 'relevance' ? undefined : selectValue($event) })">
                            <option value="relevance">相关性</option><option value="recency">发表时间</option>
                            <option value="citations">引用量</option>
                        </select>
                    </label>
                </div>
                <div v-if="selection.state === 'invalid'" class="empty-state" role="alert">
                    <h2>检索参数无效</h2><p>检查年份区间、查询条件和页码后重试。</p>
                    <ActionButton text="重置检索条件" size="sm" @click="router.push({ query: {} })" />
                </div>
                <div v-else-if="selection.state === 'idle'" class="empty-state">
                    <h2>你想探索什么？</h2><p>输入关键词，或选择成果类型和年份。</p>
                    <ActionButton text="浏览学术论文" size="sm" @click="changeFilters({ type: 'paper' })" />
                </div>
                <ApiFeedback v-else-if="loading || error" :loading="loading" :error="error"
                    :retry-label="expiredCursor ? '从第一页重新查询' : undefined" @retry="retrySearch" />
                <template v-else-if="result">
                    <p class="sr-only" aria-live="polite">共 {{ result.total }} 项成果</p>
                    <OutputList v-if="result.items.length" :items="result.items" :return-to="route.fullPath" />
                    <div v-else class="empty-state"><h2>没有匹配的成果</h2><p>调整关键词或放宽筛选条件。</p></div>
                    <ApiPager :previous="result.page !== null && result.page > 1" :next="Boolean(next)"
                        :label="result.page === null ? '继续浏览' : '第 ' + result.page + ' 页'"
                        @previous="goPage({ page: String((result.page ?? 2) - 1) })" @next="next && goPage(next)" />
                    <ActionButton v-if="result.page === null" text="回到第一页" size="xs" :rail="false" @click="goPage({})" />
                </template>
            </section>
        </div>
    </div>
</template>
