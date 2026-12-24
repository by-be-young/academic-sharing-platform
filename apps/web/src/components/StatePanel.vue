<script setup lang="ts">
/**
 * 页面状态块：加载、空态、错误、无权限共用一种外形，避免各页各写一套。
 * role 由调用方按语义传入，错误与无权限使用 alert，其余使用 status。
 */
defineProps<{
    kind: 'loading' | 'empty' | 'error' | 'forbidden'
    title: string
    message?: string
    symbol?: string
}>()
</script>
<template>
    <div class="empty-state" :role="kind === 'error' || kind === 'forbidden' ? 'alert' : 'status'"
        :aria-busy="kind === 'loading'">
        <span v-if="kind === 'loading'" class="loading-track" aria-hidden="true"><i /></span>
        <span v-else class="empty-symbol" aria-hidden="true">{{
            symbol ?? (kind === 'forbidden' ? '⛔' : kind === 'error' ? '!' : '∅')
        }}</span>
        <span class="eyebrow">{{
            kind === 'loading'
                ? 'LOADING'
                : kind === 'forbidden'
                  ? 'ACCESS DENIED'
                  : kind === 'error'
                    ? 'REQUEST FAILED'
                    : 'NO RECORDS'
        }}</span>
        <h2>{{ title }}</h2>
        <p v-if="message">{{ message }}</p>
        <slot />
    </div>
</template>
