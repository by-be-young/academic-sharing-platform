<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'

import Chip from '@/components/Chip.vue'
import Drawer from '@/components/Drawer.vue'
import EmptyArt from '@/components/EmptyArt.vue'
import Icon from '@/components/Icon.vue'
import MeterBar from '@/components/MeterBar.vue'
import PageHeading from '@/components/PageHeading.vue'
import Segmented from '@/components/Segmented.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { ICON_GROUPS } from '@/components/icons'
import type { MeterSegment, SegmentedOption } from '@/components/ui-types'

/**
 * 组件样张：仅用于开发期核对图标、图形组件与动效，不进入主导航，也不代表真实业务数据。
 * 页面内的数值均为演示用的固定样例。
 */

const TYPE_OPTIONS: SegmentedOption[] = [
    { value: 'all', label: '全部', icon: 'grid', count: 128 },
    { value: 'paper', label: '论文', icon: 'paper', count: 86 },
    { value: 'patent', label: '专利', icon: 'patent', count: 31 },
    { value: 'project', label: '项目', icon: 'project', count: 11 },
]
const typeValue = ref('all')

const VIEW_OPTIONS: SegmentedOption[] = [
    { value: 'rows', label: '列表', icon: 'rows' },
    { value: 'cards', label: '卡片', icon: 'grid' },
    { value: 'network', label: '网络', icon: 'network', disabled: true },
]
const viewValue = ref('rows')

const FIELD_CHIPS = [
    { id: 'cs', label: '计算机科学', count: 64 },
    { id: 'ee', label: '电子工程', count: 38 },
    { id: 'math', label: '数学', count: 26 },
]
const selectedFields = ref<string[]>(['cs'])

function toggleField(id: string): void {
    selectedFields.value = selectedFields.value.includes(id)
        ? selectedFields.value.filter((item) => item !== id)
        : [...selectedFields.value, id]
}

const SEGMENTS: MeterSegment[] = [
    { label: '论文', value: 86, tone: 'ink' },
    { label: '专利', value: 31, tone: 'info' },
    { label: '项目', value: 11, tone: 'muted' },
]

const ICON_SIZES = [16, 20, 24, 32] as const
const EMPTY_KINDS = ['empty', 'search', 'error', 'forbidden', 'offline'] as const

const loading = ref(true)
const route = useRoute()
/** 走查截图用：?drawer=open 时默认展开抽屉 */
const drawerOpen = ref(route.query.drawer === 'open')
</script>

<template>
    <div class="workspace wrap ui-kit">
        <PageHeading code="UI KIT" en="COMPONENT SHEET" title="组件样张">
            <span class="demo-label">开发样张</span>
        </PageHeading>

        <section class="kit-section">
            <div class="eyebrow">
                <span>ICONS</span>
                <span class="mono">24 × 24 · 1.5px</span>
            </div>
            <h2>图标全集</h2>
            <div v-for="group in ICON_GROUPS" :key="group.label" class="kit-group">
                <h3>{{ group.label }}</h3>
                <ul class="icon-sheet">
                    <li v-for="name in group.names" :key="name" class="icon-cell">
                        <Icon :name="name" :size="24" />
                        <span class="mono">{{ name }}</span>
                    </li>
                </ul>
            </div>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>ICON SCALE</span>
                <span class="mono">16 / 20 / 24 / 32</span>
            </div>
            <h2>尺寸阶梯与描边</h2>
            <div class="kit-row">
                <span v-for="size in ICON_SIZES" :key="size" class="kit-cell">
                    <Icon name="archive" :size="size" />
                    <span class="mono">{{ size }}</span>
                </span>
                <span class="kit-cell">
                    <Icon name="archive" :size="32" :stroke="2.5" />
                    <span class="mono">2.5px</span>
                </span>
                <span class="kit-cell">
                    <Icon name="claim" :size="24" label="已认领" />
                    <span class="mono">有名称</span>
                </span>
            </div>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>SEGMENTED</span>
                <span class="mono">{{ typeValue }} / {{ viewValue }}</span>
            </div>
            <h2>分段控件</h2>
            <div class="kit-row">
                <Segmented v-model="typeValue" :options="TYPE_OPTIONS" label="成果类型" />
                <Segmented v-model="viewValue" :options="VIEW_OPTIONS" label="视图" size="sm" />
            </div>
            <p class="kit-note">方向键在选项间循环切换；禁用项跳过；滑块只做位移，切换不改变外层高度。</p>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>CHIP</span>
                <span class="mono">{{ selectedFields.join(' · ') || '无' }}</span>
            </div>
            <h2>芯片</h2>
            <div class="kit-row">
                <Chip
                    v-for="chip in FIELD_CHIPS"
                    :key="chip.id"
                    :label="chip.label"
                    :count="chip.count"
                    icon="filter"
                    :pressed="selectedFields.includes(chip.id)"
                    @toggle="toggleField(chip.id)"
                />
                <Chip label="已选条件" :count="selectedFields.length" removable @remove="selectedFields = []" />
                <Chip label="静态标记" count="样例" icon="sample" plain />
                <Chip label="禁用" count="0" disabled />
            </div>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>METER</span>
                <span class="mono">固定轨道高度</span>
            </div>
            <h2>刻度条</h2>
            <div class="kit-stack">
                <div class="kit-meter">
                    <span class="kit-label">单值进度</span>
                    <MeterBar label="采集进度" :value="72" :max="100" show-value unit="%" tone="signal" />
                </div>
                <div class="kit-meter">
                    <span class="kit-label">构成占比</span>
                    <MeterBar label="成果类型构成" :segments="SEGMENTS" size="lg" show-value unit=" 项" />
                </div>
                <div class="kit-meter">
                    <span class="kit-label">空值</span>
                    <MeterBar label="引用量" :value="0" :max="0" show-value />
                </div>
            </div>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>SKELETON</span>
                <span class="mono">{{ loading ? '占位中' : '已加载' }}</span>
            </div>
            <h2>骨架与零跳变</h2>
            <div class="kit-row">
                <button type="button" class="pill-button" @click="loading = !loading">
                    {{ loading ? '切换为内容' : '切换为占位' }}
                </button>
            </div>
            <div class="kit-stable">
                <SkeletonBlock v-if="loading" variant="row" :count="3" label="正在读取检索结果" />
                <ul v-else class="kit-list">
                    <li v-for="item in 3" :key="item" class="kit-list-row">
                        <Icon name="paper" :size="20" />
                        <span>占位替换后的内容行 {{ item }}</span>
                        <span class="mono">#000{{ item }}</span>
                    </li>
                </ul>
            </div>
            <p class="kit-note">容器高度固定为三行，骨架与内容切换时外层高度不变，页面不跳变。</p>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>DRAWER</span>
                <span class="mono">{{ drawerOpen ? '打开' : '关闭' }}</span>
            </div>
            <h2>抽屉</h2>
            <div class="kit-row">
                <button type="button" class="pill-button" @click="drawerOpen = true">打开抽屉</button>
            </div>
            <Drawer v-model:open="drawerOpen" title="证据材料" description="次级内容放在抽屉，主页面结构保持不变">
                <ul class="kit-list">
                    <li v-for="item in 4" :key="item" class="kit-list-row">
                        <Icon name="file" :size="20" />
                        <span>材料 {{ item }}</span>
                        <span class="mono">PDF</span>
                    </li>
                </ul>
                <template #footer>
                    <button type="button" class="pill-button" @click="drawerOpen = false">关闭</button>
                </template>
            </Drawer>
        </section>

        <section class="kit-section">
            <div class="eyebrow">
                <span>EMPTY ART</span>
                <span class="mono">自绘几何</span>
            </div>
            <h2>空状态图形</h2>
            <div class="kit-row">
                <span v-for="kind in EMPTY_KINDS" :key="kind" class="kit-cell">
                    <EmptyArt :kind="kind" :size="96" />
                    <span class="mono">{{ kind }}</span>
                </span>
            </div>
        </section>
    </div>
