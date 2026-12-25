<script setup lang="ts">
import { ref, watch } from 'vue'

/** 图内导航由三类图共享，保留纵向滚动和双指缩放。 */
const props = defineProps<{ title: string; labels: string[] }>()
const selected = ref(0)
watch(() => props.labels, () => { selected.value = 0 })
function step(delta: number) {
    selected.value = (selected.value + delta + props.labels.length) % props.labels.length
}
function select(index: number) {
    selected.value = index
}
let start: Touch | undefined
function begin(event: TouchEvent) {
    const control = event.target instanceof Element && event.target.closest('input, button')
    start = !control && event.touches.length === 1 ? event.touches[0] : undefined
}
function finish(event: TouchEvent) {
    const end = event.changedTouches[0]
    if (start && end && start.identifier === end.identifier) {
        const dx = end.clientX - start.clientX
        if (Math.abs(dx) >= 48 && Math.abs(dx) > 2 * Math.abs(end.clientY - start.clientY)) {
            step(dx < 0 ? 1 : -1)
        }
    }
    start = undefined
}
</script>
<template>
    <figure v-if="labels.length" class="plot" tabindex="0" :aria-label="title + '，左右方向键切换'"
        @keydown.left.prevent="step(-1)" @keydown.right.prevent="step(1)">
        <div class="plot-surface" @touchstart.passive="begin"
            @touchcancel="start = undefined" @touchend.passive="finish">
            <slot :index="selected" :select="select" />
        </div>
        <figcaption>
            <button type="button" aria-label="上一项" @click="step(-1)">←</button>
            <span aria-live="polite"><small class="mono">{{ selected + 1 }} / {{ labels.length }}</small>
                {{ labels[selected] }}</span>
            <button type="button" aria-label="下一项" @click="step(1)">→</button>
        </figcaption>
        <slot name="action" :index="selected" />
    </figure>
    <p v-else role="status">暂无{{ title }}数据</p>
</template>
