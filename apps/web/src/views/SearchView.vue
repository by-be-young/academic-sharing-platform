<!--
  成果检索页（docs/05-构件设计/ui/pages/01-成果检索页.md）

  结构（视觉规范 v2.0）：顶栏 64px → 280px 分类侧栏 + 工具栏（chip 下拉 + 排序 + 视图切换）
        → 结果区（默认卡片网格，可切列表行）→ 胶囊编号分页。
  状态：未就绪 / 加载中 / 空 / 失败（含 traceId）；失败不渲染为空列表。

  ⚠️ 数据来源：`@/data/search` 的静态样例（带「［样例］」前缀），
     契约 `contracts/openapi/search.openapi.json` 尚未合入本分支，接入时替换 loadOutputs 实现即可。
-->
<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import ResultCard from '@/components/ResultCard.vue'
import ResultRow from '@/components/ResultRow.vue'
import TopBarV2 from '@/components/TopBarV2.vue'
import {
    buildNameIndex,
    SAMPLE_FACETS,
    SAMPLE_ITEMS,
    TYPE_GLYPH,
    TYPE_LABEL,
    type OutputItem,
    type OutputType,
    type SearchResponse,
    type SortMode,
    type ViewMode,
} from '@/data/search'

type PageState = 'idle' | 'loading' | 'ready' | 'empty' | 'error'

const route = useRoute()
const router = useRouter()

const TYPE_ORDER: OutputType[] = ['paper', 'patent', 'project', 'award']
const SORT_OPTIONS: Array<{ value: SortMode; label: string }> = [
    { value: 'relevance', label: '相关性（默认）' },
    { value: 'citations', label: '引用量' },
    { value: 'recency', label: '发表时间' },
]

/** 各分面 chip 弹层开关（同一时刻只开一个） */
const openChip = ref<'' | 'field' | 'year' | 'inst'>('')

/** 服务端回执的实际生效排序（契约 SearchResult.effectiveSort 必填）：非法 sort 回退后以此为准 */
const effectiveSort = ref<SortMode>('relevance')

const state = ref<PageState>('idle')
const traceId = ref('')
const keywordInput = ref('')

/** 当前结果 */
const items = ref<OutputItem[]>([])
const total = ref(0)

/** —— URL 参数读取（筛选/排序/分页/视图全部同步 URL，可分享可回退） —— */
function readCsv(key: string): string[] {
    const raw = route.query[key]
    if (typeof raw !== 'string' || raw === '') return []
    return raw.split(',').filter((v) => v !== '')
}

const q = computed(() => (typeof route.query.q === 'string' ? route.query.q : ''))
const typeFilter = computed<string[]>(() => readCsv('type'))
const fieldFilter = computed<string[]>(() => readCsv('field'))
const instFilter = computed<string[]>(() => readCsv('inst'))
const yearFrom = computed(() => (typeof route.query.yearFrom === 'string' ? Number(route.query.yearFrom) : null))
const yearTo = computed(() => (typeof route.query.yearTo === 'string' ? Number(route.query.yearTo) : null))
const onlyUnread = computed(() => route.query.unread === '1')
const sort = computed<SortMode>(() => {
    const raw = route.query.sort
    return raw === 'citations' || raw === 'recency' ? raw : 'relevance'
})
const page = computed(() => {
    const raw = typeof route.query.page === 'string' ? Number(route.query.page) : 1
    return Number.isFinite(raw) && raw >= 1 ? Math.floor(raw) : 1
})
const size = computed(() => {
    const raw = typeof route.query.size === 'string' ? Number(route.query.size) : 12
    // 契约：size 上限 100，超限截断
    return Number.isFinite(raw) && raw >= 1 ? Math.min(Math.floor(raw), 100) : 12
})
const view = computed<ViewMode>(() => (route.query.view === 'list' ? 'list' : 'grid'))

