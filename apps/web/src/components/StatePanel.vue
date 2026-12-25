<script setup lang="ts">
import { computed } from 'vue'

import EmptyArt from './EmptyArt.vue'
import SkeletonBlock from './SkeletonBlock.vue'

/**
 * 页面状态块：加载、空态、错误、无权限共用一种外形，避免各页各写一套。
 * 图形使用自绘空状态插画，加载时用骨架占位并保留标题文本。
 * role 由 kind 决定：错误与无权限使用 alert，其余使用 status。
 */
const props = withDefaults(
    defineProps<{
        kind: 'loading' | 'empty' | 'error' | 'forbidden'
        title: string
        message?: string
        /** 覆盖默认空状态图形，例如检索无结果使用 search */
        art?: 'empty' | 'search' | 'error' | 'forbidden' | 'offline'
    }>(),
    { message: undefined, art: undefined },
)

const artKind = computed(() => {
    if (props.art) return props.art
    if (props.kind === 'error') return 'error'
    if (props.kind === 'forbidden') return 'forbidden'
    return 'empty'
})

const EYEBROW: Record<'loading' | 'empty' | 'error' | 'forbidden', string> = {
    loading: 'LOADING',
    empty: 'NO RECORDS',
    error: 'REQUEST FAILED',
    forbidden: 'ACCESS DENIED',
}
</script>

<template>
    <div
        class="empty-state"
        :class="`is-${kind}`"
        :role="kind === 'error' || kind === 'forbidden' ? 'alert' : 'status'"
        :aria-busy="kind === 'loading'"
    >
        <SkeletonBlock v-if="kind === 'loading'" class="state-loading" variant="text" :count="3" :label="title" />
        <EmptyArt v-else class="state-art" :kind="artKind" :size="88" />
        <span class="eyebrow">{{ EYEBROW[kind] }}</span>
        <h2>{{ title }}</h2>
        <p v-if="message">{{ message }}</p>
        <slot />
    </div>
</template>

<style scoped>
.state-art {
    margin-bottom: var(--asp-space-1);
}

.state-loading {
    width: min(100%, 280px);
    margin-bottom: var(--asp-space-2);
}
</style>