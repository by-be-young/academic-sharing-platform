<script setup lang="ts">
import { computed, provide, reactive, ref, watch } from 'vue'
import { RouterView, useRoute, useRouter } from 'vue-router'

import Breadcrumb from '@/components/Breadcrumb.vue'
import Chip from '@/components/Chip.vue'
import Drawer from '@/components/Drawer.vue'
import Icon from '@/components/Icon.vue'
import SubNav from '@/components/SubNav.vue'
import type { SubNavItem } from '@/components/ui-types'
import { typeLabel } from '@/api/format'

import {
    formOf,
    parseStatsQuery,
    STATS_ADVANCED_KEY,
    STATS_SCOPE_KEY,
    statsKey,
    toStatsQuery,
    type StatsForm,
    type StatsState,
} from '@/composables/useStatsScope'

/**
 * 统计域外壳（P3）：面包屑 + 四个子页切换 + 范围条 + 高级条件抽屉。
 * 范围条把领域、年份与附加条件写入 URL 查询参数，四个子页共用同一份范围；
 * 面板重新查询期间子页保留旧快照（由各面板的 keep 模式与 StatsPanel 呈现）。
 */
const route = useRoute()
const router = useRouter()

const applied = ref<StatsState>(parseStatsQuery(route.query))
const tick = ref(0)
const form = reactive<StatsForm>(formOf(applied.value))
const error = ref('')
const drawerOpen = ref(false)

provide(STATS_SCOPE_KEY, computed<StatsState>(() => ({ ...applied.value, tick: tick.value })))
provide(STATS_ADVANCED_KEY, () => {
    drawerOpen.value = true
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
</script>

<template>
    <div class="shell st-shell">
        <div class="wrap shell-head">
            <Breadcrumb />
            <SubNav :items="sections" label="统计分区" />
        </div>

        <div class="st-scope-wrap">
            <form class="wrap st-scope" @submit.prevent="apply">
                <div class="st-input st-input--field">
                    <Icon name="tag" :size="18" aria-hidden="true" />
                    <input
                        v-model.trim="form.field"
                        name="field"
                        aria-label="领域代码"
                        placeholder="领域代码"
                        autocomplete="off"
                        spellcheck="false"
                        required
                    />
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
                    <button type="submit" class="st-search" :disabled="!form.field || invalidYears">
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

            <div v-if="applied.field" class="wrap st-applied">
                <ul class="st-applied-list" aria-label="当前范围">
                    <li><Chip plain icon="tag" :label="applied.field" /></li>
                    <li>
                        <Chip
                            plain
                            icon="calendar"
                            :label="`${applied.yearFrom ?? '不限'}–${applied.yearTo ?? '不限'}`"
                        />
                    </li>
                    <li v-if="applied.institutionId">
                        <Chip plain icon="building" :label="`机构 ${applied.institutionId}`" />
                    </li>
                    <li v-if="applied.scholar">
                        <Chip plain icon="user" :label="`学者 ${applied.scholar}`" />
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

        <RouterView />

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