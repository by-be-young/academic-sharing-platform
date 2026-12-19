<script setup lang="ts">
/**
 * 学者合作网络图：节点与边完全来自 stats-service 的 Network 结果，不在前端重算或补边。
 * 图形之外同时提供可键盘操作的节点按钮与边列表，颜色不承载唯一信息。
 */
import { computed } from 'vue'
import type { NetworkEdge, NetworkNode } from '@/api/contract'

const props = defineProps<{
    nodes: NetworkNode[]
    edges: NetworkEdge[]
    selectedId: string | null
}>()

const emit = defineEmits<{ select: [id: string] }>()

const VIEW_WIDTH = 800
const VIEW_HEIGHT = 360

/** 确定性圆形布局：同一次响应在刷新与重排时位置稳定，不把布局当成图谱事实。 */
const positions = computed(() => {
    const count = props.nodes.length
    const centerX = VIEW_WIDTH / 2
    const centerY = VIEW_HEIGHT / 2 - 10
    const radius = count <= 1 ? 0 : Math.min(140, Math.max(80, count * 16))
    return new Map(
        props.nodes.map((node, index) => {
            const angle = (Math.PI * 2 * index) / Math.max(1, count) - Math.PI / 2
            return [
                node.id,
                {
                    x: Number((centerX + radius * Math.cos(angle)).toFixed(1)),
                    y: Number((centerY + radius * Math.sin(angle)).toFixed(1)),
                },
            ]
        }),
    )
})

const visibleEdges = computed(() =>
    props.edges
        .map((edge) => ({ edge, source: positions.value.get(edge.source), target: positions.value.get(edge.target) }))
        .filter((item): item is { edge: NetworkEdge; source: { x: number; y: number }; target: { x: number; y: number } } =>
            item.source !== undefined && item.target !== undefined,
        ),
)

function select(id: string): void {
    emit('select', id)
}
</script>
<template>
    <svg
        class="network-figure"
        :viewBox="`0 0 ${VIEW_WIDTH} ${VIEW_HEIGHT}`"
        role="img"
        :aria-label="`合作网络图，共 ${nodes.length} 个节点、${edges.length} 条边，节点可通过下方列表选择`"
    >
        <line
            v-for="item in visibleEdges"
            :key="`${item.edge.source}-${item.edge.target}`"
            :x1="item.source.x"
            :y1="item.source.y"
            :x2="item.target.x"
            :y2="item.target.y"
            stroke="currentColor"
            :stroke-width="Math.min(6, 1 + item.edge.sharedOutputCount * 0.5)"
        />
        <g
            v-for="node in nodes"
            :key="node.id"
            role="button"
            tabindex="0"
            :aria-label="`选择学者 ${node.name}`"
            :aria-pressed="selectedId === node.id"
            @click="select(node.id)"
            @keydown.enter.prevent="select(node.id)"
            @keydown.space.prevent="select(node.id)"
        >
            <circle
                :cx="positions.get(node.id)?.x ?? 0"
                :cy="positions.get(node.id)?.y ?? 0"
                :r="selectedId === node.id ? 20 : 16"
                :class="{ 'is-current': selectedId === node.id }"
            />
            <text :x="positions.get(node.id)?.x ?? 0" :y="(positions.get(node.id)?.y ?? 0) + 38" text-anchor="middle">
                {{ node.name }}
            </text>
        </g>
    </svg>
    <div class="pill-tabs" aria-label="网络节点列表">
        <button
            v-for="node in nodes"
            :key="node.id"
            type="button"
            :class="{ 'is-active': selectedId === node.id }"
            :aria-pressed="selectedId === node.id"
            @click="select(node.id)"
        >
            {{ node.name }} · 度 {{ node.degreeCentrality.toFixed(3) }}
        </button>
    </div>
    <p v-if="edges.length" class="fine-print" role="note">
        共同署名边：
        <span v-for="(item, index) in edges" :key="`${item.source}-${item.target}`">
            {{ nodes.find((node) => node.id === item.source)?.name ?? item.source }} —
            {{ nodes.find((node) => node.id === item.target)?.name ?? item.target }}（{{ item.sharedOutputCount }} 项共同有效成果）<span
                v-if="index < edges.length - 1"
            >；</span>
        </span>
    </p>
</template>