/** 是否有任何检索条件（无条件下不发请求，对齐 SPEC-SRCH-002 §2.3「空查询返回 400」） */
const hasCondition = computed(
    () =>
        q.value !== '' ||
        typeFilter.value.length > 0 ||
        fieldFilter.value.length > 0 ||
        instFilter.value.length > 0 ||
        yearFrom.value !== null ||
        yearTo.value !== null ||
        onlyUnread.value,
)

/** 写 URL：默认值不写入，保持链接干净 */
function pushQuery(patch: Record<string, string | null>, resetPage = true): void {
    const next: Record<string, string> = {}
    for (const [key, value] of Object.entries(route.query)) {
        if (typeof value === 'string') next[key] = value
    }
    for (const [key, value] of Object.entries(patch)) {
        if (value === null || value === '') delete next[key]
        else next[key] = value
    }
    if (resetPage) delete next.page
    void router.push({ path: '/search', query: next })
}

/**
 * 选择单个分面值（一期单选）。
 *
 * 契约现状：对接记录 §4 明确「多选筛选的参数编码、同组 OR / 跨组 AND 仍需明确；
 * 当前单值参数不能假装支持多选」。因此一期**一律单值**，再次点击同一值即取消。
 * 参数编码确认后，只需把本函数改为序列化数组 + 后端解析，页面结构无需返工。
 */
function selectSingle(key: 'type' | 'field' | 'inst', value: string): void {
    const current = readCsv(key)
    const next = current.includes(value) ? [] : [value]
    pushQuery({ [key]: next.length > 0 ? next[0] : null })
}

/** —— 数据加载：契约接入后替换本函数即可 —— */
function loadOutputs(): SearchResponse | never {
    // 调试开关：?state=empty|fail 用于验收四种状态（正式接入后移除）
    const forced = route.query.state
    if (forced === 'fail') {
        const error = new Error('ES 不可用（样例）')
        Object.assign(error, { traceId: 'trace-sample-fail-0001' })
        throw error
    }
    if (forced === 'empty') {
        return {
            code: 0,
            message: 'ok',
            traceId: 'trace-sample-empty-0001',
            data: {
                items: [],
                pagination: { total: 0, page: 1, size: size.value, nextCursor: null },
                facets: SAMPLE_FACETS,
                effectiveSort: sort.value,
            },
        }
    }

    const filtered = SAMPLE_ITEMS.filter((item) => {
        if (q.value !== '') {
            const haystack = `${item.title}${item.authors.map((a) => a.name).join('')}${item.fields.map((f) => f.name).join('')}`
            if (!haystack.includes(q.value)) return false
        }
        // TODO(API-01)：契约 Output 无 isUnread，"仅显示未查看"暂无数据支撑，条件置为不生效
        // 契约 Output 无 isUnread：该条件暂不生效（见下方复选框 disabled）
        if (typeFilter.value.length > 0 && !typeFilter.value.includes(item.type)) return false
        if (fieldFilter.value.length > 0 && !item.fields.some((f) => fieldFilter.value.includes(f.id))) return false
        if (instFilter.value.length > 0) {
            // 契约中机构挂在作者下，不在成果顶层
            const instIds = item.authors.flatMap((a) => a.institutions.map((i) => i.id))
            if (!instIds.some((id) => instFilter.value.includes(id))) return false
        }
        if (yearFrom.value !== null && (item.year === null || item.year < yearFrom.value)) return false
        if (yearTo.value !== null && (item.year === null || item.year > yearTo.value)) return false
        return true
    })

    const sorted = [...filtered].sort((a, b) => {
        // 排序键后追加唯一键作 tie-breaker，保证跨页稳定（SPEC-SRCH-002 §2.2 D）
        if (sort.value === 'citations') {
            return (b.citationCount ?? 0) - (a.citationCount ?? 0) || a.id.localeCompare(b.id)
        }
        if (sort.value === 'recency') {
            return (b.year ?? 0) - (a.year ?? 0) || a.id.localeCompare(b.id)
        }
        return a.id.localeCompare(b.id)
    })

    const start = (page.value - 1) * size.value
    return {
        code: 0,
        message: 'ok',
        traceId: 'trace-sample-0001',
        data: {
            items: sorted.slice(start, start + size.value),
            pagination: { total: sorted.length, page: page.value, size: size.value, nextCursor: null },
            facets: SAMPLE_FACETS,
                effectiveSort: sort.value,
        },
    }
}

