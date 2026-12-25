<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'

import { api } from '@/api/client'
import type { OutputSummary, OutputType } from '@/api/contract'
import { formatRelatedDate, typeLabel } from '@/api/format'
import { usePanel } from '@/api/usePanel'

import ActionButton from './ActionButton.vue'
import Chip from './Chip.vue'
import Icon from './Icon.vue'
import SkeletonBlock from './SkeletonBlock.vue'
import StatePanel from './StatePanel.vue'
import TypeSeal from './TypeSeal.vue'
import type { IconName } from './icons'

/**
 * 学者成果时间线：保留服务端时间顺序与日期精度，未知日期单列在末尾。
 * 类型筛选改为带类型图标的芯片；每行由年份加节点、方章、标题与日期组成，链接走规范路由。
 */
const props = defineProps<{ id: string }>()

const TYPES: Array<{ value: OutputType; icon: IconName }> = [
    { value: 'paper', icon: 'paper' },
    { value: 'patent', icon: 'patent' },
    { value: 'project', icon: 'project' },
    { value: 'award', icon: 'award' },
]

const type = ref<OutputType | ''>('')
const timeline = usePanel(api.getScholarTimeline)
const page = ref(1)
const known = computed(() => (timeline.data?.items ?? []).filter((row) => row.relatedDate.precision !== 'unknown'))
const unknown = computed(() => (timeline.data?.items ?? []).filter((row) => row.relatedDate.precision === 'unknown'))
const totalPages = computed(() => {
    if (!timeline.data) return 1
    return Math.max(1, Math.ceil(timeline.data.total / timeline.data.size))
})

function load(number: number): void {
    page.value = number
    void timeline.load(props.id, number, type.value || undefined)
}

function toggleType(value: OutputType): void {
    type.value = type.value === value ? '' : value
}

/** 年份取日期值前四位；精度为未知时不补造年份。 */
function yearLabel(row: OutputSummary): string {
    if (row.relatedDate.precision === 'unknown' || !row.relatedDate.value) return '—'
    return row.relatedDate.value.slice(0, 4)
}

watch(type, () => load(1), { immediate: true })
</script>

<template>
    <div class="arc-timeline-block">
        <div class="arc-timeline-filter" role="group" aria-label="按成果类型筛选时间线">
            <Chip label="全部" icon="archive" :pressed="type === ''" @toggle="type = ''" />
            <Chip
                v-for="option in TYPES"
                :key="option.value"
                :label="typeLabel(option.value)"
                :icon="option.icon"
                :pressed="type === option.value"
                @toggle="toggleType(option.value)"
            />
        </div>

        <SkeletonBlock v-if="timeline.loading" variant="row" :count="4" label="正在读取时间线" />
        <StatePanel
            v-else-if="timeline.message"
            kind="error"
            title="时间线暂时不可用"
            :message="timeline.message"
        >
            <ActionButton text="重试" size="sm" @click="load(page)" />
        </StatePanel>
        <StatePanel
            v-else-if="timeline.data && !timeline.data.total"
            kind="empty"
            art="search"
            title="暂无符合条件的成果"
            message="换一个成果类型，或查看全部类型。"
        />
        <template v-else-if="timeline.data">
            <ol class="arc-timeline" aria-label="成果时间线">
                <li v-for="row in known" :key="row.id" class="arc-timeline-row">
                    <span class="arc-timeline-year mono" aria-hidden="true">{{ yearLabel(row) }}</span>
                    <span class="arc-timeline-node" aria-hidden="true" />
                    <RouterLink class="arc-timeline-link" :to="{ name: 'output-detail', params: { id: row.id } }">
                        <TypeSeal :type="row.type" compact />
                        <span class="arc-timeline-title">{{ row.title }}</span>
                        <span class="arc-timeline-date mono">{{ formatRelatedDate(row.relatedDate) }}</span>
                    </RouterLink>
                </li>
                <li v-if="unknown.length" class="arc-timeline-divider">
                    <span class="eyebrow">DATE UNKNOWN</span>
                    <span>日期未知</span>
                </li>
                <li v-for="row in unknown" :key="row.id" class="arc-timeline-row is-unknown">
                    <span class="arc-timeline-year mono" aria-hidden="true">—</span>
                    <span class="arc-timeline-node" aria-hidden="true" />
                    <RouterLink class="arc-timeline-link" :to="{ name: 'output-detail', params: { id: row.id } }">
                        <TypeSeal :type="row.type" compact />
                        <span class="arc-timeline-title">{{ row.title }}</span>
                        <span class="arc-timeline-date mono">{{ formatRelatedDate(row.relatedDate) }}</span>
                    </RouterLink>
                </li>
            </ol>

            <footer v-if="timeline.data.total > timeline.data.size" class="arc-timeline-pager">
                <p class="arc-pager-info">
                    <span>第 <strong class="mono">{{ page }}</strong> / {{ totalPages }} 页</span>
                    <span>共 <strong class="mono">{{ timeline.data.total }}</strong> 项</span>
                </p>
                <nav class="arc-pager-nav" aria-label="时间线分页">
                    <button
                        type="button"
                        class="arc-page-btn"
                        :disabled="page === 1"
                        aria-label="上一页"
                        @click="load(page - 1)"
                    >
                        <Icon name="back" :size="16" />
                    </button>
                    <button
                        type="button"
                        class="arc-page-btn"
                        :disabled="page * timeline.data.size >= timeline.data.total"
                        aria-label="下一页"
                        @click="load(page + 1)"
                    >
                        <Icon name="forward" :size="16" />
                    </button>
                </nav>
            </footer>
        </template>
    </div>
</template>