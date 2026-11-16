<!--
  成果列表行（v2.0 §7.2 列表行）

  结构：[3px 色条][40px 图符框][标题 + 副标题] …… [右侧引用量]。
  约束：高 56px、行间 1px 细线、无外框；选中/悬停整块反相（黑底白字 + 左 3px 黄条）。
-->
<script setup lang="ts">
import { computed } from 'vue'

import { primaryInstitution, TYPE_GLYPH, TYPE_LABEL, type OutputItem } from '@/data/search'

const props = defineProps<{
    item: OutputItem
    /** 该条目在当前结果集中的序号（从 0 起），列表视图不显示编号条，用序号占位 */
    index: number
}>()

const emit = defineEmits<{ (e: 'open', id: string): void }>()

const glyph = computed(() => TYPE_GLYPH[props.item.type])

const subText = computed(() => {
    const parts: string[] = [TYPE_LABEL[props.item.type]]
    const inst = primaryInstitution(props.item)
    if (inst) parts.push(inst)
    if (props.item.year !== null) parts.push(String(props.item.year))
    if (props.item.fields[0]) parts.push(props.item.fields[0].name)
    return parts.join(' · ')
})

const citeText = computed(() =>
    props.item.citationCount === null ? '被引 —' : `被引 ${props.item.citationCount}`,
)
</script>

<template>
    <div class="row" role="button" tabindex="0" @click="emit('open', item.id)"
        @keydown.enter.prevent="emit('open', item.id)" @keydown.space.prevent="emit('open', item.id)">
        <span class="bar" aria-hidden="true"></span>
        <span class="glyph" aria-hidden="true">{{ glyph }}</span>
        <span class="main">
            <span class="t">
                <!-- TODO(API-01)：契约 Output 无 isUnread，NEW 标记待字段确认 -->{{ item.title }}
            </span>
            <span class="d">{{ subText }}</span>
        </span>
        <span class="r">{{ citeText }}</span>
    </div>
</template>

<style scoped>
.row {
    display: grid;
    grid-template-columns: 3px 40px minmax(0, 1fr) auto;
    align-items: center;
    gap: 16px;
    height: var(--asp-row-h);
    padding-right: 16px;
    border-bottom: 1px solid var(--asp-line);
    background-color: var(--asp-panel);
    cursor: pointer;
    transition: background-color var(--asp-dur-fast) var(--asp-ease), color var(--asp-dur-fast) var(--asp-ease);
}

/* 左 3px 色条：默认细线色 */
.bar {
    align-self: stretch;
    background: var(--asp-line);
}

.glyph {
    display: grid;
    place-items: center;
    width: 40px;
    height: 32px;
    background: var(--asp-sunken);
    font-family: var(--asp-font-mono);
    font-size: 12px;
    color: var(--asp-ink-muted);
}

.main {
    display: block;
    min-width: 0;
}

.t {
    display: block;
    font-size: 15px;
    font-weight: 600;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.new {
    margin-right: 6px;
    padding: 0 4px;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-nano);
    font-weight: 700;
    letter-spacing: 0.08em;
}

.d {
    display: block;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.r {
    font-family: var(--asp-font-mono);
    font-size: 13px;
    color: var(--asp-ink-muted);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
}

/* 悬停 / 选中：整块反相（v2.0 §7.2、C1 裁决） */
.row:hover,
.row:focus-visible {
    background: var(--asp-ink);
    color: var(--asp-panel);
}

.row:hover .bar,
.row:focus-visible .bar {
    background: var(--asp-signal);
}

.row:hover .glyph,
.row:focus-visible .glyph {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
}

.row:hover .d,
.row:focus-visible .d {
    /* 反相块内次要文字：继承色 + 透明度，明暗主题都可读 */
    color: inherit;
    opacity: 0.62;
}

.row:hover .r,
.row:focus-visible .r {
    /* TODO(对比度)：v2.0 要求反相时数字变黄，但暗色主题反相块为浅底、黄字对比不足；
       暂用继承色加粗，待视觉负责人确认主题反相下的强调色取值 */
    color: inherit;
    font-weight: 700;
}

.row:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: -2px;
}
</style>
