<script setup lang="ts">
/**
 * 首页学科地形缩略图：纯 SVG 等轴测地形块，按学科切换等高线、同心环与层状纹理。
 * 仅作装饰，不表达真实地理或统计坐标；颜色沿用档案工业风令牌。
 */
withDefaults(defineProps<{ scene: number }>(), { scene: 0 })
</script>

<template>
    <svg class="disc-thumb" viewBox="0 0 320 140" fill="none" aria-hidden="true" focusable="false">
        <g class="dt-ticks">
            <path d="M14 132h292" />
            <path d="M34 132v-5M76 132v-3M118 132v-5M160 132v-3M202 132v-5M244 132v-3M286 132v-5" />
        </g>
        <path class="dt-base" d="M22 102 156 38l142 64-134 32z" />
        <g class="dt-grid">
            <path d="M52 88 188 120M84 72 220 104M120 56 256 88" />
            <path d="M64 90 196 54M104 108 236 72M144 126 276 90" />
        </g>

        <template v-if="scene === 0">
            <path class="dt-contour is-soft" d="M56 102 156 54l108 48-104 25z" />
            <path class="dt-contour is-mid" d="M96 101 156 70l72 31-72 17z" />
            <path class="dt-contour is-strong" d="M130 100 156 86l46 14-46 10z" />
            <path class="dt-ridge" d="M84 92 122 82l28 7 36-19 46 20" />
            <g class="dt-nodes">
                <circle cx="122" cy="82" r="3.4" />
                <circle cx="186" cy="70" r="3.4" />
                <circle cx="232" cy="90" r="3.4" />
                <path d="M122 82 186 70 232 90" />
            </g>
        </template>

        <template v-else-if="scene === 1">
            <path class="dt-contour is-soft" d="M90 102c0-13 31-23 70-23s70 10 70 23-31 23-70 23-70-10-70-23z" />
            <path class="dt-contour is-mid" d="M112 100c0-10 21-18 48-18s48 8 48 18-21 18-48 18-48-8-48-18z" />
            <path class="dt-contour is-strong" d="M136 98c0-7 11-12 24-12s24 5 24 12-11 12-24 12-24-5-24-12z" />
            <path class="dt-ridge" d="M160 42v56M46 98h228" />
            <g class="dt-nodes">
                <circle cx="160" cy="56" r="3.4" />
                <circle cx="160" cy="98" r="3.4" />
            </g>
        </template>

        <template v-else>
            <path class="dt-contour is-soft" d="M52 108 156 60l112 50-108 25z" />
            <path class="dt-contour is-mid" d="M72 98 161 58l101 42-101 22z" />
            <path class="dt-contour is-strong" d="M100 88 164 58l80 33-80 19z" />
            <g class="dt-nodes">
                <circle cx="120" cy="94" r="2.6" />
                <circle cx="152" cy="80" r="2.6" />
                <circle cx="184" cy="92" r="2.6" />
                <circle cx="212" cy="102" r="2.6" />
            </g>
        </template>

        <circle class="dt-mark" cx="272" cy="34" r="7" />
    </svg>
</template>

<style scoped>
.disc-thumb {
    display: block;
    width: 100%;
    height: 100%;
}

.dt-ticks path {
    stroke: var(--asp-line);
    stroke-width: 1;
}

.dt-base {
    fill: var(--asp-panel);
    stroke: var(--asp-line-strong);
    stroke-width: 1;
}

.dt-grid path {
    stroke: var(--asp-line);
    stroke-width: 0.8;
    opacity: 0.7;
}

.dt-contour {
    stroke: var(--asp-ink);
    stroke-width: 1;
}

.dt-contour.is-soft {
    fill: color-mix(in srgb, var(--asp-ink) 5%, transparent);
    stroke: var(--asp-line-strong);
}

.dt-contour.is-mid {
    fill: color-mix(in srgb, var(--asp-ink) 12%, transparent);
    stroke: var(--asp-line-strong);
}

.dt-contour.is-strong {
    fill: color-mix(in srgb, var(--asp-ink) 24%, transparent);
    stroke: var(--asp-ink);
}

.dt-ridge {
    stroke: var(--asp-ink);
    stroke-width: 1.4;
    stroke-linecap: round;
    stroke-linejoin: round;
}

.dt-nodes path {
    stroke: var(--asp-line-strong);
    stroke-width: 1;
    stroke-dasharray: 3 4;
}

.dt-nodes circle {
    fill: var(--asp-panel);
    stroke: var(--asp-ink);
    stroke-width: 1.4;
}

.dt-mark {
    fill: var(--asp-signal);
    stroke: var(--asp-ink);
    stroke-width: 1.2;
}
</style>