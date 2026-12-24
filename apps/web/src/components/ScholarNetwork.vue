<script setup lang="ts">
import { computed } from 'vue'
import PlotFrame from './PlotFrame.vue'
import type { Network } from '@/api/statistics'

/** 只计算画布坐标，节点、边权及中心度均来自当前快照。 */
const props = defineProps<{ graph: Network; focus: string; path: string[] }>()
const nodes = computed(() => props.graph.nodes.map((node, index, all) => {
    const angle = index * Math.PI * 2 / all.length
    const radius = all.length === 1 ? 0 : 150
    return { ...node, x: 320 + Math.cos(angle) * radius * 1.5, y: 190 + Math.sin(angle) * radius }
}))
const labels = computed(() => nodes.value.map(node => node.name + ' · 度中心度 ' + node.degreeCentrality))
const positions = computed(() => new Map(nodes.value.map(node => [node.id, node])))
function onPath(a: string, b: string) {
    const index = props.path.indexOf(a)
    return index >= 0 && (props.path[index + 1] === b || props.path[index - 1] === b)
}
</script>

<template>
    <p v-if="!nodes.length">暂无合作节点</p>
    <template v-else>
        <p>计算范围 {{ graph.calculationNodeCount }} 人 · {{ graph.edges.length }} 条合作关系</p>
        <PlotFrame title="合作网络" :labels="labels" v-slot="{ index, select }">
        <svg class="network-figure" viewBox="0 0 640 380" role="img" aria-label="学者合作网络">
            <line v-for="edge in graph.edges" :key="JSON.stringify([edge.source, edge.target])"
                :x1="positions.get(edge.source)?.x" :y1="positions.get(edge.source)?.y"
                :x2="positions.get(edge.target)?.x" :y2="positions.get(edge.target)?.y"
                :stroke="onPath(edge.source, edge.target) ? 'var(--asp-signal)' : 'currentColor'"
                :stroke-width="onPath(edge.source, edge.target) ? 5 : 1">
                <title>{{ positions.get(edge.source)?.name }} 与 {{ positions.get(edge.target)?.name }} · 共同成果 {{ edge.sharedOutputCount }}</title>
            </line>
            <g v-for="(node, i) in nodes" :key="node.id" class="plot-mark" @click="select(i)">
                <circle v-if="i === index" :cx="node.x" :cy="node.y" r="16" style="fill:none;stroke:var(--asp-coast);stroke-width:3" />
                <circle :cx="node.x" :cy="node.y" :r="nodes.length > 45 ? 4 : 10"
                    :class="{ 'is-current': node.id === focus || path.includes(node.id) }"><title>{{ node.name }}</title></circle>
                <text v-if="nodes.length <= 12 || node.id === focus" :x="node.x" :y="node.y - 16" text-anchor="middle">{{ node.name }}</text>
            </g>
        </svg>
        </PlotFrame>
        <details><summary>节点与度中心度</summary>
            <p v-for="node in nodes" :key="node.id">{{ node.name }} · {{ node.id }} · {{ node.degreeCentrality }}</p>
        </details>
    </template>
</template>
