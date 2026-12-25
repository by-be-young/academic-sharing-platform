<script setup lang="ts">
import { computed, nextTick, ref } from 'vue'

import type { FacetBucket } from '@/api/contract'

/**
 * 年份分面直方图：柱高表示当前结果集内的数量，支持拖动选择起止年份。
 * 键盘与精确输入由同栏的起止年份输入框承担；柱体本身可聚焦，点击选中单年，方向键在年份间移动。
 * 拖选与选中只改变柱高透明度与底色，不改变容器高度。
 */
const props = withDefaults(
    defineProps<{
        buckets: readonly FacetBucket[]
        from?: string
        to?: string
        label?: string
    }>(),
    { from: '', to: '', label: '年份分布' },
)

const emit = defineEmits<{ select: [range: { from: string; to: string }] }>()

const track = ref<HTMLElement | null>(null)
const drag = ref<{ start: number; end: number } | null>(null)
const cursor = ref(0)

const bars = computed(() =>
    props.buckets
        .filter((bucket) => /^\d{4}$/.test(bucket.value) && bucket.count > 0)
        .map((bucket) => ({ year: bucket.value, count: bucket.count }))
        .sort((left, right) => Number(left.year) - Number(right.year)),
)

const maxCount = computed(() => Math.max(1, ...bars.value.map((bar) => bar.count)))
const hasRange = computed(() => props.from !== '' || props.to !== '')

function inRange(year: string): boolean {
    const value = Number(year)
    const low = props.from === '' ? -Infinity : Number(props.from)
    const high = props.to === '' ? Infinity : Number(props.to)
    return value >= low && value <= high
}

function dragBounds(current: { start: number; end: number } | null): [number, number] | null {
    if (!current) return null
    return [Math.min(current.start, current.end), Math.max(current.start, current.end)]
}

function isActive(year: string, index: number): boolean {
    const bounds = dragBounds(drag.value)
    if (bounds) return index >= bounds[0] && index <= bounds[1]
    return hasRange.value && inRange(year)
}

const tabStop = computed(() => {
    const active = bars.value.findIndex((bar) => hasRange.value && inRange(bar.year))
    if (active >= 0) return active
    return Math.min(cursor.value, Math.max(0, bars.value.length - 1))
})

function barHeight(count: number): string {
    return `${Math.max(8, Math.round((count / maxCount.value) * 100))}%`
}

function indexAt(clientX: number): number {
    const el = track.value
    if (!el || !bars.value.length) return -1
    const rect = el.getBoundingClientRect()
    if (rect.width <= 0) return -1
    const ratio = Math.min(0.9999, Math.max(0, (clientX - rect.left) / rect.width))
    return Math.floor(ratio * bars.value.length)
}

function toggleYear(year: string): void {
    if (props.from === year && props.to === year) emit('select', { from: '', to: '' })
    else emit('select', { from: year, to: year })
}

function onPointerDown(event: PointerEvent): void {
    if (event.pointerType === 'mouse' && event.button !== 0) return
    const index = indexAt(event.clientX)
    if (index < 0) return
    drag.value = { start: index, end: index }
    track.value?.setPointerCapture?.(event.pointerId)
}

function onPointerMove(event: PointerEvent): void {
    if (!drag.value) return
    const index = indexAt(event.clientX)
    if (index >= 0 && index !== drag.value.end) drag.value = { start: drag.value.start, end: index }
}

function onPointerUp(event: PointerEvent): void {
    const current = drag.value
    if (!current) return
    drag.value = null
    if (track.value?.hasPointerCapture?.(event.pointerId)) track.value.releasePointerCapture?.(event.pointerId)
    const low = bars.value[Math.min(current.start, current.end)]
    const high = bars.value[Math.max(current.start, current.end)]
    if (!low || !high) return
    if (low.year === high.year) toggleYear(low.year)
    else emit('select', { from: low.year, to: high.year })
}

function onPointerCancel(): void {
    drag.value = null
}

/** 指针点击在 pointerup 已处理；detail 为 0 表示键盘触发的 click。 */
function onBarClick(event: MouseEvent, year: string): void {
    if (event.detail !== 0) return
    toggleYear(year)
}

function focusBar(index: number): void {
    const next = Math.min(Math.max(index, 0), Math.max(0, bars.value.length - 1))
    cursor.value = next
    void nextTick(() => {
        const nodes = track.value?.querySelectorAll<HTMLElement>('.year-hist-bar')
        nodes?.[next]?.focus()
    })
}