let loadTimer: ReturnType<typeof setTimeout> | null = null

function runQuery(): void {
    if (!hasCondition.value) {
        state.value = 'idle'
        items.value = []
        total.value = 0
        return
    }
    state.value = 'loading'
    if (loadTimer !== null) clearTimeout(loadTimer)
    // 样例数据无网络延迟，用 200ms 模拟以验收加载态（接入真实接口后删除）
    loadTimer = setTimeout(() => {
        try {
            const res = loadOutputs()
            items.value = res.data.items
            total.value = res.data.pagination.total
            traceId.value = res.traceId
            effectiveSort.value = res.data.effectiveSort
            state.value = res.data.items.length === 0 ? 'empty' : 'ready'
        } catch (error) {
            const trace = (error as { traceId?: string }).traceId ?? 'trace-unknown'
            traceId.value = trace
            items.value = []
            total.value = 0
            state.value = 'error'
        }
    }, 200)
}

/** 条件或查询参数变化即重新检索（筛选/排序变化时 URL 侧已重置 page） */
watch(() => [route.query], runQuery, { deep: true })
onMounted(() => {
    keywordInput.value = q.value
    runQuery()
})

function submitKeyword(): void {
    pushQuery({ q: keywordInput.value.trim() === '' ? null : keywordInput.value.trim() })
}

/* —— 分面计数与分页计算 —— */
/** 分面 bucket → 类型计数（契约 facets.type 为 {value,count} 数组） */
const typeCounts = computed<Record<OutputType, number>>(() => {
    const out: Record<OutputType, number> = { paper: 0, patent: 0, project: 0, award: 0 }
    for (const bucket of SAMPLE_FACETS.type) {
        const key = bucket.value
        if (key === 'paper' || key === 'patent' || key === 'project' || key === 'award') out[key] = bucket.count
    }
    return out
})

/** 不透明 ID → 显示名（补偿 FacetBucket 无 name，TODO-API-01） */
const nameIndex = computed(() => buildNameIndex(SAMPLE_ITEMS))
function nameOf(id: string): string {
    return nameIndex.value.get(id) ?? id
}

const pageCount = computed(() => Math.max(1, Math.ceil(total.value / size.value)))

const pageList = computed<number[]>(() => {
    const totalPages = pageCount.value
    const current = Math.min(page.value, totalPages)
    const span = 2
    const start = Math.max(1, current - span)
    const end = Math.min(totalPages, current + span)
    const list: number[] = []
    for (let i = start; i <= end; i += 1) list.push(i)
    return list
})

/** 卡片编号：跨页连续（D8） */
const globalIndexBase = computed(() => (page.value - 1) * size.value)

function openOutput(id: string): void {
    void router.push(`/outputs/${id}`)
}

function resetAll(): void {
    keywordInput.value = ''
    void router.push({ path: '/search' })
}
</script>

