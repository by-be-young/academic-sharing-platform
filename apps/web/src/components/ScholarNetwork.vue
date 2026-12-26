<script setup lang="ts">
import { computed, ref, watch } from 'vue'

import Icon from './Icon.vue'
import PlotFrame from './PlotFrame.vue'
import type { Network } from '@/api/statistics'

/**
 * 学者合作网络图（P3 升级、P10 焦点邻域）：沿用 PlotFrame 的键盘与滑动切换；
 * 边自一端绘制进入、节点错峰出现，当前学者与合作路径节点用信号黄强调。
 * 节点多时默认展示焦点学者、直接合作者与合作路径节点，焦点居中；可切换完整网络。
 * 坐标只由当前显示节点计算，节点、边权、度中心度均来自当前快照；
 * 下方折叠列表给出当前视图每个节点的编号与度中心度，作为图的等价文本。
 */
const props = defineProps<{ graph: Network; focus: string; path: string[] }>()

const view = ref<'ego' | 'full'>('ego')
watch(
    () => props.focus,
    () => {
        view.value = 'ego'
    },
)

const allNodeIds = computed(() => new Set(props.graph.nodes.map((node) => node.id)))
const hasFocus = computed(() => allNodeIds.value.has(props.focus))
const displayView = computed(() => (view.value === 'ego' && hasFocus.value ? 'ego' : 'full'))

/** 焦点邻域节点：焦点本人、直接合作者与合作路径节点（路径节点可能不在直接合作者中） */
const egoIds = computed(() => {
    const ids = new Set<string>()
    if (!hasFocus.value) return ids
    ids.add(props.focus)
    for (const edge of props.graph.edges) {
        if (edge.source === props.focus) ids.add(edge.target)
        if (edge.target === props.focus) ids.add(edge.source)
    }
    for (const id of props.path) {
        if (allNodeIds.value.has(id)) ids.add(id)
    }
    return ids
})

/** 焦点邻域边：与焦点直接相连的关系，以及当前合作路径上的关系 */
const egoEdges = computed(() =>
    props.graph.edges.filter(
        (edge) =>
            edge.source === props.focus ||
            edge.target === props.focus ||
            onPath(edge.source, edge.target),
    ),
)

const viewNodes = computed(() => {
    if (displayView.value === 'full') return props.graph.nodes
    return props.graph.nodes.filter((node) => egoIds.value.has(node.id))
})
const viewEdges = computed(() => (displayView.value === 'full' ? props.graph.edges : egoEdges.value))

const nodes = computed(() => {
    const list = viewNodes.value
    const count = list.length
    const focusCentered = displayView.value === 'ego' && hasFocus.value
    const others = list.filter((node) => node.id !== props.focus)

    if (focusCentered) {
        const radiusX = others.length <= 6 ? 168 : 232
        const radiusY = others.length <= 6 ? 108 : 142
        const dot = others.length > 24 ? 6 : others.length > 12 ? 7 : 9
        return list.map((node) => {
            if (node.id === props.focus) return { ...node, x: 320, y: 190, dot: 12 }
            const index = others.findIndex((item) => item.id === node.id)
            const angle = (index * Math.PI * 2) / Math.max(others.length, 1) - Math.PI / 2
            return {
                ...node,
                x: 320 + Math.cos(angle) * radiusX,
                y: 190 + Math.sin(angle) * radiusY,
                dot,
            }
        })
    }

    const radius = count <= 1 ? 0 : 148
    const dot = count > 45 ? 4 : count > 24 ? 6 : 10
    return list.map((node, index) => {
        const angle = (index * Math.PI * 2) / count - Math.PI / 2
        return {
            ...node,
            x: 320 + Math.cos(angle) * radius * 1.4,
            y: 190 + Math.sin(angle) * radius,
            dot,
        }
    })
})

