<script setup lang="ts">
/** 契约 OutputSummary 列表：只渲染契约字段，未认领作者带标识，缺失引用数显示“—”。 */
import { RouterLink } from 'vue-router'
import type { OutputSummary } from '@/api/contract'
import { authorLine, formatRelatedDate, typeLabel } from '@/api/format'

defineProps<{ items: OutputSummary[]; compact?: boolean }>()
</script>
<template>
    <div class="output-list" :class="{ 'is-compact': compact }">
        <article v-for="(item, index) in items" :key="item.id" class="output-row">
            <span class="output-number mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
            <div class="output-content">
                <div class="record-meta">
                    <span class="tag">{{ typeLabel(item.type) }}</span>
                    <span>{{ formatRelatedDate(item.relatedDate) }}</span>
                    <span v-if="item.authors[0]?.institutionNames.length">
                        {{ item.authors[0].institutionNames[0] }}
                    </span>
                </div>
                <h3>
                    <RouterLink :to="`/outputs/${item.id}`">{{ item.title }}</RouterLink>
                </h3>
                <p class="output-authors">
                    {{ authorLine(item.authors.map((author) => author.name)) }}
                    <span v-if="item.authors.some((author) => author.claimState === 'unclaimed')" class="muted">
                        · 含未认领学者
                    </span>
                </p>
            </div>
            <div class="output-end">
                <span class="mono">{{ item.citationCount ?? '—' }}</span>
                <small>{{ item.citationCount === null ? '引用未知' : '被引' }}</small>
                <RouterLink :to="`/outputs/${item.id}`" class="round-link" :aria-label="`查看${item.title}`">↗</RouterLink>
            </div>
        </article>
    </div>
</template>
