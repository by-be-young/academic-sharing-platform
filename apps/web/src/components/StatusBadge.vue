<script setup lang="ts">
import Icon from './Icon.vue'
import type { IconName } from './icons'
import type { StatusTone } from './ui-types'

/**
 * 状态徽章：图标 + 短词表达认领、板块与材料状态，替代括号说明。
 * 颜色只承担语义：success / danger / info 为三种功能色，signal 仅用于主信号。
 * 文字始终保留，颜色不承担唯一提示。
 */
withDefaults(
    defineProps<{
        label: string
        tone?: StatusTone
        icon?: IconName
        size?: 'sm' | 'md'
    }>(),
    { tone: 'neutral', icon: undefined, size: 'sm' },
)
</script>

<template>
    <span class="status-badge" :class="[`is-${tone}`, `is-${size}`]">
        <Icon v-if="icon" :name="icon" :size="size === 'md' ? 20 : 16" />
        <span class="status-badge-label">{{ label }}</span>
    </span>
</template>

<style scoped>
.status-badge {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    flex-shrink: 0;
    height: 24px;
    padding: 0 var(--asp-space-1);
    border: 1px solid var(--arc-badge-border, var(--asp-line));
    border-radius: var(--asp-radius-sm);
    background: var(--arc-badge-bg, transparent);
    color: var(--arc-badge-fg, var(--asp-ink-muted));
    font-size: 12px;
    font-weight: 600;
    line-height: 1;
    white-space: nowrap;
}

.status-badge.is-md {
    height: 28px;
    padding: 0 10px;
    font-size: var(--asp-fs-meta);
}

.status-badge.is-success {
    --arc-badge-fg: var(--asp-success);
    --arc-badge-border: var(--asp-success);
}

.status-badge.is-danger {
    --arc-badge-fg: var(--asp-danger);
    --arc-badge-border: var(--asp-danger);
}

.status-badge.is-info {
    --arc-badge-fg: var(--asp-info);
    --arc-badge-border: var(--asp-info);
}

.status-badge.is-signal {
    --arc-badge-fg: var(--asp-signal-ink);
    --arc-badge-border: var(--asp-signal);
    --arc-badge-bg: var(--asp-signal);
}

.status-badge.is-neutral {
    --arc-badge-fg: var(--arc-badge-neutral, var(--asp-ink-muted));
    --arc-badge-border: var(--arc-badge-neutral-border, var(--asp-line));
}
</style>