</template>

<style scoped>
.ui-kit {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--asp-space-5);
}

.kit-section {
    display: grid;
    gap: var(--asp-space-2);
    min-width: 0;
    padding-top: var(--asp-space-3);
    border-top: 1px solid var(--asp-line-strong);
}

.kit-section > .eyebrow {
    justify-content: space-between;
    color: var(--asp-ink-muted);
}

.kit-section h2 {
    margin: 0;
}

.kit-group h3 {
    margin: var(--asp-space-2) 0 0;
    font-size: var(--asp-fs-sub);
    color: var(--asp-ink-muted);
}

.icon-sheet {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(96px, 1fr));
    gap: var(--asp-space-2);
    margin: 0;
    padding: 0;
    list-style: none;
}

.icon-cell {
    display: grid;
    justify-items: center;
    gap: var(--asp-space-1);
    padding: var(--asp-space-2) var(--asp-space-1);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    font-size: var(--asp-fs-nano);
    color: var(--asp-ink-muted);
}

.kit-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--asp-space-2);
}

/* 窄屏下允许子项收缩并省略文字，避免整页横向溢出 */
.kit-row > * {
    min-width: 0;
}

.kit-cell {
    display: grid;
    justify-items: center;
    gap: var(--asp-space-1);
    font-size: var(--asp-fs-nano);
    color: var(--asp-ink-muted);
}

.kit-stack {
    display: grid;
    grid-template-columns: minmax(0, 1fr);
    gap: var(--asp-space-3);
    max-width: 520px;
}

.kit-meter {
    display: grid;
    gap: var(--asp-space-1);
}

.kit-label {
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.kit-note {
    margin: 0;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

/* 骨架与内容共用同一最小高度，切换时外层不跳动 */
.kit-stable {
    min-height: 264px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
}

.kit-list {
    margin: 0;
    padding: 0;
    list-style: none;
}

.kit-list-row {
    display: flex;
    align-items: center;
    gap: var(--asp-space-2);
    min-height: 88px;
    padding: var(--asp-space-3) var(--asp-space-2);
    border-bottom: 1px solid var(--asp-line);
}

.kit-list-row > span:last-child {
    margin-left: auto;
    color: var(--asp-ink-muted);
}

.pill-button {
    min-height: var(--asp-btn-height);
    padding: 0 var(--asp-space-3);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
    font-size: var(--asp-fs-body);
}

.pill-button:hover {
    background: var(--asp-ink);
    color: var(--asp-paper);
}
</style>