<template>
    <div class="page">
        <TopBarV2 v-model:keyword="keywordInput" latin="// ARCHIVE / SEARCH" zh="成果检索" :stat-value="`${total}`"
            stat-label="条命中" @submit="submitKeyword" />

        <div class="shell">
            <!-- ① 分类侧栏 280px -->
            <aside class="rail" aria-label="成果类型">
                <div class="rail-head">
                    <span class="lat">CATEGORY</span>
                    <span class="cn">分类</span>
                </div>

                <button class="cat" :aria-current="typeFilter.length === 0" @click="pushQuery({ type: null })">
                    <span class="glyph">全</span>
                    <span class="meta"><span class="t">全部</span><span class="c">{{ typeCounts.paper + typeCounts.patent +
                            typeCounts.project + typeCounts.award }} 条</span></span>
                </button>

                <button v-for="t in TYPE_ORDER" :key="t" class="cat" :aria-current="typeFilter.includes(t)"
                    @click="selectSingle('type', t)">
                    <span class="glyph">{{ TYPE_GLYPH[t] }}</span>
                    <span class="meta"><span class="t">{{ TYPE_LABEL[t] }}</span><span class="c">{{ typeCounts[t] }}
                            条</span></span>
                </button>

                <label class="rail-foot" title="TODO(API-01)：契约 Output 无 isUnread 字段，暂不可用">
                    <input type="checkbox" :checked="onlyUnread" disabled @change="pushQuery({ unread: onlyUnread ? null : '1' })" />
                    仅显示未查看（待接口）
                </label>
            </aside>

            <main class="content">
                <!-- ② 工具栏 -->
                <div class="toolbar">
                    <div class="chips">
                        <div class="chip-wrap">
                            <button class="chip" :aria-expanded="openChip === 'field'"
                                @click="openChip = openChip === 'field' ? '' : 'field'">
                                学科 <span aria-hidden="true">▾</span>
                            </button>
                            <div v-if="openChip === 'field'" class="panel">
                                <label v-for="f in SAMPLE_FACETS.field" :key="f.value" class="opt">
                                    <input type="checkbox" :checked="fieldFilter.includes(f.value)"
                                        @change="selectSingle('field', f.value)" />
                                    {{ nameOf(f.value) }} <b>{{ f.count }}</b>
                                </label>
                            </div>
                        </div>

                        <div class="chip-wrap">
                            <button class="chip" :aria-expanded="openChip === 'year'"
                                @click="openChip = openChip === 'year' ? '' : 'year'">
                                年份 <span aria-hidden="true">▾</span>
                            </button>
                            <div v-if="openChip === 'year'" class="panel">
                                <div class="year-row">
                                    <input type="number" placeholder="起始" :value="yearFrom ?? ''"
                                        @change="pushQuery({ yearFrom: ($event.target as HTMLInputElement).value || null })" />
                                    <span>—</span>
                                    <input type="number" placeholder="结束" :value="yearTo ?? ''"
                                        @change="pushQuery({ yearTo: ($event.target as HTMLInputElement).value || null })" />
                                </div>
                                <!-- 年份直方图放在弹层内（D7） -->
                                <div class="hist">
                                    <span v-for="y in SAMPLE_FACETS.year" :key="y.value" class="hist-col"
                                        :style="{ height: `${Math.min(100, y.count * 18)}%` }" :title="`${y.value}：${y.count} 条`"></span>
                                </div>
                            </div>
                        </div>

                        <div class="chip-wrap">
                            <button class="chip" :aria-expanded="openChip === 'inst'"
                                @click="openChip = openChip === 'inst' ? '' : 'inst'">
                                机构 <span aria-hidden="true">▾</span>
                            </button>
                            <div v-if="openChip === 'inst'" class="panel">
                                <label v-for="i in SAMPLE_FACETS.institution" :key="i.value" class="opt">
                                    <input type="checkbox" :checked="instFilter.includes(i.value)"
                                        @change="selectSingle('inst', i.value)" />
                                    {{ nameOf(i.value) }} <b>{{ i.count }}</b>
                                </label>
                            </div>
                        </div>
                    </div>

                    <span class="spacer"></span>

                    <label class="sort">
                        <span class="lat">SORT /</span>
                        <select :value="sort" @change="pushQuery({ sort: ($event.target as HTMLSelectElement).value })">
                            <option v-for="o in SORT_OPTIONS" :key="o.value" :value="o.value">{{ o.label }}</option>
                        </select>
                    </label>

                    <span v-if="effectiveSort !== sort" class="eff" title="服务端回执的实际排序">
                        实际生效：{{ effectiveSort }}
                    </span>

                    <div class="view-toggle" role="group" aria-label="视图切换">
                        <button class="iconbtn" :aria-pressed="view === 'grid'" title="网格视图"
                            @click="pushQuery({ view: null }, false)">▦</button>
                        <button class="iconbtn" :aria-pressed="view === 'list'" title="列表视图"
                            @click="pushQuery({ view: 'list' }, false)">☰</button>
                    </div>
                </div>

                <!-- ③ 结果区：四种状态 -->
                <div v-if="state === 'idle'" class="state-block">
                    <p class="state-title">输入关键词或选择分类开始检索</p>
                    <p class="state-hint">支持按学科、年份、机构筛选；结果可分享（条件写入 URL）。</p>
                </div>

                <div v-else-if="state === 'loading'" class="state-block" aria-busy="true">
                    <!-- 加载：方块沿轨道位移 + 黄段填充（v2.0 §10，无旋转 spinner） -->
                    <div class="loader"><span class="loader-track"><i></i></span><span class="loader-text">加载中</span></div>
                    <div class="skeleton-grid" aria-hidden="true">
                        <span v-for="n in 4" :key="n" class="skeleton"></span>
                    </div>
                </div>

                <div v-else-if="state === 'empty'" class="state-block">
                    <p class="state-title">没有找到符合条件的成果</p>
                    <p class="state-hint">当前条件：{{ typeFilter.length ? typeFilter.map((t) => TYPE_LABEL[t as OutputType]).join('、') : '全部类型' }}<template v-if="q"> · 关键词「{{ q }}」</template></p>
                    <button class="btn-ghost" @click="resetAll">清空筛选</button>
                </div>

                <div v-else-if="state === 'error'" class="state-block error">
                    <p class="state-title"><span class="dot"></span>检索服务暂时不可用，请稍后重试</p>
                    <p class="state-hint">错误追踪 ID：<code>{{ traceId }}</code></p>
                    <button class="btn-ghost" @click="runQuery">重试</button>
                </div>

                <template v-else>
                    <p class="result-count">共 <b>{{ total }}</b> 条结果</p>

                    <div v-if="view === 'grid'" class="cards">
                        <ResultCard v-for="(item, i) in items" :key="item.id" :item="item"
                            :index="globalIndexBase + i" @open="openOutput" />
                    </div>

                    <div v-else class="rows">
                        <ResultRow v-for="(item, i) in items" :key="item.id" :item="item" :index="globalIndexBase + i"
                            @open="openOutput" />
                    </div>

                    <!-- ④ 分页器：胶囊编号式 -->
                    <nav v-if="pageCount > 1" class="pager" aria-label="分页">
                        <button class="pill" :disabled="page <= 1" @click="pushQuery({ page: String(page - 1) }, false)">
                            上一页
                        </button>
                        <button v-for="p in pageList" :key="p" class="pill" :aria-current="p === page"
                            @click="pushQuery({ page: p === 1 ? null : String(p) }, false)">
                            {{ String(p).padStart(2, '0') }}
                        </button>
                        <button class="pill" :disabled="page >= pageCount"
                            @click="pushQuery({ page: String(page + 1) }, false)">
                            下一页
                        </button>
                    </nav>
                </template>
            </main>
        </div>
    </div>
