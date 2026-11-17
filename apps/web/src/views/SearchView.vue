<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import OutputList from '@/components/OutputList.vue'
import { outputs, fields, outputTypes, authorNames } from '@/data/demo'
const route = useRoute()
const router = useRouter()
const value = (key: string): string =>
    typeof route.query[key] === 'string' ? (route.query[key] as string) : ''
const query = ref(value('q'))
watch(
    () => route.query.q,
    () => {
        query.value = value('q')
    },
)
const hasConditions = computed(() =>
    Boolean(value('q').trim() || value('type') || value('field') || value('year')),
)
const filtered = computed(() => {
    const needle = value('q').trim().toLowerCase()
    const items = outputs.filter(
        (o) =>
            (!needle ||
                [o.title, o.englishTitle, authorNames(o.authors), ...o.keywords]
                    .join(' ')
                    .toLowerCase()
                    .includes(needle)) &&
            (!value('type') || o.type === value('type')) &&
            (!value('field') || o.field === value('field')) &&
            (!value('year') || String(o.year) === value('year')),
    )
    return items.sort((a, b) =>
        value('sort') === 'citations'
            ? b.citations - a.citations || a.id.localeCompare(b.id)
            : value('sort') === 'recency'
              ? b.date.localeCompare(a.date) || a.id.localeCompare(b.id)
              : a.id.localeCompare(b.id),
    )
})
const invalid = computed(() =>
    Boolean(
        (value('type') && !outputTypes.some((t) => t.value === value('type'))) ||
        (value('field') && !fields.some((f) => f.code === value('field'))) ||
        (value('year') && !['2023', '2024', '2025', '2026'].includes(value('year'))) ||
        (value('sort') && !['relevance', 'citations', 'recency'].includes(value('sort'))) ||
        (value('page') && !/^[1-9]\d*$/.test(value('page'))) ||
        ['q', 'type', 'field', 'year', 'sort', 'page'].some((k) => Array.isArray(route.query[k])),
    ),
)
const pageSize = 4
const pageCount = computed(() => Math.max(1, Math.ceil(filtered.value.length / pageSize)))
const page = computed(() => Math.min(pageCount.value, Math.max(1, Math.floor(Number(value('page')) || 1))))
const visible = computed(() => filtered.value.slice((page.value - 1) * pageSize, page.value * pageSize))
/** 筛选与页码均保存在 URL，浏览器前进/后退可还原界面；不模拟服务端评分。 */
function setFilter(key: string, next: string): void {
    const params = { ...route.query }
    delete params.page
    if (next) params[key] = next
    else delete params[key]
    router.push({ query: params })
}
function reset(): void {
    router.push({ path: '/search' })
}
function selectValue(event: Event): string {
    return (event.target as HTMLSelectElement).value
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="ARCHIVE / 01"
            en="RESEARCH ARCHIVE"
            title="成果档案"
            description="从一个问题开始，沿着研究的脉络发现更多。"
        />
        <form class="search-toolbar" @submit.prevent="setFilter('q', query.trim())">
            <label class="sr-only" for="archive-query">检索关键词</label
            ><span class="search-symbol" aria-hidden="true">⌕</span
            ><input
                id="archive-query"
                v-model="query"
                type="search"
                placeholder="标题、作者、关键词"
            /><ActionButton text="检索成果" size="sm" variant="signal" :rail="false" type="submit" />
        </form>
        <div class="archive-layout">
            <aside class="filter-rail" aria-label="成果筛选">
                <div class="rail-heading">
                    <span class="eyebrow">FILTER BY TYPE</span
                    ><button class="text-button" type="button" @click="reset">重置</button>
                </div>
                <button
                    class="category-item"
                    :class="{ 'is-selected': !value('type') }"
                    type="button"
                    :aria-pressed="!value('type')"
                    @click="setFilter('type', '')"
                >
                    <span><strong>全部类型</strong><small>ALL OUTPUTS</small></span
                    ><span class="mono">{{ filtered.length }}</span>
                </button>
                <button
                    v-for="type in outputTypes"
                    :key="type.value"
                    class="category-item"
                    :class="{ 'is-selected': value('type') === type.value }"
                    :aria-pressed="value('type') === type.value"
                    type="button"
                    @click="setFilter('type', type.value)"
                >
                    <span
                        ><strong>{{ type.label }}</strong
                        ><small>{{ type.en }}</small></span
                    ><span class="mono">{{ filtered.filter((o) => o.type === type.value).length }}</span>
                </button>
                <div class="rail-fields">
                    <label for="field-filter">学科方向</label
                    ><select
                        id="field-filter"
                        :value="value('field')"
                        @change="setFilter('field', selectValue($event))"
                    >
                        <option value="">全部学科</option>
                        <option v-for="field in fields" :key="field.code" :value="field.code">
                            {{ field.name }}
                        </option></select
                    ><label for="year-filter">发表年份</label
                    ><select
                        id="year-filter"
                        :value="value('year')"
                        @change="setFilter('year', selectValue($event))"
                    >
                        <option value="">全部年份</option>
                        <option v-for="year in [2026, 2025, 2024, 2023]" :key="year" :value="year">
                            {{ year }} 年
                        </option>
                    </select>
                </div>
                <div class="rail-note">
                    <span class="eyebrow">ABOUT THIS ARCHIVE</span>
                    <p>样例展示论文、专利、项目与获奖。引用数量仅用于界面演示。</p>
                </div>
            </aside>
            <section class="results-panel" aria-label="检索结果">
                <div class="results-toolbar">
                    <span
                        >检索结果
                        <strong class="mono">{{
                            hasConditions ? String(filtered.length).padStart(2, '0') : '—'
                        }}</strong></span
                    ><label class="sort-label"
                        >排序<select
                            :value="value('sort') || 'relevance'"
                            @change="setFilter('sort', selectValue($event))"
                        >
                            <option value="relevance">相关性</option>
                            <option value="recency">发表时间</option>
                            <option value="citations">引用量</option>
                        </select></label
                    >
                </div>
                <div v-if="invalid" class="empty-state" role="alert">
                    <h2>检索参数无效</h2>
                    <p>链接包含不支持的筛选值或页码。请修改筛选条件，或重置后继续检索。</p>
                    <ActionButton text="重置检索条件" size="sm" @click="reset" />
                </div>
                <div v-else-if="!hasConditions" class="empty-state">
                    <span class="empty-symbol" aria-hidden="true">⌕</span
                    ><span class="eyebrow">START YOUR DISCOVERY</span>
                    <h2>你想探索什么？</h2>
                    <p>输入关键词，或选择一个成果类型、学科方向与年份。</p>
                    <ActionButton text="浏览学术论文" size="sm" @click="setFilter('type', 'paper')" />
                </div>
                <template v-else
                    ><p class="results-announcement sr-only" aria-live="polite">
                        共 {{ filtered.length }} 项结果，第 {{ page }} 页
                    </p>
                    <OutputList v-if="visible.length" :items="visible" />
                    <div v-else class="empty-state">
                        <span class="empty-symbol" aria-hidden="true">∅</span>
                        <h2>没有找到匹配的成果</h2>
                        <p>试试更短的关键词，或调整筛选条件。</p>
                        <ActionButton text="清空筛选" size="sm" @click="reset" />
                    </div>
                    <div v-if="filtered.length" class="pagination">
                        <span class="muted"
                            >样例 {{ (page - 1) * pageSize + 1 }}–{{
                                Math.min(page * pageSize, filtered.length)
                            }}
                            / {{ filtered.length }}</span
                        >
                        <nav aria-label="结果分页">
                            <button
                                :disabled="page === 1"
                                type="button"
                                aria-label="上一页"
                                @click="router.push({ query: { ...route.query, page: String(page - 1) } })"
                            >
                                ←</button
                            ><button
                                v-for="n in pageCount"
                                :key="n"
                                type="button"
                                :aria-label="`第 ${n} 页`"
                                :aria-current="page === n ? 'page' : undefined"
                                :class="{ 'is-current': page === n }"
                                @click="router.push({ query: { ...route.query, page: String(n) } })"
                            >
                                {{ String(n).padStart(2, '0') }}</button
                            ><button
                                :disabled="page === pageCount"
                                type="button"
                                aria-label="下一页"
                                @click="router.push({ query: { ...route.query, page: String(page + 1) } })"
                            >
                                →
                            </button>
                        </nav>
                    </div></template
                >
            </section>
        </div>
    </div>
</template>
