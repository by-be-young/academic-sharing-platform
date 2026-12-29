<script setup lang="ts">
/** 将检索关键词在文本中安全分段高亮，不拼接 HTML，避免注入风险。 */
import { computed } from 'vue'

const props = withDefaults(defineProps<{ text: string; terms?: string[] }>(), {
    terms: () => [],
})

interface Part {
    text: string
    hit: boolean
}

function escapeRegExp(value: string): string {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

const parts = computed<Part[]>(() => {
    const text = props.text ?? ''
    const terms = [...new Set(props.terms.map((term) => term.trim()).filter(Boolean))].sort(
        (a, b) => b.length - a.length,
    )
    if (!text || !terms.length) return [{ text, hit: false }]
    const patterns = terms.map((term) =>
        /^[A-Za-z0-9]+$/.test(term) ? `(?<![A-Za-z0-9])${escapeRegExp(term)}(?![A-Za-z0-9])` : escapeRegExp(term),
    )
    const matcher = new RegExp(`(${patterns.join('|')})`, 'gi')
    const lowered = terms.map((term) => term.toLowerCase())
    return text
        .split(matcher)
        .filter((segment) => segment !== '')
        .map((segment) => ({ text: segment, hit: lowered.includes(segment.toLowerCase()) }))
})
</script>

<template>
    <template v-for="(part, index) in parts" :key="index">
        <mark v-if="part.hit" class="arc-hit">{{ part.text }}</mark>
        <template v-else>{{ part.text }}</template>
    </template>
</template>