<script setup lang="ts">
import { computed } from 'vue'

/**
 * 学者缩写圈：用姓名首字或拉丁缩写代替无来源的头像图片。
 * 纯装饰图形，姓名由相邻标题或档案卡给出；默认 aria-hidden。
 */
const props = withDefaults(defineProps<{ name: string; size?: 'sm' | 'md' | 'lg' }>(), { size: 'md' })

const initials = computed(() => {
    const clean = props.name.trim()
    if (!clean) return '—'
    if (/^[\u4e00-\u9fff]/.test(clean)) return clean.slice(0, 1)
    const latin = clean.split(/\s+/).map((part) => part[0] ?? '').join('').slice(0, 2).toUpperCase()
    return latin || clean.slice(0, 1)
})
</script>

<template>
    <span class="avatar-circle" :class="`is-${size}`" aria-hidden="true">{{ initials }}</span>
</template>

<style scoped>
.avatar-circle {
    display: inline-grid;
    place-items: center;
    flex-shrink: 0;
    width: 48px;
    height: 48px;
    border: 1.5px solid var(--arc-avatar-border, var(--asp-line-strong));
    border-radius: var(--asp-radius-circle);
    background: var(--arc-avatar-bg, var(--asp-panel));
    color: var(--arc-avatar-fg, var(--asp-ink));
    font-family: var(--asp-font-sans);
    font-size: 20px;
    font-weight: 700;
    line-height: 1;
    user-select: none;
}

.avatar-circle.is-sm {
    width: 32px;
    height: 32px;
    font-size: 14px;
}

.avatar-circle.is-lg {
    width: 76px;
    height: 76px;
    font-size: 32px;
    border-width: 2px;
}
</style>