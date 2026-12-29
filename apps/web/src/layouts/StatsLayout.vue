<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, provide, reactive, ref, watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import { api } from '@/api/client'
import { BROWSE_SORT, BROWSE_YEAR_FROM } from '@/api/browse'
import type { ScholarCard } from '@/api/contract'
import { fieldLabel, formatCount, typeLabel } from '@/api/format'
import { statistics } from '@/api/statistics'
import Breadcrumb from '@/components/Breadcrumb.vue'
import Chip from '@/components/Chip.vue'
import Drawer from '@/components/Drawer.vue'
import Icon from '@/components/Icon.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import SubNav from '@/components/SubNav.vue'
import type { SubNavItem } from '@/components/ui-types'

import {
    formOf,
    parseStatsQuery,
    STATS_ADVANCED_KEY,
    STATS_SCHOLAR_NAME_KEY,
    STATS_SCOPE_KEY,
    statsKey,
    toStatsQuery,
    type StatsFilterSection,
    type StatsForm,
    type StatsState,
} from '@/composables/useStatsScope'

/**
 * 统计域外壳（P3，P8 补默认范围，P15 可视化筛选）：
 * 面包屑 + 四个子页切换 + 范围条 + 筛选抽屉。
 * 首次进入未带学科时读取线上检索分面，默认选中首个学科并写回地址栏；
 * 网络子页未带学者时从最近线上成果作者选出示例学者，四个子页共用同一范围。
 * 筛选抽屉用趋势年份柱、机构名称榜与学者姓名搜索替代记忆式 ID 输入，手动 ID 收在折叠兜底区。
 */
const route = useRoute()
const router = useRouter()

const FALLBACK_FIELD = 'OA-SOC'
type FilterSection = StatsFilterSection
type YearPreset = 'all' | 'recent3' | 'recent5'

interface FieldOption {
    value: string
    label: string
    count?: number
}
interface YearOption {
    year: number
    count: number | null
}
interface InstitutionOption {
    id: string
    name: string
    count: number | null
}
interface ScholarOption {
    id: string
    name: string
    institutionNames: string[]
}

const applied = ref<StatsState>(parseStatsQuery(route.query))
const tick = ref(0)
const form = reactive<StatsForm>(formOf(applied.value))
const error = ref('')
const drawerOpen = ref(false)
const filterSection = ref<FilterSection>('field')
const booting = ref(!applied.value.field || (route.name === 'stats-network' && !applied.value.scholar))
const fieldOptions = ref<FieldOption[]>([
    { value: FALLBACK_FIELD, label: fieldOptionLabel(FALLBACK_FIELD) },
])
const scholarNames = ref<Record<string, string>>({})
const institutionNames = ref<Record<string, string>>({})

const yearOptions = ref<YearOption[]>(fallbackYearOptions())
const yearLoading = ref(false)
const institutionOptions = ref<InstitutionOption[]>([])
const institutionLoading = ref(false)
const institutionQuery = ref('')
const recentScholars = ref<ScholarOption[]>([])
const scholarQuery = ref('')
const scholarResults = ref<ScholarOption[]>([])
const scholarSearching = ref(false)
const scholarSearched = ref(false)
const scholarError = ref('')

let loadedFilterField = ''
let filterToken = 0
let scholarTimer = 0
let scholarToken = 0

/** 当前年份兜底选项：线上趋势快照为空或加载中时仍可点选近十二年。 */
function fallbackYearOptions(): YearOption[] {
    const latest = new Date().getFullYear() + 1
    return Array.from({ length: 12 }, (_, index) => latest - index)
        .reverse()
        .map((year) => ({ year, count: null }))
}

/** 学科下拉展示名：真实学科名与编码相同时不重复拼接，SYN 演示学科仍显示“学科方向 NN · 编码”。 */
function fieldOptionLabel(code: string, count?: string): string {
    const name = fieldLabel(code)
    const head = !name || name === code ? code : `${name} · ${code}`
    return count === undefined ? head : `${head}（${count}）`
}

function fieldName(code: string): string {
    return fieldLabel(code) || code
}

function formatYearRange(from?: number, to?: number, empty = '不限'): string {
    if (from !== undefined && to !== undefined) return from === to ? `${from} 年` : `${from}–${to}`
    if (from !== undefined) return `${from} 年起`
    if (to !== undefined) return `至 ${to} 年`
    return empty
}

function formYearNumber(value: string): number | undefined {
    const num = Number(value)
    return value !== '' && Number.isFinite(num) ? num : undefined
}

function scholarInitials(name: string): string {
    const trimmed = name.trim()
    if (!trimmed) return '?'
    const parts = trimmed.split(/\s+/)
    if (parts.length > 1) return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase()
    return trimmed.slice(0, 2)
}

provide(STATS_SCOPE_KEY, computed<StatsState>(() => ({ ...applied.value, tick: tick.value })))
provide(STATS_ADVANCED_KEY, (section?: FilterSection) => {
    openFilters(section ?? 'field')
})
provide(STATS_SCHOLAR_NAME_KEY, computed(() => scholarNames.value[applied.value.scholar] ?? ''))

/** 下拉选项：线上分面优先；URL 带入的任意学科值始终保留为可选项，避免选择框显示空白。 */
const fieldChoices = computed(() => {
    const list = [...fieldOptions.value]
    const current = form.field
    if (current && !list.some((item) => item.value === current)) {
        list.unshift({ value: current, label: fieldOptionLabel(current) })
    }
    return list
})

