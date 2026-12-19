<script setup lang="ts">
/**
 * 门户完善度缺项清单：只列缺失字段、未关联成果与缺少来源，不转换为评分、排名或百分比。
 * targetId 用于跳转维护目标；类别与字段标签仅作展示映射。
 */
import type { ApiError } from '@/api/client'
import type { CompletenessItem, CompletenessKind } from '@/api/contract'
import ActionButton from '@/components/ActionButton.vue'
import StatePanel from '@/components/StatePanel.vue'

defineProps<{
    items: CompletenessItem[]
    status: 'idle' | 'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'
    error?: ApiError | null
}>()

const emit = defineEmits<{ retry: []; action: [item: CompletenessItem] }>()

const KIND_LABEL: Record<CompletenessKind, string> = {
    missingField: '缺失字段',
    unlinkedOutput: '未关联成果',
    missingSource: '缺少来源追溯',
}

const FIELD_LABEL: Record<string, string> = {
    name: '姓名',
    orcid: 'ORCID',
    researchFields: '研究领域',
}

function fieldLabel(field: string | null): string {
    if (!field) return '—'
    return FIELD_LABEL[field] ?? field
}
</script>
<template>
    <div class="completeness-panel">
        <StatePanel v-if="status === 'idle'" kind="empty" title="尚未读取完善提示" message="点击下方按钮查看缺失项清单。" />
        <StatePanel v-else-if="status === 'loading'" kind="loading" title="正在读取完善提示" message="正在从网关读取缺失项。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看该门户完善度"
            message="完善提示只向有维护权限的已认领学者返回。" />
        <StatePanel v-else-if="status === 'notFound'" kind="empty" title="未找到学者档案"
            message="学者档案不存在或链接有误。" />
        <StatePanel v-else-if="status === 'error'" kind="error" title="完善提示暂时不可用"
            :message="`${error?.message ?? '请求失败'}（traceId: ${error?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="emit('retry')" />
        </StatePanel>
        <StatePanel v-else-if="items.length === 0" kind="empty" title="暂无缺失项" message="当前门户资料、关联成果与来源追溯均未发现缺失项。" />
        <ul v-else class="maintenance-list">
            <li v-for="(item, index) in items" :key="`${item.kind}-${item.field ?? ''}-${item.targetId ?? index}`">
                <span class="tag">{{ KIND_LABEL[item.kind] }}</span>
                <span v-if="item.kind === 'missingField'">{{ fieldLabel(item.field) }}</span>
                <span v-else>{{ item.targetId ? `目标 #${item.targetId}` : '目标未提供' }}</span>
                <button class="text-button" type="button" @click="emit('action', item)">去补齐</button>
            </li>
        </ul>
    </div>
</template>
