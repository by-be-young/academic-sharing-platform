<script setup lang="ts">
import Icon from './Icon.vue'
import type { StepItem } from './ui-types'

/**
 * 步骤条：图形化展示多步表单的当前位置，已完成步骤可点击回退。
 * 连接线的完成态只做 scaleX 过渡，不改变整条步骤的尺寸；窄屏只保留当前步骤文字。
 */
withDefaults(
    defineProps<{
        steps: readonly StepItem[]
        /** 当前步骤下标，从 0 起 */
        current: number
        label?: string
    }>(),
    { label: '步骤' },
)

const emit = defineEmits<{ go: [index: number] }>()
</script>

<template>
    <nav class="step-rail" :aria-label="label">
        <ol>
            <li
                v-for="(step, index) in steps"
                :key="step.key"
                class="step-item"
                :class="{ 'is-done': index < current, 'is-current': index === current }"
            >
                <button
                    type="button"
                    class="step-button"
                    :disabled="index > current"
                    :aria-current="index === current ? 'step' : undefined"
                    @click="emit('go', index)"
                >
                    <span class="step-dot" aria-hidden="true">
                        <Icon v-if="index < current" name="check" :size="16" />
                        <Icon v-else-if="step.icon" :name="step.icon" :size="16" />
                        <span v-else class="mono">{{ index + 1 }}</span>
                    </span>
                    <span class="step-label">{{ step.label }}</span>
                </button>
                <span v-if="index < steps.length - 1" class="step-track" aria-hidden="true">
                    <span class="step-track-fill" />
                </span>
            </li>
        </ol>
    </nav>
</template>

<style scoped>
.step-rail ol {
    display: flex;
    align-items: center;
    margin: 0;
    padding: 0;
    list-style: none;
}

.step-item {
    display: flex;
    align-items: center;
    flex: 1 1 0;
    min-width: 0;
}

.step-item:last-child {
    flex: 0 1 auto;
}

.step-button {
    display: inline-flex;
    align-items: center;
    gap: 10px;
    min-width: 0;
    min-height: 44px;
    padding: 4px;
    border: 0;
    border-radius: var(--asp-radius-pill);
    background: transparent;
    color: var(--arc-muted, var(--asp-ink-muted));
    cursor: pointer;
    transition: color var(--asp-dur-fast) var(--asp-ease);
}

.step-button:disabled {
    cursor: default;
}

.step-button:not(:disabled):hover {
    color: var(--arc-ink, var(--asp-ink));
}

.step-dot {
    display: grid;
    place-items: center;
    flex-shrink: 0;
    width: 34px;
    height: 34px;
    border: 1.5px solid var(--arc-step-border, var(--asp-line-strong));
    border-radius: var(--asp-radius-circle);
    background: var(--arc-step-bg, var(--asp-panel));
    color: var(--arc-muted, var(--asp-ink-muted));
    transition:
        background-color var(--asp-dur-base) var(--asp-ease),
        color var(--asp-dur-base) var(--asp-ease),
        border-color var(--asp-dur-base) var(--asp-ease),
        box-shadow var(--asp-dur-base) var(--asp-ease);
}

.step-label {
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
    font-size: var(--asp-fs-sub);
    font-weight: 600;
}

.step-item.is-done .step-dot {
    background: var(--arc-step-done-bg, var(--asp-ink));
    color: var(--arc-step-done-fg, var(--asp-paper));
    border-color: var(--arc-step-done-bg, var(--asp-ink));
}

.step-item.is-current .step-dot {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    border-color: var(--asp-signal-ink);
    box-shadow: 0 0 0 3px var(--asp-signal-wash);
}

.step-item.is-done .step-label,
.step-item.is-current .step-label {
    color: var(--arc-ink, var(--asp-ink));
}

.step-track {
    position: relative;
    flex: 1 1 24px;
    height: 2px;
    min-width: 20px;
    margin-inline: 10px;
    overflow: hidden;
    background: var(--arc-step-track, var(--asp-line));
}

.step-track-fill {
    position: absolute;
    inset: 0;
    background: var(--arc-step-fill, var(--asp-signal));
    box-shadow: inset 0 0 0 0.5px var(--asp-signal-ink);
    transform: scaleX(0);
    transform-origin: left center;
    transition: transform var(--asp-dur-slow) var(--asp-ease-decelerate);
}

.step-item.is-done .step-track-fill {
    transform: scaleX(1);
}

@media (max-width: 600px) {
    .step-item:not(.is-current) .step-label {
        display: none;
    }

    .step-button {
        gap: 8px;
    }
}
</style>