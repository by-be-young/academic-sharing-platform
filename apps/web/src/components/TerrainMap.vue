<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { fields } from '@/data/demo'
import PlotFrame from './PlotFrame.vue'

/** 三座峰对应首页学科入口。沿景深采样高斯山脊，前景逐层遮挡远山。 */
const peaks = [[135, 116], [333, 208], [514, 145]] as const
function height(x: number, depth: number) {
    const rise = peaks.reduce((sum, [center, altitude], i) => {
        const offset = x - center - Math.sin(depth * 5 + i * 3) * depth * 92
        return sum + altitude * Math.exp(-((offset / (64 + depth * 42)) ** 2))
    }, 0)
    return 280 + depth * 130 - rise * (1 - depth)
        + (Math.sin(x / 19 + depth * 8) * 9 + Math.sin(x / 7 - depth * 4) * 3) * (1 - depth)
}
const ridges = Array.from({ length: 54 }, (_, row) => {
    const points = Array.from({ length: 161 }, (_, i) => i * 4 + ',' + height(i * 4, row / 54).toFixed(1))
    return 'M' + points.join(' L') + ' V410 H0 Z'
})
const labels = fields.map(field => field.name)
</script>
<template>
    <PlotFrame title="学科地形" :labels="labels">
        <template #default="{ index, select }">
            <svg viewBox="0 0 640 400" role="img" aria-label="学科地形示意图">
                <circle cx="460" cy="133" r="82" fill="var(--asp-signal)" />
                <path v-for="(d, i) in ridges" :key="i" :d="d" fill="var(--asp-panel)"
                    stroke="var(--asp-coast)" :stroke-opacity="0.9 - i / 85" :stroke-width="i % 6 ? 1 : 2" />
                <g v-for="([x], i) in peaks" :key="x" :transform="'translate(' + x + ' ' + height(x, 0) + ')'"
                    class="plot-mark" @click="select(i)">
                    <path d="M0 0V-35" stroke="currentColor" />
                    <circle r="9" :fill="index === i ? 'var(--asp-signal)' : 'var(--asp-panel)'" stroke="currentColor" stroke-width="2" />
                    <rect x="-30" y="-60" width="60" height="28" rx="5" :fill="index === i ? 'var(--asp-ink)' : 'var(--asp-panel)'" />
                    <text y="-40" text-anchor="middle" :fill="index === i ? 'var(--asp-panel)' : 'currentColor'">{{ fields[i]?.code }}</text>
                    <rect x="-36" y="-65" width="72" height="85" fill="transparent" />
                </g>
            </svg>
        </template>
        <template #action="{ index }">
            <RouterLink class="atlas-link" :to="{ path: '/search', query: { field: fields[index]?.code } }">查看该学科成果 ↗</RouterLink>
        </template>
    </PlotFrame>
</template>
