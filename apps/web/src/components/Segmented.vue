<script setup lang="ts">
import { computed } from 'vue'

import Icon from './Icon.vue'
import type { SegmentedOption } from './ui-types'

/**
 * 分段控件：单选一组互斥视图或类型，滑块只做 transform 位移，切换时不改变布局。
 * 语义使用 radiogroup，方向键在未禁用选项间循环切换。
 * 选项超过四个或窄屏放不下时改用下拉选择，避免标签被截断。
 */
const props = withDefaults(
    defineProps<{
        modelValue: string
        options: readonly SegmentedOption[]
        /** 分组的无障碍名称 */
        label: string
        size?: 'sm' | 'md'
        /** 是否铺满容器宽度 */
        block?: boolean
    }>(),
    { size: 'md', block: false },
)

const emit = defineEmits<{ 'update:modelValue': [value: string] }>()

const buttonEls: (HTMLButtonElement | null)[] = []

const activeIndex = computed(() => {
    const index = props.options.findIndex((option) => option.value === props.modelValue)
    return index < 0 ? 0 : index
})

const thumbStyle = computed(() => ({
    transform: `translateX(${activeIndex.value * 100}%)`,
    width: `calc((100% - 6px) / ${Math.max(1, props.options.length)})`,
}))

function setButton(el: unknown, index: number): void {
    buttonEls[index] = (el as HTMLButtonElement | null) ?? null
}

function select(option: SegmentedOption): void {
    if (option.disabled || option.value === props.modelValue) return
    emit('update:modelValue', option.value)
}

function move(step: number): void {
    const total = props.options.length
    if (!total) return
    let index = activeIndex.value
    for (let tried = 0; tried < total; tried += 1) {
        index = (index + step + total) % total
        const option = props.options[index]
        if (!option.disabled) {
            select(option)
            buttonEls[index]?.focus()
            return
        }
    }
}

function onKeydown(event: KeyboardEvent): void {
    if (event.key === 'ArrowRight' || event.key === 'ArrowDown') {
        event.preventDefault()
        move(1)
    } else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') {
        event.preventDefault()
        move(-1)
    }
}
</script>

<template>
    <div
        class="segmented"
        :class="[`is-${size}`, { 'is-block': block }]"
        role="radiogroup"
        :aria-label="label"
        @keydown="onKeydown"
    >
        <span class="segmented-thumb" :style="thumbStyle" aria-hidden="true" />
        <button
            v-for="(option, index) in options"
            :key="option.value"
            :ref="(el) => setButton(el, index)"
            type="button"
            role="radio"
            class="segmented-item"
            :class="{ 'is-active': option.value === modelValue }"
            :aria-checked="option.value === modelValue"
            :tabindex="index === activeIndex ? 0 : -1"
            :title="option.label"
            :disabled="option.disabled"
            @click="select(option)"
        >
            <Icon v-if="option.icon" :name="option.icon" :size="size === 'sm' ? 16 : 20" />
            <span class="segmented-label">{{ option.label }}</span>
            <span v-if="option.count !== undefined" class="segmented-count mono">{{ option.count }}</span>
        </button>
    </div>
</template>

<style scoped>
.segmented {
    position: relative;
    display: inline-grid;
    grid-auto-flow: column;
    grid-auto-columns: minmax(0, 1fr);
    align-items: center;
    /* 窄屏可收缩：作为 flex 或 grid 子项时不被 min-content 撑开 */
    min-width: 0;
    max-width: 100%;
    padding: 3px;
    background: var(--asp-sunken);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
}

.segmented.is-block {
    display: grid;
    width: 100%;
}

.segmented-thumb {
    position: absolute;
    inset: 3px auto 3px 3px;
    background: var(--asp-ink);
    border-radius: var(--asp-radius-pill);
    transition: transform var(--asp-dur-base) var(--asp-ease-standard);
    pointer-events: none;
}

.segmented-item {
    position: relative;
    z-index: 1;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: var(--asp-space-1);
    min-width: 0;
    min-height: calc(var(--asp-segment-h) - 8px);
    padding: 0 var(--asp-space-2);
    background: transparent;
    border: 0;
    border-radius: var(--asp-radius-pill);
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-sub);
    white-space: nowrap;
    overflow: hidden;
}

.segmented.is-sm .segmented-item {
    min-height: 32px;
    font-size: var(--asp-fs-meta);
}

.segmented-item.is-active {
    color: var(--asp-paper);
}

.segmented-item:hover:not(.is-active):not(:disabled) {
    color: var(--asp-ink);
}

.segmented-item:focus-visible {
    outline: 2px solid var(--asp-signal);
    outline-offset: -2px;
}

.segmented-label {
    flex: 0 1 auto;
    min-width: 0;
    overflow: hidden;
    text-overflow: ellipsis;
}

.segmented-count {
    flex-shrink: 0;
    font-size: var(--asp-fs-nano);
    opacity: 0.8;
}
</style>
