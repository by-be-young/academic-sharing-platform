<script setup lang="ts">
/**
 * 空状态图形：自绘几何插画（AST-08），只用线条与中性墨色，不使用渐变与外部图片。
 * 纯装饰图形，状态文字与下一步由调用方的状态块提供。
 */
withDefaults(
    defineProps<{
        kind?: 'empty' | 'search' | 'error' | 'forbidden' | 'offline'
        size?: number
    }>(),
    { kind: 'empty', size: 96 },
)
</script>

<template>
    <svg
        class="empty-art"
        :width="size"
        :height="size"
        viewBox="0 0 96 96"
        fill="none"
        stroke-linecap="round"
        stroke-linejoin="round"
        aria-hidden="true"
        focusable="false"
    >
        <g class="art-base">
            <template v-if="kind === 'empty'">
                <path d="M18 30h60v44H18z" />
                <path d="M18 42h60" />
                <path d="M26 22h44" />
            </template>
            <template v-else-if="kind === 'search'">
                <path d="M20 34h34" />
                <path d="M20 48h26" />
                <path d="M20 62h18" />
                <path d="M62 44a14 14 0 1 0 0 28 14 14 0 0 0 0-28" />
            </template>
            <template v-else-if="kind === 'error'">
                <path d="M48 18 84 78H12z" />
            </template>
            <template v-else-if="kind === 'forbidden'">
                <path d="M30 46h36v30H30z" />
                <path d="M38 46V36a10 10 0 0 1 20 0v10" />
            </template>
            <template v-else>
                <path d="M30 62a12 12 0 0 1 2-23.8A16 16 0 0 1 62 36a13 13 0 0 1 2 26z" />
            </template>
        </g>
        <g class="art-accent">
            <template v-if="kind === 'empty'">
                <path d="M40 56h16" />
            </template>
            <template v-else-if="kind === 'search'">
                <path d="M72.5 68.5 82 78" />
            </template>
            <template v-else-if="kind === 'error'">
                <path d="M48 40v18" />
                <path d="M48 66v.5" />
            </template>
            <template v-else-if="kind === 'forbidden'">
                <path d="M48 56v9" />
            </template>
            <template v-else>
                <path d="M26 74 70 26" />
            </template>
        </g>
    </svg>
</template>

<style scoped>
.empty-art {
    display: block;
    flex-shrink: 0;
}

.art-base {
    stroke: var(--asp-ink-muted);
    stroke-width: 2;
}

.art-accent {
    stroke: var(--asp-ink);
    stroke-width: 2.5;
}
</style>
