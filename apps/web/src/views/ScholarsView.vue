<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import ApiFeedback from '@/components/ApiFeedback.vue'
import ApiPager from '@/components/ApiPager.vue'
import FacetChoices from '@/components/FacetChoices.vue'
import PageHeading from '@/components/PageHeading.vue'
import { gateway } from '@/api/gateway'
import { institutionsIn, many, one, scholarSelection } from '@/api/searchQuery'
import { useGatewayResource } from '@/composables/useGatewayResource'

const route = useRoute()
const router = useRouter()
const keyword = ref('')
watch(() => one(route.query, 'q'), (q) => { keyword.value = q }, { immediate: true })
const selection = computed(() => scholarSelection(route.query))
const { data: result, loading, error, reload } = useGatewayResource(() => {
    const selected = selection.value
    return selected.state === 'ready' ? (signal) => gateway.searchScholars(selected.query, signal).then((r) => r.data) : null
})
const historyKeys = ref({ field: [] as string[], institutionId: [] as string[] })
watch(result, (item) => {
    for (const facet of item?.facets ?? []) {
        historyKeys.value[facet.name] = [...new Set([...historyKeys.value[facet.name], ...facet.buckets.map(({ key }) => key)])]
    }
})
function options(name: 'field' | 'institutionId') {
    const counts = new Map(result.value?.facets.find((facet) => facet.name === name)?.buckets.map((item) => [item.key, item.count]))
    const selected = name === 'institutionId' ? institutionsIn(route.query) : many(route.query, name)
    return [...new Set([...historyKeys.value[name], ...selected])].map((value) => ({
        value, label: value, count: counts.get(value),
    }))
}
function changeFilters(values: LocationQueryRaw) {
    void router.push({ query: { ...route.query, page: undefined, ...values } })
}
function sort(event: Event) {
    changeFilters({ sort: (event.target as HTMLSelectElement).value === 'name' ? 'name' : undefined })
}
const page = computed(() => result.value?.page ?? 1)
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="DIRECTORY / 02" en="SCHOLAR DIRECTORY" title="学者目录"
            description="按姓名查找学者，通过领域和机构缩小范围。" />
        <form class="search-toolbar" @submit.prevent="changeFilters({ q: keyword.trim() || undefined })">
            <label class="sr-only" for="scholar-query">学者姓名</label>
            <span class="search-symbol" aria-hidden="true">⌕</span>
            <input id="scholar-query" v-model="keyword" type="search" placeholder="输入学者姓名" />
            <ActionButton text="查找学者" size="sm" variant="signal" :rail="false" type="submit" />
        </form>
        <div class="archive-layout">
            <aside class="filter-rail" aria-label="学者筛选">
                <div class="rail-heading"><span class="eyebrow">检索条件</span>
                    <button class="text-button" type="button" @click="router.push({ query: {} })">重置</button></div>
                <FacetChoices label="学科领域" :values="many(route.query, 'field')" :options="options('field')"
                    @change="changeFilters({ field: $event })" />
                <FacetChoices label="机构" :values="institutionsIn(route.query)" :options="options('institutionId')"
                    @change="changeFilters({ inst: $event, institutionId: undefined })" />
            </aside>
            <section class="results-panel" aria-label="学者检索结果">
                <div class="results-toolbar">
                    <span>检索结果 <strong v-if="result" class="mono">{{ result.total }}</strong></span>
                    <label class="sort-label">排序<select :value="one(route.query, 'sort') || 'relevance'" @change="sort">
                        <option value="relevance">相关性</option><option value="name">姓名</option>
                    </select></label>
                </div>
                <div v-if="selection.state === 'invalid'" class="empty-state" role="alert"><h2>检索参数无效</h2></div>
                <div v-else-if="selection.state === 'idle'" class="empty-state"><h2>输入姓名开始查找</h2></div>
                <ApiFeedback v-else-if="loading || error" :loading="loading" :error="error"
                    missing-title="学者检索服务暂时不可用" @retry="reload" />
                <template v-else-if="result">
                    <div v-if="result.items.length" class="scholar-grid">
                        <RouterLink v-for="scholar in result.items" :key="scholar.id" :to="{ name: 'scholar-detail',
                            params: { id: scholar.id }, query: { from: route.fullPath } }" class="scholar-card">
                            <div class="record-meta"><span class="mono">#{{ scholar.id }}</span>
                                <span class="tag" :class="{ 'tag-success': scholar.claimState === 'claimed' }">
                                    {{ scholar.claimState === 'claimed' ? '已认领' : '未认领' }}</span></div>
                            <div class="scholar-card-title">
                                <span class="scholar-avatar mono" aria-hidden="true">{{ scholar.name.slice(0, 1) }}</span>
                                <div><h2>{{ scholar.name }}</h2>
                                    <p>{{ scholar.institutionNames.join('、') || '机构未提供' }}</p></div>
                                <span class="card-arrow" aria-hidden="true">↗</span>
                            </div>
                        </RouterLink>
                    </div>
                    <div v-else class="empty-state"><h2>没有匹配的学者</h2><p>调整姓名或放宽筛选条件。</p></div>
                    <ApiPager :previous="page > 1" :next="page * result.size < result.total" :label="'第 ' + page + ' 页'"
                        @previous="changeFilters({ page: String(page - 1) })" @next="changeFilters({ page: String(page + 1) })" />
                </template>
            </section>
        </div>
    </div>
</template>
