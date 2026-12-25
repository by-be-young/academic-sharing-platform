<script setup lang="ts">
/**
 * 骨架占位：先按内容最小高度占位，内容到达后整体替换，页面高度不跳变。
 * 脉动只用不透明度变化，不用渐变位移；减少动效偏好下由全局规则降为静态。
 */
withDefaults(
    defineProps<{
        variant?: 'text' | 'row' | 'card' | 'chart' | 'panel'
        /** 重复数量：text 为行数，row 为行数，card 为卡片数 */
        count?: number
        /** 辅助技术读到的加载说明 */
        label?: string
    }>(),
    { variant: 'text', count: 3, label: '正在加载' },
)

/** 图表占位柱高，固定序列保证每次渲染高度一致 */
const BAR_HEIGHTS = [42, 64, 50, 78, 58, 90, 46, 70]
</script>

<template>
    <div class="skeleton" :class="`is-${variant}`" role="status" aria-live="polite">
        <span class="sr-only">{{ label }}</span>

        <template v-if="variant === 'text'">
            <span
                v-for="line in count"
                :key="line"
                class="skeleton-line"
                :class="{ 'is-short': line === count }"
                aria-hidden="true"
            />
        </template>

        <template v-else-if="variant === 'row'">
            <div v-for="row in count" :key="row" class="skeleton-row" aria-hidden="true">
                <span class="skeleton-dot" />
                <span class="skeleton-col">
                    <span class="skeleton-line" />
                    <span class="skeleton-line is-short" />
                </span>
                <span class="skeleton-chip" />
            </div>
        </template>

        <template v-else-if="variant === 'card'">
            <div v-for="card in count" :key="card" class="skeleton-card" aria-hidden="true">
                <span class="skeleton-thumb" />
                <span class="skeleton-line" />
                <span class="skeleton-line is-short" />
                <span class="skeleton-chip" />
            </div>
        </template>

        <div v-else-if="variant === 'chart'" class="skeleton-chart" aria-hidden="true">
            <span
                v-for="(height, index) in BAR_HEIGHTS"
                :key="index"
                class="skeleton-bar"
                :style="{ height: `${height}%` }"
            />
        </div>

        <span v-else class="skeleton-panel" aria-hidden="true" />
    </div>
</template>

<style scoped>
.skeleton {
    display: grid;
    gap: var(--asp-space-2);
}

.skeleton-line,
.skeleton-dot,
.skeleton-chip,
.skeleton-thumb,
.skeleton-bar,
.skeleton-panel {
    display: block;
    background: var(--asp-skeleton-bg);
    animation: skeleton-pulse var(--asp-skeleton-dur) var(--asp-ease-standard) infinite alternate;
}

.skeleton-line {
    height: 14px;
    border-radius: var(--asp-radius-sm);
}

.skeleton-line.is-short {
    width: 60%;
}

.skeleton-dot {
    width: 32px;
    height: 32px;
    border-radius: var(--asp-radius-circle);
}

.skeleton-chip {
    width: 56px;
    height: 20px;
    border-radius: var(--asp-radius-pill);
}

/* 行占位与结果行同高，替换时不改变列表高度 */
.skeleton-row {
    display: flex;
    align-items: center;
    gap: var(--asp-space-2);
    min-height: 88px;
    padding: var(--asp-space-3) var(--asp-space-2);
    border-bottom: 1px solid var(--asp-line);
}

.skeleton-col {
    flex: 1;
    display: grid;
    gap: var(--asp-space-1);
    min-width: 0;
}

.skeleton-card {
    display: grid;
    gap: var(--asp-space-2);
    padding: var(--asp-space-3);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
}

.skeleton-thumb {
    aspect-ratio: var(--asp-ratio-card);
    border-radius: var(--asp-radius-sm);
}

/* 图表占位按固定宽高比占位，图表渲染后不改变高度 */
.skeleton-chart {
    display: flex;
    align-items: flex-end;
    gap: var(--asp-space-1);
    aspect-ratio: var(--asp-ratio-chart);
    padding: var(--asp-space-2);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
}

.skeleton-bar {
    flex: 1;
    min-width: 0;
    border-radius: var(--asp-radius-sm) var(--asp-radius-sm) 0 0;
}

.skeleton-panel {
    min-height: 220px;
    border-radius: var(--asp-radius-sm);
}

@keyframes skeleton-pulse {
    from {
        opacity: 1;
    }

    to {
        opacity: 0.45;
    }
}
</style>
