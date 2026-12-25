<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import Icon from './Icon.vue'
import type { SubNavItem } from './ui-types'

/**
 * 子页面导航：按分区或模块切换子页面，链接可直接打开与后退。
 * pill 用于档案分区的互斥切换，tabs 用于工作台模块；
 * 选中态用反相底或信号黄下划线表达，不做颜色渐变动画。
 */
const props = withDefaults(
    defineProps<{
        items: readonly SubNavItem[]
        /** 导航的无障碍名称 */
        label: string
        variant?: 'pill' | 'tabs'
    }>(),
    { variant: 'pill' },
)

const route = useRoute()
const current = computed(() => String(route.name ?? ''))

function isActive(item: SubNavItem): boolean {
    return (item.match ?? [item.to.name]).includes(current.value)
}

function ariaCurrent(item: SubNavItem): 'page' | 'true' | undefined {
    if (item.to.name === current.value) return 'page'
    return isActive(item) ? 'true' : undefined
}
</script>

<template>
    <nav class="subnav" :class="`is-${props.variant}`" :aria-label="props.label">
        <RouterLink
            v-for="item in props.items"
            :key="item.to.name"
            class="subnav-item"
            :class="{ 'is-active': isActive(item) }"
            :to="item.to"
            :aria-current="ariaCurrent(item)"
        >
            <Icon v-if="item.icon" :name="item.icon" :size="props.variant === 'tabs' ? 16 : 20" />
            <span class="subnav-label">{{ item.label }}</span>
        </RouterLink>
    </nav>
</template>

<style scoped>
.subnav {
    display: flex;
    flex-wrap: wrap;
    max-width: 100%;
    min-width: 0;
}

.subnav-item {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: var(--asp-space-1);
    min-width: 0;
    min-height: 44px;
    color: var(--asp-ink-muted);
}

.subnav-label {
    flex: 0 1 auto;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.subnav-item:focus-visible {
    outline: 2px solid var(--asp-signal);
    outline-offset: -2px;
}

/* pill：互斥分区切换，沿用分段控件的容器与选中表达；外壳为栅格时按内容宽度收缩 */
.subnav.is-pill {
    display: inline-flex;
    justify-self: start;
    gap: 2px;
    padding: 3px;
    background: var(--asp-sunken);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
}

.subnav.is-pill .subnav-item {
    min-height: calc(var(--asp-segment-h) - 8px);
    padding: 0 var(--asp-space-2);
    border-radius: var(--asp-radius-pill);
    font-size: var(--asp-fs-sub);
}

.subnav.is-pill .subnav-item:hover:not(.is-active) {
    color: var(--asp-ink);
}

.subnav.is-pill .subnav-item.is-active {
    background: var(--asp-ink);
    color: var(--asp-paper);
}

/* tabs：工作台模块，信号黄下划线表达当前模块 */
.subnav.is-tabs {
    gap: var(--asp-space-3);
    border-bottom: 1px solid var(--asp-line);
}

.subnav.is-tabs .subnav-item {
    padding-block: var(--asp-space-1);
    border-bottom: var(--asp-progress-h) solid transparent;
    font-size: var(--asp-fs-nav);
    font-weight: 650;
}

.subnav.is-tabs .subnav-item:hover:not(.is-active) {
    color: var(--asp-ink);
}

.subnav.is-tabs .subnav-item.is-active {
    color: var(--asp-ink);
    border-bottom-color: var(--asp-signal);
}

@media (max-width: 600px) {
    .subnav.is-tabs {
        gap: var(--asp-space-2);
    }

    .subnav.is-tabs .subnav-item {
        font-size: var(--asp-fs-meta);
    }
}
</style>
