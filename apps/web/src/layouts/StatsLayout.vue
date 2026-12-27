<script setup lang="ts">
import { computed, onMounted, provide, reactive, ref, watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import { api } from '@/api/client'
import { BROWSE_SORT, BROWSE_YEAR_FROM } from '@/api/browse'
import { fieldLabel, formatCount, typeLabel } from '@/api/format'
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
    type StatsForm,
    type StatsState,
} from '@/composables/useStatsScope'

/**
 * 统计域外壳（P3，P8 补默认范围）：面包屑 + 四个子页切换 + 范围条 + 高级条件抽屉。
 * 首次进入未带学科时读取线上检索分面，默认选中首个学科并写回地址栏；
 * 网络子页未带学者时从最近线上成果作者选出示例学者，四个子页共用同一范围。
 */
const route = useRoute()
const router = useRouter()

const FALLBACK_FIELD = 'SYN-F01'
const applied = ref<StatsState>(parseStatsQuery(route.query))
const tick = ref(0)
const form = reactive<StatsForm>(formOf(applied.value))
const error = ref('')
const drawerOpen = ref(false)
const booting = ref(!applied.value.field || (route.name === 'stats-network' && !applied.value.scholar))
const fieldOptions = ref<Array<{ value: string; label: string }>>([
    { value: FALLBACK_FIELD, label: fieldOptionLabel(FALLBACK_FIELD) },
])
const scholarNames = ref<Record<string, string>>({})

/** 学科下拉展示名：真实学科名与编码相同时不重复拼接，SYN 演示学科仍显示“学科方向 NN · 编码”。 */
function fieldOptionLabel(code: string, count?: string): string {
    const name = fieldLabel(code)
    const head = !name || name === code ? code : `${name} · ${code}`
    return count === undefined ? head : `${head}（${count}）`
}

