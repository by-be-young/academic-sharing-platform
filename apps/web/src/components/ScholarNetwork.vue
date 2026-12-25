<script setup lang="ts">
import { computed } from 'vue'

import Icon from './Icon.vue'
import PlotFrame from './PlotFrame.vue'
import type { Network } from '@/api/statistics'

/**
 * 学者合作网络图（P3 升级）：沿用 PlotFrame 的键盘与滑动切换；
 * 边自一端绘制进入、节点错峰出现，当前学者与合作路径节点用信号黄强调。
 * 坐标只由节点环形布局计算，节点、边权、度中心度均来自当前快照；
 * 下方折叠列表给出每个节点的编号与度中心度，作为图的等价文本。
 */
const props = defineProps<{ graph: Network; focus: string; path: string[] }>()

const nodes = computed(() => {
    const count = props.graph.nodes.length
    const radius = count <= 1 ? 0 : 148
    const dot = count > 45 ? 4 : count > 24 ? 6 : 10
    return props.graph.nodes.map((node, index) => {
        const angle = (index * Math.PI * 2) / count - Math.PI / 2
        return {
            ...node,
            x: 320 + Math.cos(angle) * radius * 1.4,
            y: 190 + Math.sin(angle) * radius,
            dot,
        }
    })
})

const labels = computed(() => nodes.value.map((node) => node.name + ' · 度中心度 ' + node.degreeCentrality))
const positions = computed(() => new Map(nodes.value.map((node) => [node.id, node])))

const ariaLabel = computed(
    () => `学者合作网络：${nodes.value.length} 个节点，${props.graph.edges.length} 条合作关系`,
)

function onPath(a: string, b: string): boolean {
    const index = props.path.indexOf(a)
    return index >= 0 && (props.path[index + 1] === b || props.path[index - 1] === b)
}
</script>

<template>
    <p v-if="!nodes.length" class="st-note is-empty" role="status">
        <Icon name="network" :size="20" aria-hidden="true" />
        <span>暂无合作节点</span>
    </p>
    <template v-else>
        <ul class="st-net-summary" aria-label="网络概览">
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="user" :size="16" /></span>
                <span>节点</span>
                <strong class="mono">{{ nodes.length }}</strong>
            </li>
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="share" :size="16" /></span>
                <span>合作关系</span>
                <strong class="mono">{{ graph.edges.length }}</strong>
            </li>
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="network" :size="16" /></span>
                <span>计算范围</span>
                <strong class="mono">{{ graph.calculationNodeCount }}<small>人</small></strong>
            </li>
        </ul>
        <p class="sr-only">计算范围 {{ graph.calculationNodeCount }} 人 · {{ graph.edges.length }} 条合作关系</p>

        <PlotFrame title="合作网络" :labels="labels" v-slot="{ index, select }">
            <svg class="network-figure st-network-svg" viewBox="0 0 640 380" role="img" :aria-label="ariaLabel">
                <line
                    v-for="(edge, edgeIndex) in graph.edges"
                    :key="JSON.stringify([edge.source, edge.target])"
                    class="st-edge"
                    :class="{ 'is-path': onPath(edge.source, edge.target) }"
                    :style="{ '--i': edgeIndex }"
                    :x1="positions.get(edge.source)?.x"
                    :y1="positions.get(edge.source)?.y"
                    :x2="positions.get(edge.target)?.x"
                    :y2="positions.get(edge.target)?.y"
                    pathLength="1"
                >
                    <title>
                        {{ positions.get(edge.source)?.name }} 与 {{ positions.get(edge.target)?.name }} · 共同成果
                        {{ edge.sharedOutputCount }}
                    </title>
                </line>

                <g
                    v-for="(node, i) in nodes"
                    :key="node.id"
                    class="plot-mark st-node"
                    :class="{
                        'is-focus': node.id === focus,
                        'is-path': path.includes(node.id) && node.id !== focus,
                    }"
                    :style="{ '--i': i }"
                    @click="select(i)"
                >
                    <circle
                        v-if="i === index"
                        class="st-node-ring"
                        :cx="node.x"
                        :cy="node.y"
                        :r="node.dot + 7"
                    />
                    <circle
                        v-if="node.id === focus"
                        class="st-node-halo"
                        :cx="node.x"
                        :cy="node.y"
                        :r="node.dot + 10"
                    />
                    <circle
                        class="st-node-dot"
                        :cx="node.x"
                        :cy="node.y"
                        :r="node.dot"
                    >
                        <title>{{ node.name }}</title>
                    </circle>
                    <text
                        v-if="nodes.length <= 12 || node.id === focus"
                        class="st-node-label"
                        :x="node.x"
                        :y="node.y - node.dot - 8"
                        text-anchor="middle"
                    >
                        {{ node.name }}
                    </text>
                </g>
            </svg>
        </PlotFrame>

        <details class="st-node-list">
            <summary>
                <Icon name="network" :size="16" aria-hidden="true" />
                <span>节点与度中心度</span>
                <span class="st-node-count mono">{{ nodes.length }}</span>
            </summary>
            <ul>
                <li
                    v-for="node in nodes"
                    :key="node.id"
                    :class="{ 'is-focus': node.id === focus }"
                >
                    <span class="st-node-name">{{ node.name }}</span>
                    <span class="st-node-id mono">{{ node.id }}</span>
                    <span class="st-node-degree mono">
                        <Icon name="share" :size="12" aria-hidden="true" />{{ node.degreeCentrality }}
                    </span>
                </li>
            </ul>
        </details>
    </template>
</template>