function onBarKeydown(event: KeyboardEvent, index: number): void {
    if (event.key === 'ArrowLeft') {
        event.preventDefault()
        focusBar(index - 1)
    } else if (event.key === 'ArrowRight') {
        event.preventDefault()
        focusBar(index + 1)
    } else if (event.key === 'Home') {
        event.preventDefault()
        focusBar(0)
    } else if (event.key === 'End') {
        event.preventDefault()
        focusBar(bars.value.length - 1)
    }
}

function onTrackDblclick(): void {
    if (hasRange.value) emit('select', { from: '', to: '' })
}
</script>

<template>
    <div class="year-hist" :class="{ 'is-empty': !bars.length }">
        <div
            ref="track"
            class="year-hist-track"
            role="group"
            :aria-label="label"
            title="拖动选择年份区间，双击清除"
            @pointerdown="onPointerDown"
            @pointermove="onPointerMove"
            @pointerup="onPointerUp"
            @pointercancel="onPointerCancel"
            @dblclick="onTrackDblclick"
        >
            <span v-if="!bars.length" class="year-hist-blank" aria-hidden="true" />
            <button
                v-for="(bar, index) in bars"
                :key="bar.year"
                type="button"
                class="year-hist-bar"
                :class="{
                    'is-active': isActive(bar.year, index),
                    'is-dim': hasRange && !drag && !isActive(bar.year, index),
                }"
                :style="{ '--h': barHeight(bar.count), '--i': index }"
                :aria-label="`${bar.year} 年 ${bar.count} 项`"
                :aria-pressed="hasRange && inRange(bar.year)"
                :tabindex="index === tabStop ? 0 : -1"
                @click="onBarClick($event, bar.year)"
                @keydown="onBarKeydown($event, index)"
                @focus="cursor = index"
            >
                <span class="year-hist-fill" aria-hidden="true" />
            </button>
        </div>
        <div class="year-hist-axis mono" aria-hidden="true">
            <span>{{ bars[0]?.year ?? '—' }}</span>
            <span v-if="hasRange" class="year-hist-range">{{ from || '…' }} – {{ to || '…' }}</span>
            <span>{{ bars[bars.length - 1]?.year ?? '—' }}</span>
        </div>
    </div>
</template>

<style scoped>
.year-hist {
    display: grid;
    gap: 6px;
    min-width: 0;
}

.year-hist-track {
    position: relative;
    display: flex;
    align-items: flex-end;
    gap: 2px;
    height: 88px;
    padding: 10px 6px 0;
    background: var(--arc-hist-bg, var(--asp-panel));
    border: 1px solid var(--arc-hist-line, var(--asp-line));
    border-bottom-color: var(--arc-hist-line-strong, var(--asp-line-strong));
    border-radius: var(--asp-radius-sm);
    cursor: crosshair;
    touch-action: none;
    user-select: none;
}

.year-hist.is-empty .year-hist-track {
    border-style: dashed;
    cursor: default;
}

.year-hist-blank {
    position: absolute;
    inset: auto 10px 10px;
    height: 1px;
    background: var(--arc-hist-line, var(--asp-line));
}

.year-hist-bar {
    position: relative;
    display: flex;
    align-items: flex-end;
    flex: 1 1 0;
    min-width: 0;
    height: 100%;
    padding: 0;
    border: 0;
    background: transparent;
    cursor: pointer;
}

.year-hist-bar:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: 1px;
    border-radius: var(--asp-radius-sm);
}

.year-hist-fill {
    display: block;
    width: 100%;
    min-height: 2px;
    height: var(--h);
    background: var(--arc-hist-bar, var(--asp-line-strong));
    opacity: 0.34;
    border-radius: 1px 1px 0 0;
    transform-origin: bottom center;
    animation: hist-grow var(--asp-dur-slow) var(--asp-ease-decelerate) both;
    animation-delay: calc(var(--i, 0) * 18ms);
    transition:
        opacity var(--asp-dur-fast) var(--asp-ease),
        background-color var(--asp-dur-fast) var(--asp-ease);
}

.year-hist-bar:hover .year-hist-fill,
.year-hist-bar:focus-visible .year-hist-fill {
    opacity: 0.7;
}

.year-hist-bar.is-active .year-hist-fill {
    background: var(--arc-hist-active, var(--asp-ink));
    opacity: 1;
}

.year-hist-bar.is-dim .year-hist-fill {
    opacity: 0.12;
}

@keyframes hist-grow {
    from {
        transform: scaleY(0);
    }

    to {
        transform: scaleY(1);
    }
}

.year-hist-axis {
    display: flex;
    justify-content: space-between;
    align-items: baseline;
    gap: var(--asp-space-1);
    color: var(--arc-muted, var(--asp-ink-muted));
    font-size: var(--asp-fs-nano);
    letter-spacing: 0.04em;
}

.year-hist-range {
    color: var(--asp-ink);
    font-weight: 600;
}
</style>