const scholarLabel = computed(() => scholarNames.value[applied.value.scholar] ?? '')
const institutionLabel = computed(() => {
    const id = applied.value.institutionId
    return id ? (institutionNames.value[id] ?? id) : ''
})

const sections = computed<SubNavItem[]>(() => {
    const query = toStatsQuery({ ...applied.value, type: '' })
    return [
        { label: '总览', to: { name: 'stats-overview', query }, icon: 'stats' },
        { label: '机构', to: { name: 'stats-institutions', query }, icon: 'rank' },
        { label: '趋势', to: { name: 'stats-trends', query }, icon: 'trend' },
        { label: '网络', to: { name: 'stats-network', query }, icon: 'network' },
    ]
})

const invalidYears = computed(
    () => form.yearFrom !== '' && form.yearTo !== '' && Number(form.yearFrom) > Number(form.yearTo),
)

watch(
    () => [form.yearFrom, form.yearTo],
    () => {
        if (!invalidYears.value) error.value = ''
    },
)

const hasOptional = computed(
    () =>
        form.yearFrom !== '' ||
        form.yearTo !== '' ||
        form.institutionId !== '' ||
        form.scholar !== '',
)

/** 附加条件计数：年份范围记一项，机构与学者各一项；顶部筛选按钮与抽屉共用。 */
const advancedCount = computed(
    () =>
        (applied.value.yearFrom !== undefined || applied.value.yearTo !== undefined ? 1 : 0) +
        (applied.value.institutionId ? 1 : 0) +
        (applied.value.scholar ? 1 : 0),
)

/** 默认范围已由顶部学科与年份入口表达，只在确有附加条件时展示已应用芯片，避免重复占一行。 */
const hasAppliedChips = computed(
    () =>
        applied.value.yearFrom !== undefined ||
        applied.value.yearTo !== undefined ||
        !!applied.value.institutionId ||
        !!applied.value.scholar ||
        !!applied.value.type,
)

/** 已应用年份芯片只在确有年份条件时出现，空值返回空串避免与机构/学者芯片混排时多出“不限”。 */
const yearLabel = computed(() => {
    const { yearFrom, yearTo } = applied.value
    if (yearFrom === undefined && yearTo === undefined) return ''
    return formatYearRange(yearFrom, yearTo, '')
})
const formYearLabel = computed(() =>
    formatYearRange(formYearNumber(form.yearFrom), formYearNumber(form.yearTo)),
)

/** 年份下拉选项：真实趋势年份在前，当前表单已选但不在榜单中的年份也保留，避免选择框空白。 */
const yearChoices = computed<YearOption[]>(() => {
    const map = new Map<number, number | null>()
    for (const option of yearOptions.value) map.set(option.year, option.count)
    for (const raw of [form.yearFrom, form.yearTo]) {
        const year = formYearNumber(raw)
        if (year !== undefined && Number.isInteger(year) && year >= 1 && !map.has(year)) map.set(year, null)
    }
    return [...map.entries()].sort((a, b) => a[0] - b[0]).map(([year, count]) => ({ year, count }))
})

const yearPresets: Array<{ key: YearPreset; label: string }> = [
    { key: 'all', label: '全部' },
    { key: 'recent3', label: '近 3 年' },
    { key: 'recent5', label: '近 5 年' },
]

const activeYearPreset = computed<YearPreset | ''>(() => {
    if (form.yearFrom === '' && form.yearTo === '') return 'all'
    const latest = yearOptions.value.length
        ? yearOptions.value[yearOptions.value.length - 1].year
        : new Date().getFullYear()
    for (const span of [3, 5] as const) {
        if (form.yearFrom === String(latest - span + 1) && form.yearTo === String(latest)) {
            return span === 3 ? 'recent3' : 'recent5'
        }
    }
    return ''
})

/** 当前表单范围若覆盖了旧机构/学者选项，则与列表去重并补充“已选机构”条目。 */
const institutionChoices = computed<InstitutionOption[]>(() => {
    const list = [...institutionOptions.value]
    const id = form.institutionId.trim()
    if (id && !list.some((item) => item.id === id)) {
        list.unshift({
            id,
            name: institutionNames.value[id] ?? '已选机构（ID）',
            count: null,
        })
    }
    return list
})

const filteredInstitutions = computed<InstitutionOption[]>(() => {
    const keyword = institutionQuery.value.trim().toLowerCase()
    if (!keyword) return institutionChoices.value
    return institutionChoices.value.filter(
        (item) => item.name.toLowerCase().includes(keyword) || item.id.toLowerCase().includes(keyword),
    )
})

const selectedInstitutionName = computed(() =>
    form.institutionId ? (institutionNames.value[form.institutionId] ?? '') : '',
)

const selectedScholarName = computed(() => (form.scholar ? (scholarNames.value[form.scholar] ?? '') : ''))

function syncForm(state: StatsState): void {
    const next = formOf(state)
    form.field = next.field
    form.yearFrom = next.yearFrom
    form.yearTo = next.yearTo
    form.institutionId = next.institutionId
    form.scholar = next.scholar
}

/** 只要范围字段（不含排名类型）变化，就把地址栏状态同步回表单，避免覆盖未提交的编辑。 */
function scopeKey(state: StatsState): string {
    return statsKey({ ...state, type: '' })
}

