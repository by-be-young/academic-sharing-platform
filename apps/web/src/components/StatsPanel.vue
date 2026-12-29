<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
import { computed } from 'vue'
import type { Snapshot } from '@/api/statistics'
import { formatAsOf, shortSnapshotId } from '@/api/format'

import Icon from './Icon.vue'
import SkeletonBlock from './SkeletonBlock.vue'
import type { IconName } from './icons'

/**
 * 统计面板：统一的图标页头、快照元信息胶囊、骨架占位与状态条。
 * 重新查询时若面板保留上一份快照（keep 模式），渲染旧内容并标记「更新中」，不把面板整体清空。
 * 快照刷新失败但旧快照仍可用时只给中性胶囊，不再用整条红色告警压住数据；
 * 快照编号超过 12 字符时缩写显示，完整值保留在 title 中。
 */
const props = withDefaults(
    defineProps<{
        title: string
        method?: 'overview' | 'ranking' | 'network' | 'trends'
        panel: { loading: boolean; message: string; data?: Snapshot<unknown> }
        /** 页头图标，缺省为统计图标 */
        icon?: IconName
        /** 首次加载骨架形态，与面板内容外形接近 */
        variant?: 'chart' | 'row' | 'panel' | 'text'
    }>(),
    { icon: 'stats', variant: 'panel' },
)

const snapshotId = computed(() => props.panel.data?.snapshot?.meta.snapshotId ?? '')
const shortId = computed(() => shortSnapshotId(snapshotId.value))
const refreshing = computed(() => props.panel.data?.state === 'refreshing' && !!props.panel.data?.snapshot)
const stale = computed(() => props.panel.data?.state === 'refresh_failed' && !!props.panel.data?.snapshot)
</script>

<template>
    <section class="content-panel st-panel" :aria-label="title">
        <header class="st-panel-head">
            <span class="st-panel-glyph" aria-hidden="true"><Icon :name="icon" :size="20" /></span>
            <h2 class="st-panel-title">{{ title }}</h2>
            <MethodHelp v-if="method" :topic="method" />
            <span v-if="panel.loading && panel.data" class="st-panel-busy" role="status">
                <Icon name="refresh" :size="14" class="is-spin" aria-hidden="true" />
                <span>更新中</span>
            </span>
        </header>

        <p v-if="panel.message" class="st-alert" role="alert">
            <Icon name="warning" :size="16" aria-hidden="true" />
            <span>{{ panel.message }}</span>
        </p>
        <div
            v-if="panel.message && !panel.data && !panel.loading && $slots['error-help']"
            class="st-error-help"
        >
            <slot name="error-help" />
        </div>

        <div v-if="panel.loading && !panel.data" class="st-loading">
            <span class="sr-only" role="status">正在读取{{ title }}…</span>
            <SkeletonBlock
                :variant="variant"
                :count="variant === 'row' ? 5 : 3"
                :label="'正在读取' + title"
            />
        </div>

        <template v-else-if="panel.data">
            <span v-if="panel.loading" class="sr-only" role="status">正在读取{{ title }}…</span>

            <p v-if="!panel.data.snapshot" class="st-note is-empty" role="status">
                <Icon name="empty" :size="20" aria-hidden="true" />
                <span>空快照 · 尚未生成统计结果</span>
            </p>

            <template v-else>
                <ul class="st-meta" aria-label="快照信息">
                    <li v-if="panel.data.snapshot.meta.isMock" class="st-meta-item is-mock">
                        <Icon name="sample" :size="14" aria-hidden="true" />
                        <strong>模拟样本</strong>
                    </li>
                    <li class="st-meta-item">
                        <Icon name="calendar" :size="14" aria-hidden="true" />
                        <span>截至 {{ formatAsOf(panel.data.snapshot.meta.dataAsOf) }}</span>
                    </li>
                    <li class="st-meta-item">
                        <Icon name="tag" :size="14" aria-hidden="true" />
                        <span>口径 {{ panel.data.snapshot.meta.metricVersion }}</span>
                    </li>
                    <li class="st-meta-item">
                        <Icon name="database" :size="14" aria-hidden="true" />
                        <span aria-label="快照编号">
                            快照
                            <span class="mono" :title="snapshotId">{{ shortId }}</span>
                        </span>
                    </li>
                    <li
                        v-if="stale"
                        class="st-meta-item is-stale"
                        title="最新一次快照刷新未成功，当前展示上次可用快照"
                    >
                        <Icon name="warning" :size="14" aria-hidden="true" />
                        <span>沿用上次快照</span>
                    </li>
                    <li v-else-if="refreshing" class="st-meta-item is-updating" role="status">
                        <Icon name="refresh" :size="14" class="is-spin" aria-hidden="true" />
                        <span>快照刷新中</span>
                    </li>
                </ul>

                <p v-if="panel.data.snapshot.dataStatus === 'no_data'" class="st-note is-empty" role="status">
                    <Icon name="empty" :size="20" aria-hidden="true" />
                    <span>当前范围暂无数据</span>
                </p>
                <div v-else class="st-panel-body" :class="{ 'is-refreshing': panel.loading }">
                    <slot />
                </div>
            </template>
        </template>
    </section>
</template>