/** 常显标签：焦点邻域在超过 12 人时只保留焦点、路径节点与度中心度最高的 6 位合作者 */
const labelledIds = computed(() => {
    if (displayView.value === 'full') {
        return new Set(nodes.value.length <= 12 ? nodes.value.map((node) => node.id) : [props.focus])
    }
    const ids = new Set<string>()
    if (hasFocus.value) ids.add(props.focus)
    for (const id of props.path) {
        if (allNodeIds.value.has(id)) ids.add(id)
    }
    const others = nodes.value
        .filter((node) => node.id !== props.focus && !ids.has(node.id))
        .sort((a, b) => b.degreeCentrality - a.degreeCentrality)
    const extra = nodes.value.length <= 12 ? others.length : 6
    for (const node of others.slice(0, extra)) ids.add(node.id)
    return ids
})

const labels = computed(() => nodes.value.map((node) => node.name + ' · 度中心度 ' + formatDegree(node.degreeCentrality)))
const positions = computed(() => new Map(nodes.value.map((node) => [node.id, node])))

/** 度中心度是 0–1 的小数，展示保留 4 位并去掉无效尾零，避免底栏出现超长小数 */
function formatDegree(value: number): string {
    if (!Number.isFinite(value)) return '—'
    const fixed = Math.abs(value) >= 0.0001 ? value.toFixed(4) : value.toPrecision(3)
    return fixed.replace(/\.?0+$/, '')
}

const ariaLabel = computed(
    () =>
        `学者合作网络（${displayView.value === 'ego' ? '焦点邻域' : '完整网络'}）：${nodes.value.length} 个节点，${viewEdges.value.length} 条合作关系`,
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
        <ul class="st-net-summary" aria-label="当前网络视图概览">
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="user" :size="16" /></span>
                <span>{{ displayView === 'ego' ? '邻域节点' : '节点' }}</span>
                <strong class="mono">{{ nodes.length }}</strong>
            </li>
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="share" :size="16" /></span>
                <span>{{ displayView === 'ego' ? '直接关系' : '合作关系' }}</span>
                <strong class="mono">{{ viewEdges.length }}</strong>
            </li>
            <li>
                <span class="st-net-chip-icon" aria-hidden="true"><Icon name="network" :size="16" /></span>
                <span>计算范围</span>
                <strong class="mono">{{ graph.calculationNodeCount }}<small>人</small></strong>
            </li>
        </ul>
        <div class="st-net-scope">
            <div class="st-net-scope-switch" role="group" aria-label="网络视图切换">
                <button
                    type="button"
                    class="st-net-scope-btn"
                    :class="{ 'is-active': displayView === 'ego' }"
                    :aria-pressed="displayView === 'ego'"
                    :disabled="!hasFocus"
                    @click="view = 'ego'"
                >
                    <Icon name="user" :size="15" aria-hidden="true" />
                    <span>焦点邻域</span>
                    <span class="mono">{{ hasFocus ? egoIds.size : graph.nodes.length }}</span>
                </button>
                <button
                    type="button"
                    class="st-net-scope-btn"
                    :class="{ 'is-active': displayView === 'full' }"
                    :aria-pressed="displayView === 'full'"
                    @click="view = 'full'"
                >
                    <Icon name="network" :size="15" aria-hidden="true" />
                    <span>完整网络</span>
                    <span class="mono">{{ graph.nodes.length }}</span>
                </button>
            </div>
            <p class="st-net-scope-note">
                {{
                    displayView === 'ego'
                        ? `焦点学者居中，外圈为直接合作者与合作路径节点；完整网络共 ${graph.nodes.length} 个节点、${graph.edges.length} 条关系。`
                        : `当前显示快照内全部 ${graph.nodes.length} 个节点与 ${graph.edges.length} 条关系，可切回焦点邻域细读。`
                }}
            </p>
        </div>
        <p class="sr-only">
            计算范围 {{ graph.calculationNodeCount }} 人 · 当前显示 {{ nodes.length }} 个节点、{{ viewEdges.length }} 条关系
        </p>

        <PlotFrame title="合作网络" :labels="labels" v-slot="{ index, select }">
            <svg class="network-figure st-network-svg" viewBox="0 0 640 380" role="img" :aria-label="ariaLabel">
                <line
                    v-for="(edge, edgeIndex) in viewEdges"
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
                        v-if="labelledIds.has(node.id)"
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
                        <Icon name="share" :size="12" aria-hidden="true" />{{ formatDegree(node.degreeCentrality) }}
                    </span>
                </li>
            </ul>
        </details>
    </template>
</template>