/** 共享链接带入机构 ID 时后台补一次机构榜，把芯片与折叠区里的裸 ID 换成可读机构名。 */
async function resolveInstitutionName(id: string, field: string): Promise<void> {
    if (!id || !field || institutionNames.value[id]) return
    try {
        const result = await statistics.getInstitutionRankings({ field }, 1)
        const rows = result.snapshot?.result
        if (!Array.isArray(rows)) return
        const names = { ...institutionNames.value }
        for (const row of rows) {
            if (row.institutionId && row.name) names[row.institutionId] = row.name
        }
        institutionNames.value = names
    } catch {
        // 机构榜暂不可用时保留 ID 显示，不影响筛选与查询。
    }
}

watch(
    () => route.query,
    (query) => {
        const next = parseStatsQuery(query)
        if (statsKey(next) === statsKey(applied.value)) return
        const scopeChanged = scopeKey(next) !== scopeKey(applied.value)
        applied.value = next
        if (scopeChanged) syncForm(next)
        if (next.institutionId && next.field) void resolveInstitutionName(next.institutionId, next.field)
    },
)

function buildState(): StatsState | null {
    if (!form.field) {
        error.value = '请输入领域代码。'
        return null
    }
    if (invalidYears.value) {
        error.value = '起始年应早于或等于结束年。'
        return null
    }
    return {
        field: form.field.trim(),
        yearFrom: form.yearFrom !== '' ? Number(form.yearFrom) : undefined,
        yearTo: form.yearTo !== '' ? Number(form.yearTo) : undefined,
        institutionId: form.institutionId.trim() || undefined,
        scholar: form.scholar.trim(),
        type: applied.value.type,
        tick: 0,
    }
}

function apply(): void {
    const next = buildState()
    if (!next) return
    error.value = ''
    const changed = statsKey(next) !== statsKey(applied.value)
    applied.value = next
    tick.value += 1
    if (!changed) return
    void router.push({ name: String(route.name ?? 'stats-overview'), query: toStatsQuery(next) })
}

/** 重置抽屉里的附加条件，不立即查询，等用户确认“应用筛选”。 */
function resetOptionalForm(): void {
    form.yearFrom = ''
    form.yearTo = ''
    form.institutionId = ''
    form.scholar = ''
    error.value = ''
    institutionQuery.value = ''
    scholarQuery.value = ''
    scholarResults.value = []
    scholarSearched.value = false
    scholarError.value = ''
}

/** 顶部“清除附加条件”与抽屉“重置”不同：清空并立即应用。 */
function clearOptional(): void {
    resetOptionalForm()
    if (form.field) apply()
}

/** 已应用芯片右侧移除：清掉对应条件并立即应用。 */
function removeCondition(kind: 'year' | 'institution' | 'scholar'): void {
    if (kind === 'year') {
        form.yearFrom = ''
        form.yearTo = ''
    } else if (kind === 'institution') {
        form.institutionId = ''
    } else {
        form.scholar = ''
    }
    error.value = ''
    if (form.field) apply()
}

function applyAdvanced(): void {
    if (invalidYears.value) {
        error.value = '起始年应早于或等于结束年。'
        return
    }
    const next = buildState()
    if (!next) return
    drawerOpen.value = false
    apply()
}

function toggleYear(year: number): void {
    const text = String(year)
    if (form.yearFrom === text && form.yearTo === text) {
        form.yearFrom = ''
        form.yearTo = ''
    } else {
        form.yearFrom = text
        form.yearTo = text
    }
    error.value = ''
}

function applyYearPreset(preset: YearPreset): void {
    if (preset === 'all') {
        form.yearFrom = ''
        form.yearTo = ''
        error.value = ''
        return
    }
    const latest = yearOptions.value.length
        ? yearOptions.value[yearOptions.value.length - 1].year
        : new Date().getFullYear()
    const span = preset === 'recent3' ? 3 : 5
    form.yearFrom = String(latest - span + 1)
    form.yearTo = String(latest)
    error.value = ''
}

function yearInRange(year: number): boolean {
    const from = formYearNumber(form.yearFrom)
    const to = formYearNumber(form.yearTo)
    if (from !== undefined && year < from) return false
    if (to !== undefined && year > to) return false
    return from !== undefined || to !== undefined
}

function yearSelected(year: number): boolean {
    return form.yearFrom === String(year) && form.yearTo === String(year)
}

const maxYearCount = computed(() =>
    Math.max(1, ...yearOptions.value.map((option) => option.count ?? 0)),
)

function yearBarStyle(option: YearOption): Record<string, string> {
    if (option.count === null) return { height: '28%' }
    return { height: `${Math.max(8, Math.round((option.count / maxYearCount.value) * 100))}%` }
}

function yearOptionText(option: YearOption): string {
    return option.count === null ? `${option.year} 年` : `${option.year} 年（${formatCount(option.count)} 项）`
}

function yearBarLabel(option: YearOption): string {
    const count = option.count === null ? '' : `，${formatCount(option.count)} 项成果`
    return `${option.year} 年${count}，点击只看该年`
}

function selectInstitution(option: InstitutionOption | null): void {
    if (!option) {
        form.institutionId = ''
        return
    }
    form.institutionId = option.id
    institutionNames.value = { ...institutionNames.value, [option.id]: option.name }
}

