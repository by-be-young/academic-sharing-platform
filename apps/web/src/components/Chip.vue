<script setup lang="ts">
import Icon from './Icon.vue'
import type { IconName } from './icons'

/**
 * 筛选芯片：把「类型 + 计数」压缩成一行，替代说明文字。
 * 切换型使用 aria-pressed；带移除按钮时拆成两个并列按钮，避免嵌套按钮。
 */
withDefaults(
    defineProps<{
        label: string
        count?: number | string
        icon?: IconName
        /** 切换型的选中态 */
        pressed?: boolean
        /** 是否提供移除按钮 */
        removable?: boolean
        disabled?: boolean
        /** 静态展示：不渲染按钮，只作为标记 */
        plain?: boolean
    }>(),
    { pressed: false, removable: false, disabled: false, plain: false },
)

const emit = defineEmits<{ toggle: []; remove: [] }>()
</script>

<template>
    <span v-if="plain" class="chip is-static" :title="label">
        <Icon v-if="icon" :name="icon" :size="16" />
        <span class="chip-label">{{ label }}</span>
        <span v-if="count !== undefined" class="chip-count mono">{{ count }}</span>
    </span>

    <span v-else class="chip" :class="{ 'is-pressed': pressed }">
        <button
            type="button"
            class="chip-main"
            :aria-pressed="pressed"
            :title="label"
            :disabled="disabled"
            @click="emit('toggle')"
        >
            <Icon v-if="icon" :name="icon" :size="16" />
            <span class="chip-label">{{ label }}</span>
            <span v-if="count !== undefined" class="chip-count mono">{{ count }}</span>
        </button>
        <button
            v-if="removable"
            type="button"
            class="chip-remove"
            :aria-label="`移除 ${label}`"
            :disabled="disabled"
            @click="emit('remove')"
        >
            <Icon name="close" :size="16" />
        </button>
    </span>
</template>

<style scoped>
.chip {
    display: inline-flex;
    align-items: center;
    max-width: 100%;
    min-height: var(--asp-chip-h);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
    color: var(--asp-ink);
    font-size: var(--asp-fs-meta);
}

.chip.is-static {
    gap: var(--asp-space-1);
    padding: 0 var(--asp-space-2);
}

.chip.is-pressed {
    background: var(--asp-ink);
    border-color: var(--asp-ink);
    color: var(--asp-paper);
}

.chip-main {
    display: inline-flex;
    align-items: center;
    gap: var(--asp-space-1);
    min-width: 0;
    min-height: calc(var(--asp-chip-h) - 2px);
    padding: 0 var(--asp-space-2);
    background: transparent;
    border: 0;
    border-radius: var(--asp-radius-pill);
    color: inherit;
}

.chip-main:hover:not(:disabled) {
    text-decoration: underline;
    text-underline-offset: 0.25em;
}

.chip-main:focus-visible,
.chip-remove:focus-visible {
    outline: 2px solid var(--asp-signal);
    outline-offset: 1px;
}

.chip-label {
    flex: 0 1 auto;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
}

.chip-count {
    flex-shrink: 0;
    font-size: var(--asp-fs-nano);
    opacity: 0.75;
}

.chip-remove {
    display: inline-grid;
    place-items: center;
    min-height: calc(var(--asp-chip-h) - 2px);
    padding: 0 var(--asp-space-1);
    background: transparent;
    border: 0;
    border-left: 1px solid currentColor;
    border-radius: 0 var(--asp-radius-pill) var(--asp-radius-pill) 0;
    color: inherit;
    opacity: 0.75;
}

.chip-remove:hover:not(:disabled) {
    opacity: 1;
}
</style>
