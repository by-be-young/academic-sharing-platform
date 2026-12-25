<script setup lang="ts">
import Icon from './Icon.vue'
import type { TimelineEntry } from './ui-types'

/**
 * 时间轴：用于署名顺序、来源采集、认领申请流转等有序记录。
 * 节点与连接线由列表自身绘制，条目内容可由 item 插槽覆盖并保留同样的缩进。
 * 连接线为下一项预留固定下边距，条目增减不改变节点尺寸。
 */
withDefaults(
    defineProps<{
        items: readonly TimelineEntry[]
        label: string
        /** 紧凑模式：缩小节点与下边距，用于来源追溯等长列表 */
        dense?: boolean
    }>(),
    { dense: false },
)
</script>

<template>
    <ol class="timeline-rail" :class="{ 'is-dense': dense }" :aria-label="label">
        <li
            v-for="(item, index) in items"
            :key="item.key"
            class="timeline-item"
            :class="`is-${item.tone ?? 'ink'}`"
        >
            <span class="timeline-marker" aria-hidden="true">
                <Icon v-if="item.icon" :name="item.icon" :size="dense ? 16 : 16" />
                <span v-else class="timeline-dot" />
            </span>
            <div class="timeline-body">
                <slot name="item" :item="item" :index="index">
                    <p class="timeline-title">{{ item.title }}</p>
                    <p v-if="item.meta" class="timeline-meta">{{ item.meta }}</p>
                </slot>
            </div>
        </li>
    </ol>
</template>

<style scoped>
.timeline-rail {
    display: grid;
    margin: 0;
    padding: 0;
    list-style: none;
}

.timeline-item {
    position: relative;
    display: grid;
    grid-template-columns: 28px minmax(0, 1fr);
    column-gap: var(--asp-space-2);
    padding-bottom: var(--asp-space-3);
}

.timeline-item:last-child {
    padding-bottom: 0;
}

.timeline-item:not(:last-child)::before {
    content: '';
    position: absolute;
    top: 28px;
    bottom: 0;
    left: 13px;
    width: 2px;
    background: var(--arc-rail-line, var(--asp-line));
}

.timeline-marker {
    position: relative;
    z-index: 1;
    display: grid;
    place-items: center;
    width: 28px;
    height: 28px;
    border: 1.5px solid var(--arc-timeline-border, var(--asp-line-strong));
    border-radius: var(--asp-radius-circle);
    background: var(--arc-timeline-bg, var(--asp-panel));
    color: var(--arc-ink, var(--asp-ink));
}

.timeline-dot {
    width: 6px;
    height: 6px;
    border-radius: var(--asp-radius-circle);
    background: currentColor;
}

.timeline-item.is-signal .timeline-marker {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    border-color: var(--asp-signal-ink);
}

.timeline-item.is-muted .timeline-marker {
    border-color: var(--arc-rail-line, var(--asp-line));
    color: var(--arc-muted, var(--asp-ink-muted));
}

.timeline-item.is-success .timeline-marker {
    border-color: var(--asp-success);
    color: var(--asp-success);
}

.timeline-item.is-danger .timeline-marker {
    border-color: var(--asp-danger);
    color: var(--asp-danger);
}

.timeline-item.is-info .timeline-marker {
    border-color: var(--asp-info);
    color: var(--asp-info);
}

.timeline-body {
    min-width: 0;
    padding-top: 2px;
}

.timeline-title {
    margin: 0;
    font-size: var(--asp-fs-sub);
    font-weight: 600;
    line-height: 1.5;
    overflow-wrap: anywhere;
}

.timeline-meta {
    margin: 2px 0 0;
    color: var(--arc-muted, var(--asp-ink-muted));
    font-size: var(--asp-fs-meta);
    line-height: 1.5;
    overflow-wrap: anywhere;
}

.timeline-rail.is-dense .timeline-item {
    padding-bottom: var(--asp-space-2);
}

.timeline-rail.is-dense .timeline-item:not(:last-child)::before {
    top: 24px;
}

.timeline-rail.is-dense .timeline-marker {
    width: 24px;
    height: 24px;
}

.timeline-rail.is-dense .timeline-item:not(:last-child)::before {
    left: 11px;
}

.timeline-rail.is-dense .timeline-item {
    grid-template-columns: 24px minmax(0, 1fr);
}
</style>