function selectScholar(option: ScholarOption): void {
    form.scholar = option.id
    scholarNames.value = { ...scholarNames.value, [option.id]: option.name }
    scholarQuery.value = ''
    scholarResults.value = []
    scholarSearched.value = false
    scholarError.value = ''
}

function clearScholar(): void {
    form.scholar = ''
}

function mapScholars(cards: ScholarCard[]): ScholarOption[] {
    return cards
        .filter((card) => card.id && card.name)
        .map((card) => ({
            id: card.id,
            name: card.name,
            institutionNames: card.institutionNames ?? [],
        }))
}

async function runScholarSearch(query: string): Promise<void> {
    const token = ++scholarToken
    scholarSearching.value = true
    scholarError.value = ''
    scholarSearched.value = false
    try {
        const result = await api.searchScholars({ q: query, page: 1, size: 6, includeMock: false })
        if (token !== scholarToken) return
        scholarResults.value = mapScholars(result.items ?? [])
        scholarSearched.value = true
    } catch {
        if (token !== scholarToken) return
        scholarResults.value = []
        scholarSearched.value = true
        scholarError.value = '学者搜索暂时不可用，可稍后重试或展开手动输入。'
    } finally {
        if (token === scholarToken) scholarSearching.value = false
    }
}

function searchScholarsNow(): void {
    window.clearTimeout(scholarTimer)
    const query = scholarQuery.value.trim()
    if (!query) return
    void runScholarSearch(query)
}

watch(scholarQuery, (value) => {
    window.clearTimeout(scholarTimer)
    const query = value.trim()
    if (!query) {
        scholarToken += 1
        scholarResults.value = []
        scholarSearched.value = false
        scholarSearching.value = false
        scholarError.value = ''
        return
    }
    scholarSearching.value = true
    scholarError.value = ''
    scholarSearched.value = false
    const token = ++scholarToken
    scholarTimer = window.setTimeout(() => {
        if (token === scholarToken) void runScholarSearch(query)
    }, 260)
})

/**
 * 打开筛选抽屉并加载当前学科的可视选项：
 * 年份取真实趋势快照，机构取该学科机构排名榜；请求失败或为空时保留年份兜底与手动 ID 折叠区。
 */
async function loadFilterOptions(field: string): Promise<void> {
    if (!field) return
    const changed = loadedFilterField !== field
    if (!changed) return
    loadedFilterField = field
    const token = ++filterToken
    yearLoading.value = true
    institutionLoading.value = true
    institutionQuery.value = ''
    if (changed) {
        yearOptions.value = fallbackYearOptions()
        institutionOptions.value = []
    }
    const [trendResult, rankResult] = await Promise.allSettled([
        statistics.getFieldTrends({ field }),
        statistics.getInstitutionRankings({ field }, 1),
    ])
    if (token !== filterToken) return
    if (trendResult.status === 'fulfilled') {
        const trends = trendResult.value.snapshot?.result
        if (Array.isArray(trends) && trends.length) {
            yearOptions.value = trends
                .filter((item) => Number.isInteger(item.year) && item.year > 0)
                .sort((a, b) => a.year - b.year)
                .map((item) => ({ year: item.year, count: item.outputCount }))
        }
    }
    if (rankResult.status === 'fulfilled') {
        const rows = rankResult.value.snapshot?.result
        if (Array.isArray(rows)) {
            const names = { ...institutionNames.value }
            institutionOptions.value = rows
                .filter((row) => row.institutionId && row.name)
                .map((row) => {
                    names[row.institutionId] = row.name
                    return {
                        id: row.institutionId,
                        name: row.name,
                        count: row.outputCount,
                    }
                })
            institutionNames.value = names
        }
    }
    yearLoading.value = false
    institutionLoading.value = false
}

/** 抽屉打开并完成布局后，把目标分区滚到抽屉内容区顶部；双帧等待原生 dialog 显示。 */
function scrollToFilterSection(section: FilterSection): void {
    const run = (): void => {
        if (section === 'field') return
        const el = document.getElementById(`st-filter-${section}`)
        const body = document.querySelector<HTMLElement>('.drawer-body')
        if (!el || !body) return
        const delta = el.getBoundingClientRect().top - body.getBoundingClientRect().top
        body.scrollTop = Math.max(0, body.scrollTop + delta - 4)
    }
    if (typeof window.requestAnimationFrame === 'function') {
        window.requestAnimationFrame(() => window.requestAnimationFrame(run))
    } else {
        window.setTimeout(run, 0)
    }
}

function openFilters(section: FilterSection = 'field'): void {
    filterSection.value = section
    drawerOpen.value = true
    void loadFilterOptions(form.field)
    void nextTick(() => {
        const body = document.querySelector<HTMLElement>('.drawer-body')
        if (body && section === 'field') body.scrollTop = 0
        scrollToFilterSection(section)
    })
}

watch(
    () => form.field,
    (field) => {
        if (drawerOpen.value && field) void loadFilterOptions(field)
    },
)

onBeforeUnmount(() => {
    window.clearTimeout(scholarTimer)
})

/**
 * 首次进入无范围参数的统计页时准备默认可看内容：
 * 1. 用检索分面生成可读的学科下拉（学科方向 NN + 编码 + 成果数）；
 * 2. 没有学科则选分面第一项并写回地址栏；
 * 3. 合作网络没有学者时从最近线上成果的作者中取第一位作示例学者并写回。
 * 准备期间子页不挂载，避免先闪一帧“等待领域条件 / 尚未指定学者”的空态。
 */
