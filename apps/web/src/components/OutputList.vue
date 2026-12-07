<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { typeName, type OutputSummary } from '@/api/contracts'
import { displayDate } from '@/api/display'

/** 展示网关成果摘要，并保留返回发起页面的路径。 */
defineProps<{ items: readonly OutputSummary[]; compact?: boolean; returnTo?: string }>()
const routeFor = (id: string, from?: string) =>
    ({ name: 'output-detail', params: { id }, query: from ? { from } : {} })
</script>

<template>
    <div class="output-list" :class="{ 'is-compact': compact }">
        <article v-for="(item, index) in items" :key="item.id" class="output-row">
            <span class="output-number mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
            <div class="output-content">
                <div class="record-meta">
                    <span class="tag">{{ typeName(item.type) }}</span>
                    <span>{{ displayDate(item.relatedDate) }}</span>
                </div>
                <h3><RouterLink :to="routeFor(item.id, returnTo)">{{ item.title }}</RouterLink></h3>
                <p v-if="item.authors.length" class="output-authors">
                    <span v-for="(author, position) in item.authors" :key="author.id">
                        {{ position > 0 ? '、' : '' }}<RouterLink :to="{ name: 'scholar-detail', params: { id: author.id },
                            query: returnTo ? { from: returnTo } : {} }">{{ author.name }}</RouterLink>
                        <span v-if="author.institutionNames.length" class="muted"> · {{ author.institutionNames.join('、') }}</span>
                        <span v-if="author.claimState === 'unclaimed'" class="muted"> · 未认领</span>
                    </span>
                </p>
            </div>
            <div class="output-end">
                <span v-if="item.citationCount !== null" class="mono">{{ item.citationCount }}</span>
                <small>{{ item.citationCount !== null ? '引用' : '查看档案' }}</small>
                <RouterLink :to="routeFor(item.id, returnTo)" class="round-link" :aria-label="'查看' + item.title">↗</RouterLink>
            </div>
        </article>
    </div>
</template>
