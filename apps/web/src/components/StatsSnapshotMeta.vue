<script setup lang="ts">
/**
 * 统计快照口径元信息：页面 06 各面板共用，范围、口径、数据时间与模拟标记必须靠近图表可见。
 * 快照为 null 时只显示状态，不补造时间或数值。
 */
import type { SnapshotMeta, StatsDataStatus, StatsState } from '@/api/contract'
import { formatAsOf } from '@/api/format'

defineProps<{
    meta: SnapshotMeta | null
    state: StatsState
    dataStatus?: StatsDataStatus | null
}>()

const STATE_LABEL: Record<StatsState, string> = {
    ready: '快照可用',
    refreshing: '刷新中',
    refresh_failed: '刷新失败',
    not_generated: '尚未生成',
}
</script>
<template>
    <div class="snapshot-meta mono" :data-state="state">
        <template v-if="meta">
            <span>快照 {{ meta.snapshotId }}</span> · <span>口径 {{ meta.metricVersion }}</span> ·
            <span>数据截至 {{ formatAsOf(meta.dataAsOf) }}</span> ·
            <span>生成于 {{ formatAsOf(meta.generatedAt) }}</span> ·
            <span>
                范围 领域={{ meta.scope.field ?? '—' }} 年份={{ meta.scope.yearFrom ?? '—' }}–{{
                    meta.scope.yearTo ?? '—'
                }}
                机构={{ meta.scope.institutionId ?? '—' }}
            </span>
            · <span>{{ STATE_LABEL[state] }}</span>
            <span v-if="dataStatus === 'no_data'"> · 当前范围无数据（no_data）</span>
            <span v-if="meta.isMock" class="tag">模拟数据 isMock</span>
        </template>
        <template v-else>
            <span>{{ STATE_LABEL[state] }} · 当前没有可用快照</span>
        </template>
    </div>
</template>