async function prepareScope(): Promise<void> {
    let options: FieldOption[] = []
    let recent: ScholarOption[] = []
    let exampleScholar = ''
    let exampleScholarName = ''
    try {
        const result = await api.searchOutputs({
            yearFrom: BROWSE_YEAR_FROM,
            sort: BROWSE_SORT,
            size: 6,
            includeMock: false,
            facets: ['field'],
        })
        options = (result.facets.field ?? [])
            .filter((bucket) => bucket.value && bucket.value !== 'UNCLASSIFIED')
            .map((bucket) => ({
                value: bucket.value,
                label: fieldOptionLabel(bucket.value, formatCount(bucket.count)),
                count: bucket.count,
            }))
        const names: Record<string, string> = {}
        const seen = new Set<string>()
        for (const item of result.items ?? []) {
            for (const author of item.authors ?? []) {
                if (!author.id || !author.name) continue
                names[author.id] = author.name
                if (!seen.has(author.id) && recent.length < 6) {
                    seen.add(author.id)
                    recent.push({
                        id: author.id,
                        name: author.name,
                        institutionNames: author.institutionNames ?? [],
                    })
                }
            }
        }
        scholarNames.value = { ...scholarNames.value, ...names }
        recentScholars.value = recent
        if (route.name === 'stats-network' && !applied.value.scholar) {
            const first = result.items?.flatMap((item) => item.authors ?? []).find((author) => author.id)
            if (first) {
                exampleScholar = first.id
                exampleScholarName = first.name
            }
        }
    } catch {
        // 检索分面不可用时仍给出演示环境的默认方向，具体面板会展示各自的加载失败提示。
        options = [{ value: FALLBACK_FIELD, label: fieldOptionLabel(FALLBACK_FIELD) }]
    }
    if (!options.length) {
        options = [{ value: FALLBACK_FIELD, label: fieldOptionLabel(FALLBACK_FIELD) }]
    }
    fieldOptions.value = options

    // 等待分面期间地址栏可能已被用户改写，仅在对应字段仍为空时补默认值。
    const next: StatsState = { ...applied.value }
    let changed = false
    if (!next.field) {
        next.field = options[0].value
        form.field = next.field
        changed = true
    }
    if (exampleScholar && route.name === 'stats-network' && !next.scholar) {
        next.scholar = exampleScholar
        form.scholar = exampleScholar
        if (exampleScholarName) scholarNames.value = { ...scholarNames.value, [exampleScholar]: exampleScholarName }
        changed = true
    }
    if (changed) {
        applied.value = next
        await router.replace({
            name: String(route.name ?? 'stats-overview'),
            query: toStatsQuery(next),
        })
    }
    if (next.institutionId) void resolveInstitutionName(next.institutionId, next.field)
    booting.value = false
}

onMounted(() => {
    void prepareScope()
})
</script>