</template>

<style scoped>
.page {
    min-height: 100vh;
    background-color: var(--asp-paper);
    background-image: var(--asp-grid), var(--asp-contour-a);
}

.shell {
    display: grid;
    grid-template-columns: var(--asp-rail-w) 1fr;
    max-width: var(--asp-container);
    margin: 0 auto;
    padding: 0 var(--asp-container-pad) 96px;
}

/* —— ① 分类侧栏 —— */
.rail {
    padding: 28px 0 0;
    border-right: 1px solid var(--asp-line);
}

.rail-head {
    display: flex;
    align-items: baseline;
    gap: 8px;
    padding-right: 24px;
    margin-bottom: 16px;
}

.rail-head .lat {
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-meta);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.rail-head .cn {
    font-size: 15px;
    font-weight: 700;
}

.cat {
    display: flex;
    align-items: center;
    gap: 12px;
    width: 100%;
    padding: 12px 12px 12px 0;
    background: transparent;
    border: 0;
    border-left: 3px solid transparent;
    cursor: pointer;
    text-align: left;
    font: inherit;
    color: var(--asp-ink);
}

/* 选中：黑底白字 + 左 3px 黄条（整块反相，C1 裁决） */
.cat[aria-current='true'] {
    background: var(--asp-ink);
    color: var(--asp-panel);
    border-left-color: var(--asp-signal);
    box-shadow: inset 0 0 0 1px var(--asp-panel);
}

