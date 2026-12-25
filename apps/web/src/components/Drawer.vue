<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue'

import { lockPageScroll } from '@/composables/scroll-lock'

import Icon from './Icon.vue'

/**
 * 抽屉浮层：承载筛选、证据与新建表单等次级内容，页面主结构保持不变。
 * 使用原生 dialog 取得焦点管理、Esc 与背景惰性；打开时锁定滚动并补偿滚动条宽度，
 * 关闭后焦点回到触发元素，页面不出现横向抖动。
 */
const props = withDefaults(
    defineProps<{
        open: boolean
        title: string
        side?: 'right' | 'left'
        /** 抽屉宽度，默认跟随 --asp-drawer-w */
        width?: string
        /** 标题下的一句话说明，可省略 */
        description?: string
    }>(),
    { side: 'right', width: undefined, description: undefined },
)

const emit = defineEmits<{ 'update:open': [value: boolean]; close: [] }>()

const dialog = ref<HTMLDialogElement | null>(null)
const closing = ref(false)

let release: (() => void) | null = null
let closeTimer = 0

function lockScroll(): void {
    release ??= lockPageScroll()
}

function unlockScroll(): void {
    release?.()
    release = null
}

function show(): void {
    const el = dialog.value
    if (!el) return
    closing.value = false
    if (typeof el.showModal === 'function') {
        if (!el.open) el.showModal()
    } else {
        el.setAttribute('open', '')
    }
    lockScroll()
}

function finishClose(): void {
    const el = dialog.value
    if (el?.open && typeof el.close === 'function') el.close()
    else el?.removeAttribute('open')
    closing.value = false
    unlockScroll()
}

function hide(): void {
    const el = dialog.value
    if (!el || !el.open) {
        finishClose()
        return
    }
    closing.value = true
    window.clearTimeout(closeTimer)
    closeTimer = window.setTimeout(finishClose, 220)
}

function requestClose(): void {
    emit('update:open', false)
    emit('close')
}

function onCancel(event: Event): void {
    // 拦截 Esc，先播出场动效再关闭
    event.preventDefault()
    requestClose()
}

function onNativeClose(): void {
    if (props.open) {
        unlockScroll()
        emit('update:open', false)
        emit('close')
    }
}

function onBackdropClick(event: MouseEvent): void {
    if (event.target === dialog.value) requestClose()
}

watch(
    () => props.open,
    async (open) => {
        await nextTick()
        if (open) show()
        else hide()
    },
    { immediate: true },
)

onBeforeUnmount(() => {
    window.clearTimeout(closeTimer)
    unlockScroll()
})
</script>

<template>
    <dialog
        ref="dialog"
        class="drawer"
        :class="[`is-${side}`, { 'is-closing': closing }]"
        :style="width ? `--drawer-w: ${width}` : undefined"
        :aria-label="title"
        @cancel="onCancel"
        @close="onNativeClose"
        @click="onBackdropClick"
    >
        <header class="drawer-head">
            <div class="drawer-head-text">
                <h2 class="drawer-title">{{ title }}</h2>
                <p v-if="description" class="drawer-desc">{{ description }}</p>
            </div>
            <button type="button" class="icon-button" aria-label="关闭" @click="requestClose">
                <Icon name="close" :size="20" />
            </button>
        </header>
        <div class="drawer-body">
            <slot />
        </div>
        <footer v-if="$slots.footer" class="drawer-foot">
            <slot name="footer" />
        </footer>
    </dialog>
</template>

<style scoped>
.drawer {
    position: fixed;
    inset: 0 0 0 auto;
    width: min(var(--drawer-w, var(--asp-drawer-w)), 100vw);
    max-width: 100vw;
    height: 100dvh;
    max-height: 100dvh;
    margin: 0;
    padding: 0;
    background: var(--asp-paper);
    border: 0;
    border-left: 1px solid var(--asp-line-strong);
    color: var(--asp-ink);
    flex-direction: column;
}

/* 关闭状态的 dialog 必须保持隐藏，避免覆盖页面 */
.drawer:not([open]) {
    display: none;
}

.drawer[open] {
    display: flex;
    animation: drawer-in var(--asp-dur-slow) var(--asp-ease-decelerate) both;
}

.drawer.is-closing {
    animation: drawer-out var(--asp-dur-exit) var(--asp-ease-accelerate) both;
}

.drawer.is-left {
    inset: 0 auto 0 0;
    border-left: 0;
    border-right: 1px solid var(--asp-line-strong);
}

.drawer.is-left[open] {
    animation-name: drawer-in-left;
}

.drawer.is-left.is-closing {
    animation-name: drawer-out-left;
}

.drawer::backdrop {
    background: color-mix(in srgb, var(--asp-ink) 32%, transparent);
    animation: drawer-fade var(--asp-dur-base) var(--asp-ease-standard) both;
}

.drawer-head {
    display: flex;
    align-items: flex-start;
    justify-content: space-between;
    gap: var(--asp-space-2);
    padding: var(--asp-space-3);
    border-bottom: 1px solid var(--asp-line);
}

.drawer-head-text {
    min-width: 0;
}

.drawer-title {
    margin: 0;
    font-size: var(--asp-fs-h3);
    text-wrap: balance;
}

.drawer-desc {
    margin: var(--asp-space-1) 0 0;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.drawer-body {
    flex: 1;
    min-height: 0;
    padding: var(--asp-space-3);
    overflow-y: auto;
}

.drawer-foot {
    display: flex;
    justify-content: flex-end;
    gap: var(--asp-space-2);
    padding: var(--asp-space-3);
    border-top: 1px solid var(--asp-line);
    background: var(--asp-panel);
}

@keyframes drawer-in {
    from {
        transform: translateX(100%);
        opacity: 0.6;
    }

    to {
        transform: none;
        opacity: 1;
    }
}

@keyframes drawer-out {
    from {
        transform: none;
        opacity: 1;
    }

    to {
        transform: translateX(100%);
        opacity: 0.6;
    }
}

@keyframes drawer-in-left {
    from {
        transform: translateX(-100%);
        opacity: 0.6;
    }

    to {
        transform: none;
        opacity: 1;
    }
}

@keyframes drawer-out-left {
    from {
        transform: none;
        opacity: 1;
    }

    to {
        transform: translateX(-100%);
        opacity: 0.6;
    }
}

@keyframes drawer-fade {
    from {
        opacity: 0;
    }

    to {
        opacity: 1;
    }
}
</style>
