<script setup lang="ts">
import { ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import { api } from '@/api/client'
import { usePanel } from '@/api/usePanel'
import type { OutputType } from '@/api/contract'
import { typeLabel, formatRelatedDate } from '@/api/format'
import ActionButton from './ActionButton.vue'

/** 保留服务端时间顺序与日期精度，未知日期单列。 */
const props = defineProps<{ id: string }>()
const type = ref<OutputType | ''>('')
const timeline = usePanel(api.getScholarTimeline)
const page = ref(1)
function load(number: number) {
    page.value = number
    void timeline.load(props.id, number, type.value || undefined)
}
watch(type, () => load(1), { immediate: true })
</script>

<template>
    <div class="section-heading">
        <h2>成果时间线</h2>
        <label>成果类型
            <select v-model="type">
                <option value="">全部类型</option>
                <option v-for="key in (['paper','patent','project','award'] as const)" :key="key" :value="key">{{ typeLabel(key) }}</option>
            </select>
        </label>
    </div>
    <p v-if="timeline.loading" role="status">正在读取时间线…</p>
    <p v-else-if="timeline.message" role="alert">{{ timeline.message }}
        <ActionButton text="重试" size="xs" @click="load(page)" />
    </p>
    <template v-else-if="timeline.data">
        <p v-if="!timeline.data.total">暂无符合条件的公开成果。</p>
        <template v-for="unknown in [false, true]" :key="String(unknown)">
            <h3 v-if="unknown && timeline.data.items.some(row => row.relatedDate.precision === 'unknown')">日期未知</h3>
            <p v-for="row in timeline.data.items.filter(row => (row.relatedDate.precision === 'unknown') === unknown)"
                :key="row.id" class="snapshot-meta">
                <span v-if="!unknown">{{ formatRelatedDate(row.relatedDate) }} · </span>{{ typeLabel(row.type) }} ·
                <RouterLink class="text-link" :to="'/outputs/' + row.id">{{ row.title }}</RouterLink>
            </p>
        </template>
        <div v-if="timeline.data.total > timeline.data.size" class="section-heading">
            <ActionButton text="上一页" :disabled="page === 1" @click="load(page - 1)" />
            第 {{ page }} 页 · 共 {{ timeline.data.total }} 项
            <ActionButton text="下一页" :disabled="page * timeline.data.size >= timeline.data.total" @click="load(page + 1)" />
        </div>
    </template>
</template>