.cat:hover:not([aria-current='true']) {
    background: var(--asp-sunken);
}

.cat:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: -2px;
}

.glyph {
    display: grid;
    place-items: center;
    width: 32px;
    height: 32px;
    margin-left: 12px;
    background: var(--asp-sunken);
    font-family: var(--asp-font-mono);
    font-size: 12px;
}

.cat[aria-current='true'] .glyph {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
}

.meta {
    display: flex;
    flex-direction: column;
}

.meta .t {
    font-size: 15px;
    font-weight: 700;
}

.meta .c {
    font-family: var(--asp-font-mono);
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
    font-variant-numeric: tabular-nums;
}

.cat[aria-current='true'] .meta .c {
    /* 反相块内次要文字用继承色的透明度：暗色主题下反相块是浅底，硬编码浅色会不可见 */
    color: inherit;
    opacity: 0.62;
}

.rail-foot {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 16px;
    padding-right: 24px;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
    cursor: pointer;
}

/* —— ② 工具栏 —— */
.content {
    padding: 28px 0 0 32px;
    min-width: 0;
}

.toolbar {
    display: flex;
    align-items: center;
    gap: 12px;
    padding-bottom: 16px;
    border-bottom: 1px solid var(--asp-line-strong);
}

.chips {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
}

.chip-wrap {
    position: relative;
}

/* chip 下拉：胶囊（v2.0 §7.5） */
.chip {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    height: var(--asp-btn-height);
    padding: 0 16px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    border-radius: var(--asp-radius-pill);
    font: inherit;
    font-size: 14px;
    cursor: pointer;
    color: var(--asp-ink);
}

.chip:hover {
    background: var(--asp-sunken);
}

.chip:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: -2px;
}

.panel {
    position: absolute;
    top: calc(100% + 6px);
    left: 0;
    z-index: 15;
    min-width: 220px;
    padding: 10px;
    background: var(--asp-overlay);
    border: 1px solid var(--asp-line-strong);
    border-radius: 0;
}

.opt {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 6px 4px;
    font-size: 13px;
    cursor: pointer;
}

.opt b {
    margin-left: auto;
    font-family: var(--asp-font-mono);
    color: var(--asp-ink-muted);
    font-variant-numeric: tabular-nums;
}

.year-row {
    display: flex;
    align-items: center;
    gap: 6px;
}

.year-row input {
    width: 78px;
    height: 32px;
    padding: 0 8px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    border-radius: 0;
    font: inherit;
    font-size: 13px;
    color: var(--asp-ink);
}

.hist {
    display: flex;
    align-items: flex-end;
    gap: 6px;
    height: 56px;
    margin-top: 10px;
    padding-top: 6px;
    border-top: 1px dashed var(--asp-line);
}

.hist-col {
    flex: 1;
    min-height: 4px;
    background: var(--asp-signal);
}

.spacer {
    flex: 1;
}

.sort {
    display: flex;
    align-items: center;
    gap: 6px;
    white-space: nowrap;
}

.sort .lat {
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-meta);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.sort select {
    height: 36px;
    padding: 0 10px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    border-radius: var(--asp-radius-pill);
    font: inherit;
    font-size: 13px;
    color: var(--asp-ink);
    cursor: pointer;
}

.view-toggle {
    display: flex;
    gap: 4px;
}

.iconbtn {
    display: grid;
    place-items: center;
    width: var(--asp-icon-btn);
    height: var(--asp-icon-btn);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    border-radius: var(--asp-radius-circle);
    font-size: 13px;
    cursor: pointer;
    color: var(--asp-ink);
}

.iconbtn[aria-pressed='true'] {
    background: var(--asp-ink);
    color: var(--asp-panel);
}

.iconbtn:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: -2px;
}

/* 回执排序提示：与请求值不一致时显示（契约 effectiveSort） */
.eff {
    font-family: var(--asp-font-mono);
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
    white-space: nowrap;
}

