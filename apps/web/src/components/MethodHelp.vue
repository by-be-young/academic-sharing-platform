<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId } from 'vue'

import Icon from './Icon.vue'
import { methods, type MethodKey } from '@/data/methods'
import { lockPageScroll } from '@/composables/scroll-lock'

/** 原生模态框负责焦点圈定和 Esc 关闭，传送至 body 避开图表裁切和父级文字样式。 */
const props = defineProps<{ topic: MethodKey }>()
const method = computed(() => methods[props.topic])
const titleId = useId()
const dialog = ref<HTMLDialogElement>()
const trigger = ref<HTMLButtonElement>()
let unlock: (() => void) | undefined

function open() {
    if (!dialog.value || dialog.value.open) return
    dialog.value.showModal()
    dialog.value.scrollTop = 0
    unlock = lockPageScroll()
}

function closed() {
    unlock?.()
    unlock = undefined
    trigger.value?.focus({ preventScroll: true })
}

onBeforeUnmount(() => unlock?.())
</script>

<template>
    <button
        ref="trigger" type="button" class="method-trigger" aria-haspopup="dialog"
        :aria-label="method.title" :title="method.title" @click.stop="open"
    ><Icon name="help" :size="21" aria-hidden="true" /></button>
    <Teleport to="body">
        <dialog ref="dialog" class="method-dialog" :aria-labelledby="titleId" @close="closed" @click.self="dialog?.close()">
            <article>
                <header>
                    <h2 :id="titleId">{{ method.title }}</h2>
                    <button type="button" aria-label="关闭说明" autofocus @click="dialog?.close()">
                        <Icon name="close" :size="20" aria-hidden="true" />
                    </button>
                </header>
                <p>{{ method.summary }}</p>
                <dl>
                    <div v-for="[label, text] in method.steps" :key="label">
                        <dt>{{ label }}</dt>
                        <dd>{{ text }}</dd>
                    </div>
                </dl>
            </article>
        </dialog>
    </Teleport>
</template>

<style scoped>
.method-trigger, .method-dialog button {
    display: inline-grid;
    place-items: center;
    flex: none;
    width: 34px;
    height: 34px;
    border: 0;
    border-radius: var(--asp-radius-circle);
    padding: 0;
    color: var(--asp-ink-muted);
    background: transparent;
    vertical-align: middle;
    cursor: pointer;
}
.method-trigger { margin-inline: 2px; }
.method-trigger:is(:hover, :focus-visible), .method-dialog button:is(:hover, :focus-visible) {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
}
.method-dialog {
    width: min(32rem, calc(100vw - 32px));
    max-height: 82dvh;
    margin: auto;
    padding: 0;
    border: 1px solid var(--asp-ink);
    border-radius: var(--asp-radius-lg);
    color: var(--asp-ink);
    background: var(--asp-panel);
    overflow: auto;
    overscroll-behavior: contain;
}
.method-dialog::backdrop { background: rgb(0 0 0 / 45%); }
.method-dialog article { padding: 0 clamp(16px, 4vw, 24px) 20px; }
.method-dialog header {
    position: sticky;
    top: 0;
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 8px;
    padding-block: 16px;
    background: var(--asp-panel);
}
.method-dialog h2 { font-size: 20px; margin: 0; line-height: 1.35; }
.method-dialog p, .method-dialog dl { margin: 0; line-height: 1.7; font-size: 15px; }
.method-dialog p {
    padding: 10px 14px;
    border-inline-start: 4px solid var(--asp-signal);
    background: var(--asp-paper);
}
.method-dialog dt { font-weight: 700; margin: 14px 0 2px; }
.method-dialog dd { margin: 0; color: var(--asp-ink-muted); overflow-wrap: anywhere; }
</style>