provide(STATS_SCOPE_KEY, computed<StatsState>(() => ({ ...applied.value, tick: tick.value })))
provide(STATS_ADVANCED_KEY, () => {
    drawerOpen.value = true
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

const hasOptional = computed(
    () =>
        form.yearFrom !== '' ||
        form.yearTo !== '' ||
        form.institutionId !== '' ||
        form.scholar !== '',
)

const advancedCount = computed(
    () => (applied.value.institutionId ? 1 : 0) + (applied.value.scholar ? 1 : 0),
)

/** 默认范围已由上方学科选择框与年份输入框表达，只在确有附加条件时展示已应用芯片，避免重复占一行。 */
const hasAppliedChips = computed(
    () =>
        applied.value.yearFrom !== undefined ||
        applied.value.yearTo !== undefined ||
        !!applied.value.institutionId ||
        !!applied.value.scholar ||
        !!applied.value.type,
)

const yearLabel = computed(() => {
    const { yearFrom, yearTo } = applied.value
    if (yearFrom !== undefined && yearTo !== undefined) return `${yearFrom}–${yearTo}`
    if (yearFrom !== undefined) return `${yearFrom} 起`
    if (yearTo !== undefined) return `至 ${yearTo}`
    return ''
})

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

watch(
    () => route.query,
    (query) => {
        const next = parseStatsQuery(query)
        if (statsKey(next) === statsKey(applied.value)) return
        const scopeChanged = scopeKey(next) !== scopeKey(applied.value)
        applied.value = next
        if (scopeChanged) syncForm(next)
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

function clearOptional(): void {
    form.yearFrom = ''
    form.yearTo = ''
    form.institutionId = ''
    form.scholar = ''
    error.value = ''
    if (form.field) apply()
}

function applyAdvanced(): void {
    drawerOpen.value = false
    apply()
}


/**
 * 首次进入无范围参数的统计页时准备默认可看内容：
 * 1. 用检索分面生成可读的学科下拉（学科方向 NN + 编码 + 成果数）；
 * 2. 没有学科则选分面第一项并写回地址栏；
 * 3. 合作网络没有学者时从最近线上成果的作者中取第一位作示例学者并写回。
 * 准备期间子页不挂载，避免先闪一帧“等待领域条件 / 尚未指定学者”的空态。
 */
async function prepareScope(): Promise<void> {
    let options: Array<{ value: string; label: string }> = []
    let exampleScholar = ''
    let exampleScholarName = ''
    try {
        const result = await api.searchOutputs({
            yearFrom: BROWSE_YEAR_FROM,
            sort: BROWSE_SORT,
            size: 6,
            facets: ['field'],
        })
        options = (result.facets.field ?? [])
            .filter((bucket) => bucket.value && bucket.value !== 'UNCLASSIFIED')
            .map((bucket) => ({
                value: bucket.value,
                label: fieldOptionLabel(bucket.value, formatCount(bucket.count)),
            }))
        const names: Record<string, string> = {}
        for (const item of result.items ?? []) {
            for (const author of item.authors ?? []) {
                if (author.id && author.name) names[author.id] = author.name
            }
        }
        scholarNames.value = { ...scholarNames.value, ...names }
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

                <div class="st-years" role="group" aria-label="年份范围">
                    <div class="st-input st-input--year">
                        <input
                            v-model.trim="form.yearFrom"
                            name="yearFrom"
                            aria-label="起始年"
                            type="number"
                            inputmode="numeric"
                            min="1"
                            max="9999"
                            placeholder="起始年"
                        />
                    </div>
                    <span class="st-dash" aria-hidden="true">–</span>
                    <div class="st-input st-input--year">
                        <input
                            v-model.trim="form.yearTo"
                            name="yearTo"
                            aria-label="结束年"
                            type="number"
                            inputmode="numeric"
                            min="1"
                            max="9999"
                            placeholder="结束年"
                        />
                    </div>
                </div>

                <div class="st-scope-actions">
                    <button type="submit" class="st-search" :disabled="booting || !form.field || invalidYears">
                        <Icon name="search" :size="18" aria-hidden="true" />
                        <span>查询</span>
                    </button>
                    <button
                        type="button"
                        class="st-advanced"
                        :class="{ 'is-on': advancedCount > 0 }"
                        :aria-expanded="drawerOpen"
                        aria-haspopup="dialog"
                        @click="drawerOpen = true"
                    >
                        <Icon name="filter" :size="18" aria-hidden="true" />
                        <span>高级条件</span>
                        <span v-if="advancedCount" class="st-advanced-count mono">{{ advancedCount }}</span>
                    </button>
                </div>
            </form>

            <p v-if="error" class="wrap st-error" role="alert">
                <Icon name="warning" :size="16" aria-hidden="true" />
                <span>{{ error }}</span>
            </p>

            <div v-if="applied.field && hasAppliedChips" class="wrap st-applied">
                <ul class="st-applied-list" aria-label="当前范围">
                    <li v-if="yearLabel">
                        <Chip plain icon="calendar" :label="yearLabel" />
                    </li>
                    <li v-if="applied.institutionId">
                        <Chip plain icon="building" :label="`机构 ${applied.institutionId}`" />
                    </li>
                    <li v-if="applied.scholar">
                        <Chip plain icon="user" :label="`学者 ${scholarLabel || applied.scholar}`" />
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
            title="高级条件"
            description="机构与学者条件随查询写入地址栏，四个子页共用。"
            width="min(420px, 100vw)"
        >
            <div class="st-drawer-form">
                <div class="st-drawer-field">
                    <span id="st-drawer-inst-label" class="st-drawer-label">
                        <Icon name="building" :size="16" aria-hidden="true" />机构 ID
                    </span>
                    <input
                        v-model.trim="form.institutionId"
                        name="institutionId"
                        aria-labelledby="st-drawer-inst-label"
                        placeholder="全部机构"
                        autocomplete="off"
                        @keydown.enter.prevent="applyAdvanced"
                    />
                </div>
                <div class="st-drawer-field">
                    <span id="st-drawer-scholar-label" class="st-drawer-label">
                        <Icon name="user" :size="16" aria-hidden="true" />学者 ID
                    </span>
                    <input
                        v-model.trim="form.scholar"
                        name="scholar"
                        aria-labelledby="st-drawer-scholar-label"
                        placeholder="用于合作网络与机构范围预测"
                        autocomplete="off"
                        @keydown.enter.prevent="applyAdvanced"
                    />
                </div>
            </div>
            <template #footer>
                <button type="button" class="st-ghost" @click="clearOptional">
                    <Icon name="reset" :size="16" aria-hidden="true" />
                    <span>重置</span>
                </button>
                <button type="button" class="st-search" @click="applyAdvanced">
                    <Icon name="check" :size="16" aria-hidden="true" />
                    <span>应用条件</span>
                </button>
            </template>
        </Drawer>
    </div>
</template>