/* —— ③ 结果区 —— */
.result-count {
    margin: 16px 0 12px;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.result-count b {
    font-family: var(--asp-font-mono);
    font-size: 15px;
    color: var(--asp-ink);
    font-variant-numeric: tabular-nums;
}

.cards {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: var(--asp-grid-col-gap);
}

.rows {
    border-top: 1px solid var(--asp-line-strong);
}

.state-block {
    padding: 64px 0;
    text-align: center;
}

.state-title {
    margin: 0 0 8px;
    font-size: 15px;
    font-weight: 700;
}

.state-hint {
    margin: 0 0 16px;
    font-size: 13px;
    color: var(--asp-ink-muted);
}

.state-block.error .state-title {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    border-left: 3px solid var(--asp-danger);
    padding-left: 10px;
}

.dot {
    width: 8px;
    height: 8px;
    border-radius: var(--asp-radius-circle);
    background: var(--asp-danger);
}

.btn-ghost {
    height: var(--asp-btn-height);
    padding: 0 20px;
    background: transparent;
    border: 1px solid var(--asp-line-strong);
    border-radius: var(--asp-radius-pill);
    color: var(--asp-ink-muted);
    font: inherit;
    font-size: 14px;
    cursor: pointer;
}

.btn-ghost:hover {
    background: var(--asp-panel);
    color: var(--asp-ink);
}

/* 加载：方块轨道 + 黄段（无旋转） */
.loader {
    display: flex;
    align-items: center;
    justify-content: center;
    gap: 10px;
    margin-bottom: 24px;
}

.loader-track {
    position: relative;
    width: 160px;
    height: 4px;
    background: var(--asp-signal-wash);
    overflow: hidden;
}

.loader-track i {
    position: absolute;
    top: -4px;
    left: 0;
    width: 24px;
    height: 12px;
    background: var(--asp-signal);
    animation: track-move 1.2s linear infinite;
}

@keyframes track-move {
    from {
        transform: translateX(-24px);
    }

    to {
        transform: translateX(160px);
    }
}

.loader-text {
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-meta);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.skeleton-grid {
    display: grid;
    grid-template-columns: repeat(4, 1fr);
    gap: var(--asp-grid-col-gap);
}

.skeleton {
    display: block;
    height: 220px;
    background-color: var(--asp-sunken);
    background-image: var(--asp-scanline);
    border: 1px solid var(--asp-line);
    border-radius: 0;
}

/* —— ④ 分页器：胶囊编号式 —— */
.pager {
    display: flex;
    justify-content: flex-end;
    gap: 6px;
    margin-top: 24px;
}

.pill {
    min-width: 40px;
    height: 36px;
    padding: 0 12px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    border-radius: var(--asp-radius-pill);
    font-family: var(--asp-font-mono);
    font-size: 13px;
    font-variant-numeric: tabular-nums;
    color: var(--asp-ink);
    cursor: pointer;
}

.pill[aria-current='true'] {
    background: var(--asp-signal);
    border-color: var(--asp-signal);
    color: var(--asp-signal-ink);
    font-weight: 700;
}

.pill:disabled {
    opacity: 0.4;
    cursor: not-allowed;
}

.pill:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: -2px;
}

/* 响应式：4 → 3 → 2 → 1 列（v2.0 §4.4） */
@media (max-width: 1200px) {
    .cards,
    .skeleton-grid {
        grid-template-columns: repeat(3, 1fr);
    }
}

@media (max-width: 900px) {
    .shell {
        grid-template-columns: 1fr;
    }

    .rail {
        border-right: 0;
        border-bottom: 1px solid var(--asp-line);
    }

    .content {
        padding-left: 0;
    }

    .cards,
    .skeleton-grid {
        grid-template-columns: repeat(2, 1fr);
    }
}

@media (max-width: 600px) {

    .cards,
    .skeleton-grid {
        grid-template-columns: 1fr;
    }
}

@media (prefers-reduced-motion: reduce) {
    .loader-track i {
        animation: none;
    }
}
</style>
