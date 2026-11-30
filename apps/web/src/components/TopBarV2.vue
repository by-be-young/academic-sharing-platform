<!--
  顶栏（v2.0 §7.6，高 64px）

  结构：左 `// 拉丁面包屑 + 中文页名`、中部胶囊搜索框、右侧状态数字 + 圆形图标按钮。
  说明：现有 `AppHeader.vue` 仍是 v1.0 横向导航，本组件按 C4 裁决（保留 v2.0 工具栏样式）
        作为迁移候选；当前 `App.vue` 仍使用 AppHeader，替换完成前保留两套组件。
-->
<script setup lang="ts">
import { RouterLink, useRoute } from 'vue-router'

import { navItems } from '@/data/home'

const route = useRoute()

const isActive = (to: string): boolean => route.path === to
const props = defineProps<{
    /** 拉丁面包屑，如 `// ARCHIVE / 成果档案` */
    latin: string
    /** 中文页名 */
    zh: string
    /** 搜索关键词（v-model） */
    keyword: string
    /** 右侧状态数字 */
    statValue?: string
    statLabel?: string
}>()

const emit = defineEmits<{
    (e: 'update:keyword', value: string): void
    (e: 'submit'): void
}>()

function onInput(event: Event): void {
    const target = event.target as HTMLInputElement
    emit('update:keyword', target.value)
}
</script>

<template>
    <header class="topbar">
        <div class="crumb">
            <span class="lat">{{ props.latin }}</span>
            <span class="zh">{{ props.zh }}</span>
        </div>

        <!-- 主导航：v2.0 §7.6 工具栏不含导航项，但隐藏全局顶栏后必须补回，
             否则页面失去站点索引（人工验收发现）。样式沿用拉丁+中文双行。 -->
        <nav class="nav" aria-label="主导航">
            <RouterLink v-for="item in navItems" :key="item.to" class="nav-item" :to="item.to"
                :aria-current="isActive(item.to) ? 'page' : undefined">
                <span class="lat">{{ item.en }}</span>
                <span class="zh">{{ item.cn }}</span>
            </RouterLink>
        </nav>

        <div class="spacer"></div>

        <label class="search">
            <svg width="16" height="16" viewBox="0 0 16 16" aria-hidden="true">
                <rect x="1" y="1" width="10" height="10" fill="none" stroke="currentColor" stroke-width="1.5" />
                <path d="M10 10 L15 15" stroke="currentColor" stroke-width="2" />
            </svg>
            <input :value="keyword" placeholder="检索成果 / 学者 / 机构" aria-label="关键词" @input="onInput"
                @keydown.enter.prevent="emit('submit')" />
        </label>

        <div v-if="statValue" class="stat-mini">
            <b>{{ statValue }}</b>
            <span>{{ statLabel }}</span>
        </div>
    </header>
</template>

<style scoped>
.topbar {
    position: sticky;
    top: 0;
    z-index: 20;
    display: flex;
    align-items: center;
    gap: 24px;
    height: var(--asp-topbar-h);
    padding: 0 var(--asp-container-pad);
    background: var(--asp-panel);
    border-bottom: 1px solid var(--asp-line);
}

.crumb {
    display: flex;
    align-items: baseline;
    gap: 8px;
}

.crumb .lat {
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-meta);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
    text-transform: uppercase;
}

.crumb .zh {
    font-size: 15px;
    font-weight: 700;
}

.spacer {
    flex: 1;
}

/* 搜索框：胶囊（v2.0 §7.5） */
.search {
    display: flex;
    align-items: center;
    gap: 10px;
    width: 300px;
    height: var(--asp-input-h);
    padding: 0 16px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
    color: var(--asp-ink);
}

.search:focus-within {
    border-color: var(--asp-ink);
    box-shadow: 0 0 0 2px var(--asp-signal-weak, rgba(255, 214, 0, 0.9));
}

.search input {
    flex: 1;
    border: 0;
    outline: none;
    background: transparent;
    font: inherit;
    color: inherit;
    letter-spacing: 0.02em;
}

.search input::placeholder {
    color: var(--asp-ink-muted);
}

.stat-mini {
    display: flex;
    align-items: baseline;
    gap: 6px;
    font-family: var(--asp-font-mono);
    font-variant-numeric: tabular-nums;
}

.stat-mini b {
    font-size: 20px;
}

.stat-mini span {
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

/* 主导航：拉丁大写 + 中文小字，激活项用 2px 强调色下划线（v2.0 选中表达） */
.nav {
    display: flex;
    align-items: center;
    gap: 18px;
}

.nav-item {
    display: flex;
    flex-direction: column;
    line-height: 1.15;
    padding-bottom: 4px;
    border-bottom: 2px solid transparent;
    color: var(--asp-ink-muted);
}

.nav-item .lat {
    font-family: var(--asp-font-latin);
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    text-transform: uppercase;
}

.nav-item .zh {
    font-size: 13px;
    font-weight: 600;
}

.nav-item:hover {
    color: var(--asp-ink);
}

.nav-item[aria-current='page'] {
    color: var(--asp-ink);
    border-bottom-color: var(--asp-signal);
}

.nav-item:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: 2px;
}

@media (max-width: 900px) {
    .nav {
        display: none;
    }
}

@media (max-width: 900px) {
    .topbar {
        gap: 12px;
    }

    .search {
        width: 180px;
    }
}
</style>
