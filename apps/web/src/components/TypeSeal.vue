<script setup lang="ts">
import { computed } from 'vue'

import type { OutputType } from '@/api/contract'
import { typeLabel } from '@/api/format'

import Icon from './Icon.vue'
import type { IconName } from './icons'

/**
 * 成果类型方章：墨底图标 + 类型名，代替散落的「论文 / 专利」文字标签。
 * compact 只保留方章，类型名降为辅助技术可读文本，供密集列表使用。
 */
const props = withDefaults(defineProps<{ type: OutputType; compact?: boolean }>(), { compact: false })

const ICON: Record<OutputType, IconName> = {
    paper: 'paper',
    patent: 'patent',
    project: 'project',
    award: 'award',
}

const icon = computed<IconName>(() => ICON[props.type] ?? 'file')
const label = computed(() => typeLabel(props.type))
</script>

<template>
    <span class="type-seal" :class="{ 'is-compact': compact }" :title="compact ? label : undefined">
        <span class="type-seal-glyph" aria-hidden="true">
            <Icon :name="icon" :size="compact ? 16 : 20" />
        </span>
        <span class="type-seal-label" :class="{ 'sr-only': compact }">{{ label }}</span>
    </span>
</template>

<style scoped>
.type-seal {
    display: inline-flex;
    align-items: center;
    flex-shrink: 0;
    height: 26px;
    border: 1px solid var(--arc-line, var(--asp-line-strong));
    border-radius: var(--asp-radius-sm);
    background: var(--arc-seal-bg, var(--asp-panel));
    color: var(--arc-seal-fg, var(--asp-ink));
    line-height: 1;
    white-space: nowrap;
}

.type-seal-glyph {
    display: grid;
    place-items: center;
    width: 26px;
    height: 24px;
    margin: -1px 0 -1px -1px;
    background: var(--arc-seal-glyph-bg, var(--asp-ink));
    color: var(--arc-seal-glyph-fg, var(--asp-panel));
}

.type-seal-label {
    padding: 0 var(--asp-space-1) 0 6px;
    font-size: 12px;
    font-weight: 600;
    letter-spacing: 0.04em;
}

.type-seal.is-compact {
    width: 26px;
}
</style>