<template>
    <div class="shell st-shell">
        <div class="wrap shell-head st-head">
            <Breadcrumb />
            <SubNav class="st-subnav" :items="sections" label="统计分区" />
        </div>

        <div class="st-scope-wrap">
            <form class="wrap st-scope" @submit.prevent="apply">
                <div class="st-input st-input--field st-select">
                    <Icon name="tag" :size="18" aria-hidden="true" />
                    <select
                        id="stats-field"
                        v-model="form.field"
                        name="field"
                        aria-label="学科方向"
                        :disabled="booting"
                    >
                        <option v-if="!fieldChoices.length" value="" disabled>正在读取学科…</option>
                        <option v-for="option in fieldChoices" :key="option.value" :value="option.value">
                            {{ option.label }}
                        </option>
                    </select>
                </div>

                <button
                    type="button"
                    class="st-input st-year-trigger"
                    :class="{ 'is-active': formYearLabel !== '全部年份' }"
                    aria-haspopup="dialog"
                    :aria-expanded="drawerOpen && filterSection === 'year'"
                    @click="openFilters('year')"
                >
                    <Icon name="calendar" :size="18" aria-hidden="true" />
                    <span class="st-year-trigger-label">年份</span>
                    <strong class="st-year-trigger-value">{{ formYearLabel }}</strong>
                    <Icon name="expand" :size="15" aria-hidden="true" class="st-year-trigger-caret" />
                </button>

                <div class="st-scope-actions">
                    <button type="submit" class="st-search" :disabled="booting || !form.field || invalidYears">
                        <Icon name="search" :size="18" aria-hidden="true" />
                        <span>查询</span>
                    </button>
                    <button
                        type="button"
                        class="st-advanced"
                        :class="{ 'is-on': advancedCount > 0 || drawerOpen }"
                        :aria-expanded="drawerOpen"
                        aria-haspopup="dialog"
                        @click="openFilters('field')"
                    >
                        <Icon name="filter" :size="18" aria-hidden="true" />
                        <span>筛选</span>
                        <span v-if="advancedCount" class="st-advanced-count mono">{{ advancedCount }}</span>
                    </button>
                </div>
            </form>

            <p v-if="error || invalidYears" class="wrap st-error" role="alert">
                <Icon name="warning" :size="16" aria-hidden="true" />
                <span>{{ error || '起始年应早于或等于结束年。' }}</span>
            </p>

            <div v-if="applied.field && hasAppliedChips" class="wrap st-applied">
                <ul class="st-applied-list" aria-label="当前范围">
                    <li v-if="yearLabel">
                        <Chip
                            icon="calendar"
                            :label="yearLabel"
                            removable
                            @toggle="openFilters('year')"
                            @remove="removeCondition('year')"
                        />
                    </li>
                    <li v-if="applied.institutionId">
                        <Chip
                            icon="building"
                            :label="`机构 ${institutionLabel}`"
                            removable
                            @toggle="openFilters('institution')"
                            @remove="removeCondition('institution')"
                        />
                    </li>
                    <li v-if="applied.scholar">
                        <Chip
                            icon="user"
                            :label="`学者 ${scholarLabel || applied.scholar}`"
                            removable
                            @toggle="openFilters('scholar')"
                            @remove="removeCondition('scholar')"
                        />
                    </li>
                    <li v-if="applied.type">
                        <Chip plain icon="grid" :label="`排名 ${typeLabel(applied.type)}`" />
                    </li>
                </ul>
                <button v-if="hasOptional" type="button" class="st-clear" @click="clearOptional">
                    <Icon name="reset" :size="15" aria-hidden="true" />
                    <span>清除附加条件</span>
                </button>
            </div>
        </div>

        <div v-if="booting" class="wrap st-boot" aria-busy="true">
            <p class="st-boot-text" role="status">
                <Icon name="refresh" :size="16" aria-hidden="true" />
                <span>正在准备默认统计范围…</span>
            </p>
            <SkeletonBlock variant="chart" :count="2" label="正在加载统计" />
        </div>
        <RouterView v-else />

        <Drawer
            v-model:open="drawerOpen"
            title="筛选条件"
            description="点选条件或按姓名搜索，确认后同步到四个子页。"
            width="min(480px, 100vw)"
        >
            <div class="st-filter-sheet">
                <section id="st-filter-field" class="st-filter-section">
                    <header class="st-filter-head">
                        <span class="st-filter-glyph is-signal" aria-hidden="true">
                            <Icon name="tag" :size="18" />
                        </span>
                        <div class="st-filter-heading">
                            <h3>学科方向</h3>
                            <p>点选下方方向，无需记编码</p>
                        </div>
                    </header>
                    <ul class="st-filter-fields" aria-label="学科方向">
                        <li v-for="option in fieldChoices" :key="option.value">
                            <button
                                type="button"
                                class="st-field-option"
                                :class="{ 'is-active': form.field === option.value }"
                                :title="option.label"
                                :aria-pressed="form.field === option.value"
                                @click="form.field = option.value"
                            >
                                <span class="st-field-option-main">
                                    <strong>{{ fieldName(option.value) }}</strong>
                                    <span v-if="fieldName(option.value) !== option.value" class="mono">
                                        {{ option.value }}
                                    </span>
                                </span>
                                <span class="st-field-option-side">
                                    <span class="st-field-option-count mono">
                                        {{ option.count !== undefined ? formatCount(option.count) : '—' }}
                                    </span>
                                    <Icon
                                        v-if="form.field === option.value"
                                        name="check"
                                        :size="14"
                                        aria-hidden="true"
                                    />
                                </span>
                            </button>
                        </li>
                    </ul>
                </section>

                <section id="st-filter-year" class="st-filter-section">
                    <header class="st-filter-head">
                        <span class="st-filter-glyph" aria-hidden="true">
                            <Icon name="calendar" :size="18" />
                        </span>
                        <div class="st-filter-heading">
                            <h3>年份范围</h3>
                            <p>点柱形只看单年，或选择起止年份</p>
                        </div>
                        <span v-if="yearLoading" class="st-filter-loading" role="status">更新中…</span>
                    </header>

                    <div class="st-year-presets" role="group" aria-label="年份快捷范围">
                        <button
                            v-for="preset in yearPresets"
                            :key="preset.key"
                            type="button"
                            class="st-preset"
                            :class="{ 'is-active': activeYearPreset === preset.key }"
                            :aria-pressed="activeYearPreset === preset.key"
                            @click="applyYearPreset(preset.key)"
                        >
                            {{ preset.label }}
                        </button>
                    </div>

                    <div class="st-year-chart" role="group" aria-label="按年份成果数量，点击柱形只看该年">
                        <div
                            class="st-year-grid"
                            :style="{ '--year-count': Math.max(1, yearOptions.length) }"
                        >
                            <button
                                v-for="option in yearOptions"
                                :key="option.year"
                                type="button"
                                class="st-year-col"
                                :class="{
                                    'is-in-range': yearInRange(option.year),
                                    'is-selected': yearSelected(option.year),
                                }"
                                :aria-label="yearBarLabel(option)"
                                :aria-pressed="yearSelected(option.year)"
                                :title="yearBarLabel(option)"
                                @click="toggleYear(option.year)"
                            >
                                <span class="st-year-track">
                                    <span class="st-year-fill" :style="yearBarStyle(option)" />
                                </span>
                                <span class="st-year-tick mono">{{ option.year }}</span>
                            </button>
                        </div>
                    </div>

                    <div class="st-year-pickers">
                        <label class="st-drawer-field">
                            <span class="st-drawer-label">
                                <Icon name="calendar" :size="15" aria-hidden="true" />起始年
                            </span>
                            <span class="st-input st-select st-filter-select">
                                <select v-model="form.yearFrom" name="yearFrom" aria-label="起始年">
                                    <option value="">不限</option>
                                    <option
                                        v-for="option in yearChoices"
                                        :key="`from-${option.year}`"
                                        :value="String(option.year)"
                                    >
                                        {{ yearOptionText(option) }}
                                    </option>
                                </select>
                            </span>
                        </label>
                        <span class="st-year-sep" aria-hidden="true">至</span>
                        <label class="st-drawer-field">
                            <span class="st-drawer-label">
                                <Icon name="calendar" :size="15" aria-hidden="true" />结束年
                            </span>
                            <span class="st-input st-select st-filter-select">
                                <select v-model="form.yearTo" name="yearTo" aria-label="结束年">
                                    <option value="">不限</option>
                                    <option
                                        v-for="option in yearChoices"
                                        :key="`to-${option.year}`"
                                        :value="String(option.year)"
                                    >
                                        {{ yearOptionText(option) }}
                                    </option>
                                </select>
                            </span>
                        </label>
                    </div>
                    <p v-if="invalidYears" class="st-filter-error" role="alert">
                        <Icon name="warning" :size="15" aria-hidden="true" />
                        <span>起始年应早于或等于结束年。</span>
                    </p>
                </section>

                <section id="st-filter-institution" class="st-filter-section">
                    <header class="st-filter-head">
                        <span class="st-filter-glyph" aria-hidden="true">
                            <Icon name="building" :size="18" />
                        </span>
                        <div class="st-filter-heading">
                            <h3>机构</h3>
                            <p>按名称搜索或直接点选，无需输入 ID</p>
                        </div>
                        <span v-if="institutionLoading" class="st-filter-loading" role="status">更新中…</span>
                    </header>
                    <div class="st-filter-search">
                        <Icon name="search" :size="16" aria-hidden="true" />
                        <input
                            v-model="institutionQuery"
                            name="institutionQuery"
                            type="search"
                            aria-label="搜索机构名称"
                            placeholder="搜索机构名称，如：Seoul"
                            autocomplete="off"
                        />
                        <button
                            v-if="institutionQuery"
                            type="button"
                            class="st-filter-search-clear"
                            aria-label="清空机构搜索"
                            @click="institutionQuery = ''"
                        >
                            <Icon name="close" :size="14" aria-hidden="true" />
                        </button>
                    </div>
                    <ul class="st-picker-list" aria-label="机构选项">
                        <li>
                            <button
                                type="button"
                                class="st-picker-row"
                                :class="{ 'is-active': !form.institutionId }"
                                :aria-pressed="!form.institutionId"
                                @click="selectInstitution(null)"
                            >
                                <span class="st-picker-avatar" aria-hidden="true">
                                    <Icon name="building" :size="16" />
                                </span>
                                <span class="st-picker-copy">
                                    <strong>全部机构</strong>
                                    <span class="st-picker-sub">不限制机构范围</span>
                                </span>
                                <Icon
                                    v-if="!form.institutionId"
                                    name="check"
                                    :size="16"
                                    aria-hidden="true"
                                />
                            </button>
                        </li>
                        <li v-for="option in filteredInstitutions" :key="option.id">
                            <button
                                type="button"
                                class="st-picker-row"
                                :class="{ 'is-active': form.institutionId === option.id }"
                                :aria-pressed="form.institutionId === option.id"
                                @click="selectInstitution(option)"
                            >
                                <span class="st-picker-avatar" aria-hidden="true">
                                    <Icon name="building" :size="16" />
                                </span>
                                <span class="st-picker-copy">
                                    <strong :title="option.name">{{ option.name }}</strong>
                                    <span class="st-picker-sub">
                                        {{
                                            option.count === null
                                                ? '已选机构'
                                                : `${formatCount(option.count)} 项成果`
                                        }}
                                    </span>
                                </span>
                                <Icon
                                    v-if="form.institutionId === option.id"
                                    name="check"
                                    :size="16"
                                    aria-hidden="true"
                                />
                            </button>
                        </li>
                    </ul>
                    <p v-if="institutionLoading" class="st-picker-state" role="status">
                        <Icon name="refresh" :size="15" class="is-spin" aria-hidden="true" />
                        <span>正在读取机构榜…</span>
                    </p>
                    <p v-else-if="!filteredInstitutions.length" class="st-picker-state">
                        <Icon name="empty" :size="16" aria-hidden="true" />
                        <span>
                            {{
                                institutionOptions.length
                                    ? '没有匹配的机构，换个关键词试试。'
                                    : '当前学科暂无机构排行，可展开下方手动输入。'
                            }}
                        </span>
                    </p>
                    <p v-if="selectedInstitutionName" class="st-picked-inline">
                        <Icon name="check" :size="14" aria-hidden="true" />
                        <span>已选：{{ selectedInstitutionName }}</span>
                    </p>
                    <details class="st-manual">
                        <summary>找不到？手动输入机构 ID</summary>
                        <div class="st-drawer-field">
                            <input
                                v-model.trim="form.institutionId"
                                name="institutionId"
                                aria-label="机构 ID"
                                placeholder="输入机构 ID"
                                autocomplete="off"
                                @keydown.enter.prevent="applyAdvanced"
                            />
                        </div>
                    </details>
                </section>

                <section id="st-filter-scholar" class="st-filter-section">
                    <header class="st-filter-head">
                        <span class="st-filter-glyph" aria-hidden="true">
                            <Icon name="user" :size="18" />
                        </span>
                        <div class="st-filter-heading">
                            <h3>学者</h3>
                            <p>选择姓名查看合作网络与机构范围预测</p>
                        </div>
                    </header>

                    <div v-if="form.scholar" class="st-picked-card">
                        <span class="st-picker-avatar is-person" aria-hidden="true">
                            {{ scholarInitials(selectedScholarName || form.scholar) }}
                        </span>
                        <span class="st-picker-copy">
                            <span class="st-picker-eyebrow">当前学者</span>
                            <strong :title="selectedScholarName || form.scholar">
                                {{ selectedScholarName || form.scholar }}
                            </strong>
                        </span>
                        <button
                            type="button"
                            class="st-picked-clear"
                            aria-label="清除已选学者"
                            @click="clearScholar"
                        >
                            <Icon name="close" :size="16" aria-hidden="true" />
                        </button>
                    </div>

                    <div class="st-filter-search">
                        <Icon name="search" :size="16" aria-hidden="true" />
                        <input
                            v-model="scholarQuery"
                            name="scholarQuery"
                            type="search"
                            aria-label="搜索学者姓名"
                            placeholder="搜索学者姓名，如：Prieto"
                            autocomplete="off"
                            @keydown.enter.prevent="searchScholarsNow"
                        />
                        <button
                            v-if="scholarQuery"
                            type="button"
                            class="st-filter-search-clear"
                            aria-label="清空学者搜索"
                            @click="scholarQuery = ''"
                        >
                            <Icon name="close" :size="14" aria-hidden="true" />
                        </button>
                    </div>

                    <div v-if="!scholarQuery.trim() && recentScholars.length" class="st-quick-scholars">
                        <span class="st-quick-title">最近成果作者</span>
                        <div class="st-quick-list">
                            <button
                                v-for="person in recentScholars"
                                :key="person.id"
                                type="button"
                                class="st-quick-scholar"
                                :class="{ 'is-active': form.scholar === person.id }"
                                :aria-pressed="form.scholar === person.id"
                                :title="person.name"
                                @click="selectScholar(person)"
                            >
                                <span class="st-picker-avatar is-person" aria-hidden="true">
                                    {{ scholarInitials(person.name) }}
                                </span>
                                <span class="st-quick-name">{{ person.name }}</span>
                                <Icon
                                    v-if="form.scholar === person.id"
                                    name="check"
                                    :size="14"
                                    aria-hidden="true"
                                />
                            </button>
                        </div>
                    </div>

                    <div v-else-if="scholarQuery.trim()" class="st-scholar-results">
                        <p v-if="scholarSearching" class="st-picker-state" role="status">
                            <Icon name="refresh" :size="15" class="is-spin" aria-hidden="true" />
                            <span>正在按姓名搜索…</span>
                        </p>
                        <p v-else-if="scholarError" class="st-picker-state is-error" role="alert">
                            <Icon name="warning" :size="15" aria-hidden="true" />
                            <span>{{ scholarError }}</span>
                        </p>
                        <p v-else-if="scholarSearched && !scholarResults.length" class="st-picker-state">
                            <Icon name="empty" :size="16" aria-hidden="true" />
                            <span>没有找到匹配学者，换一个姓名或按回车重试。</span>
                        </p>
                        <ul v-else class="st-picker-list" aria-label="学者搜索结果">
                            <li v-for="person in scholarResults" :key="person.id">
                                <button
                                    type="button"
                                    class="st-picker-row"
                                    :class="{ 'is-active': form.scholar === person.id }"
                                    :aria-pressed="form.scholar === person.id"
                                    @click="selectScholar(person)"
                                >
                                    <span class="st-picker-avatar is-person" aria-hidden="true">
                                        {{ scholarInitials(person.name) }}
                                    </span>
                                    <span class="st-picker-copy">
                                        <strong :title="person.name">{{ person.name }}</strong>
                                        <span class="st-picker-sub">
                                            {{ person.institutionNames.join('、') || '机构未详' }}
                                        </span>
                                    </span>
                                    <Icon
                                        v-if="form.scholar === person.id"
                                        name="check"
                                        :size="16"
                                        aria-hidden="true"
                                    />
                                </button>
                            </li>
                        </ul>
                    </div>

                    <details class="st-manual">
                        <summary>找不到？手动输入学者 ID</summary>
                        <div class="st-drawer-field">
                            <input
                                v-model.trim="form.scholar"
                                name="scholar"
                                aria-label="学者 ID"
                                placeholder="输入学者 ID"
                                autocomplete="off"
                                @keydown.enter.prevent="applyAdvanced"
                            />
                        </div>
                    </details>
                </section>
            </div>
            <template #footer>
                <button type="button" class="st-ghost" @click="resetOptionalForm">
                    <Icon name="reset" :size="16" aria-hidden="true" />
                    <span>重置</span>
                </button>
                <button type="button" class="st-search" @click="applyAdvanced">
                    <Icon name="check" :size="16" aria-hidden="true" />
                    <span>应用筛选</span>
                </button>
            </template>
        </Drawer>
    </div>
</template>