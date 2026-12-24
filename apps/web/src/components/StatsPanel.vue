<script setup lang="ts">
import type { Snapshot } from '@/api/statistics'
import { formatAsOf } from '@/api/format'

/** 刷新中或刷新失败仍呈现服务返回的上一份快照。 */
defineProps<{ title: string; panel: { loading: boolean; message: string; data?: Snapshot<unknown> } }>()
</script>

<template>
    <section class="content-panel" :aria-label="title">
        <h2>{{ title }}</h2>
        <p v-if="panel.loading" role="status">正在读取{{ title }}…</p>
        <p v-else-if="panel.message" role="alert">{{ panel.message }}</p>
        <template v-else-if="panel.data">
            <p v-if="panel.data.state === 'refresh_failed'" role="alert">快照刷新失败</p>
            <p v-if="panel.data.state === 'refreshing'" role="status">快照刷新中</p>
            <p v-if="!panel.data.snapshot" role="status">空快照 · 尚未生成统计结果</p>
            <template v-else>
                <p class="snapshot-meta">
                    <strong v-if="panel.data.snapshot.meta.isMock">模拟样本 · </strong>
                    截至 {{ formatAsOf(panel.data.snapshot.meta.dataAsOf) }} · 口径 {{ panel.data.snapshot.meta.metricVersion }}
                    · 快照 {{ panel.data.snapshot.meta.snapshotId }}
                </p>
                <p v-if="panel.data.snapshot.dataStatus === 'no_data'" role="status">当前范围暂无数据</p>
                <slot v-else />
            </template>
        </template>
    </section>
</template>
