<!--
  成果档案卡（v2.0 §7.1 档案卡）

  结构：顶部编号条（黑底 + `#.0001` + 可选 NEW 角标）→ 16:10 灰度图区 →
        信息区（标题 / 作者·机构·年份 / 著录完整度进度条）。
  约束：圆角 0、无阴影、卡片必带细网格纹理；hover 顶部 3px 黄条从左展开。
-->
<script setup lang="ts">
import { computed } from 'vue'

import { authorNames, buildCompleteness, primaryInstitution, TYPE_LABEL, type OutputItem } from '@/data/search'

const props = defineProps<{
    item: OutputItem
    /** 该条目在当前结果集中的序号（从 0 起），用于生成 `#.0001` 编号 */
    index: number
}>()

const emit = defineEmits<{ (e: 'open', id: string): void }>()

/** 编号由 (page-1)*size+index+1 生成，页面侧已折算为全局序号传入 */
const code = computed(() => '#' + String(props.index + 1).padStart(4, '0'))

/** 著录完整度（D5=A）：6 项必填元数据已填占比，纯前端计算 */
const completeness = computed(() => buildCompleteness(props.item))

/** 作者展示：超过 3 位显示「等 N 人」 */
const authorsText = computed(() => {
    const names = authorNames(props.item)
    if (names.length === 0) return '作者未详'
    if (names.length <= 3) return names.join('、')
    return `${names.slice(0, 3).join('、')} 等 ${names.length} 人`
})

const subText = computed(() => {
    const parts = [authorsText.value]
    const inst = primaryInstitution(props.item)
    if (inst) parts.push(inst)
    if (props.item.year !== null) parts.push(String(props.item.year))
    return parts.join(' · ')
})
</script>

<template>
    <article class="card" role="button" tabindex="0" @click="emit('open', item.id)"
        @keydown.enter.prevent="emit('open', item.id)" @keydown.space.prevent="emit('open', item.id)">
        <div class="card-head">
            <span class="no">{{ code }}</span>
            <!-- 契约 Output 无 isUnread 字段，NEW 角标未启用；启用条件为契约新增字段并通过评审 -->
        </div>

        <!-- 图区：契约暂无封面字段，用自制 SVG 占位（不复用游戏素材） -->
        <div class="media" aria-hidden="true">
            <svg viewBox="0 0 160 100" preserveAspectRatio="xMidYMid slice">
                <rect width="160" height="100" fill="#dedbd6" />
                <path d="M0 66 L34 54 L68 72 L102 44 L136 60 L160 50" stroke="#2b2b2b" stroke-width="2" fill="none" />
                <path d="M0 74 L34 62 L68 80 L102 52 L136 68 L160 58" stroke="#2b2b2b" stroke-width="1" fill="none"
                    opacity=".55" />
                <rect x="18" y="18" width="34" height="34" fill="none" stroke="#2b2b2b" stroke-width="1" />
            </svg>
        </div>

        <div class="body">
            <div class="title">{{ item.title }}</div>
            <div class="sub">{{ subText }}</div>

            <div class="meta-row">
                <span class="tag">{{ TYPE_LABEL[item.type] }}</span>
                <span class="venue">{{ item.fields[0]?.name ?? '—' }}</span>
                <span class="cite">
                    <template v-if="item.citationCount !== null">被引 {{ item.citationCount }}</template>
                    <template v-else>被引 —</template>
                </span>
            </div>

            <!-- 著录完整度（D5=A） -->
            <div class="progress" :title="`著录完整度 ${completeness}%`">
                <span class="track"><i :style="{ width: completeness + '%' }"></i></span>
                <b>{{ completeness }}%</b>
            </div>
        </div>
    </article>
</template>

<style scoped>
/* 卡片：直角、无阴影、细网格纹理（v2.0 §5 / §7.1） */
.card {
    position: relative;
    display: flex;
    flex-direction: column;
    background-color: var(--asp-panel);
    background-image: var(--asp-grid);
    border: 1px solid var(--asp-line);
    border-radius: 0;
    cursor: pointer;
    transition: border-color var(--asp-dur-base) var(--asp-ease);
}

/* 四角 10px L 形角标线（C3，用渐变拼线，不改盒模型） */
.card::after {
    content: '';
    position: absolute;
    inset: 0;
    pointer-events: none;
    background-image:
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong)),
        linear-gradient(var(--asp-line-strong), var(--asp-line-strong));
    background-size: 10px 1px, 1px 10px, 10px 1px, 1px 10px, 10px 1px, 1px 10px, 10px 1px, 1px 10px;
    background-position: 0 0, 0 0, 100% 0, 100% 0, 0 100%, 0 100%, 100% 100%, 100% 100%;
    background-repeat: no-repeat;
    opacity: 0.55;
}

/* hover：顶部 3px 黄条从左展开 + 边框换重线 */
.card::before {
    content: '';
    position: absolute;
    top: -1px;
    left: -1px;
    right: -1px;
    height: 3px;
    background: var(--asp-signal);
    transform: scaleX(0);
    transform-origin: left;
    transition: transform var(--asp-dur-base) var(--asp-ease);
    z-index: 2;
}

.card:hover {
    border-color: var(--asp-line-strong);
}

.card:hover::before {
    transform: scaleX(1);
}

.card:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: 2px;
}

.card-head {
    position: relative;
    z-index: 2;
    display: flex;
    align-items: center;
    justify-content: space-between;
    height: var(--asp-card-num-h);
    padding: 0 8px;
    background: var(--asp-ink);
    color: var(--asp-panel);
    font-family: var(--asp-font-mono);
    font-size: var(--asp-fs-nano);
    letter-spacing: 0.08em;
}

.flag {
    padding: 1px 5px;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    font-family: var(--asp-font-latin);
    font-weight: 700;
    letter-spacing: 0.1em;
    /* C1 单端斜切 6px（D1 按视觉规范） */
    clip-path: polygon(0 0, calc(100% - 6px) 0, 100% 100%, 0 100%);
}

.media {
    position: relative;
    aspect-ratio: 16 / 10;
    background: var(--asp-sunken);
    border-bottom: 1px solid var(--asp-ink);
    overflow: hidden;
    /* 档案化滤镜：规范 §5 为 contrast(1.15)（D2 裁决以规范为准） */
    filter: grayscale(0.75) contrast(1.15);
    transition: filter var(--asp-dur-base) var(--asp-ease);
}

.card:hover .media {
    filter: grayscale(0) contrast(1);
}

.media svg {
    display: block;
    width: 100%;
    height: 100%;
}

.body {
    padding: 10px 12px 12px;
}

.title {
    font-size: 15px;
    font-weight: 700;
    line-height: 1.35;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.sub {
    margin-top: 3px;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.meta-row {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 8px;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.tag {
    padding: 1px 6px;
    border: 1px solid var(--asp-line-strong);
    border-radius: 0;
    font-family: var(--asp-font-mono);
    white-space: nowrap;
}

.venue {
    flex: 1;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
}

.cite {
    font-family: var(--asp-font-mono);
    font-variant-numeric: tabular-nums;
    white-space: nowrap;
}

.progress {
    display: flex;
    align-items: center;
    gap: 8px;
    margin-top: 10px;
}

.track {
    position: relative;
    flex: 1;
    height: var(--asp-progress-h);
    background: var(--asp-signal-wash);
}

.track i {
    position: absolute;
    inset: 0 auto 0 0;
    display: block;
    background: var(--asp-signal);
}

.progress b {
    font-family: var(--asp-font-mono);
    font-size: var(--asp-fs-meta);
    font-weight: 500;
    font-variant-numeric: tabular-nums;
}
</style>
