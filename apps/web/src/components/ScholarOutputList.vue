<script setup lang="ts">
/**
 * 学者门户成果列表/时间线共用组件：数据为契约 OutputSummary，保留 relatedDate 精度。
 * 加载、空态、403、错误与分页各自呈现，失败时保留学者身份与其他区域。
 */
import { RouterLink } from 'vue-router'
import type { ApiError } from '@/api/client'
import type { OutputSummary } from '@/api/contract'
import { authorLine, formatRelatedDate, precisionLabel, typeLabel } from '@/api/format'
import ActionButton from '@/components/ActionButton.vue'
import StatePanel from '@/components/StatePanel.vue'

withDefaults(
    defineProps<{
        items: OutputSummary[]
        total: number
        page: number
        size: number
        status: 'idle' | 'loading' | 'ready' | 'forbidden' | 'error'
        error?: ApiError | null
        mode?: 'list' | 'timeline'
        emptyText?: string
    }>(),
    { error: null, mode: 'list', emptyText: '暂无该类成果' },
)

const emit = defineEmits<{ retry: []; page: [nextPage: number] }>()

function totalPages(total: number, size: number): number {
    return Math.max(1, Math.ceil(total / Math.max(1, size)))
}
</script>
<template>
    <div class="scholar-output-list" :class="{ 'is-timeline': mode === 'timeline' }">
        <StatePanel v-if="status === 'loading'" kind="loading" title="正在读取成果" message="正在从网关读取该学者成果。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看这些成果" message="当前身份没有访问该列表的权限。">
            <ActionButton text="重试" size="sm" @click="emit('retry')" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="成果列表暂时不可用"
            :message="`${error?.message ?? '请求失败'}（traceId: ${error?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="emit('retry')" />
        </StatePanel>
        <StatePanel v-else-if="status === 'idle'" kind="empty" title="请选择条件" message="选择成果类型与浏览方式后读取。" />
        <StatePanel v-else-if="items.length === 0" kind="empty" :title="emptyText" message="当前类型与页码下没有可公开的成果。" />
        <template v-else>
            <div class="output-list">
                <article v-for="item in items" :key="item.id" class="output-row">
                    <div v-if="mode === 'timeline'" class="timeline-date">
                        <span class="mono">{{ formatRelatedDate(item.relatedDate) }}</span>
                        <small class="muted">{{ precisionLabel(item.relatedDate.precision) }}</small>
                    </div>
                    <div class="output-content">
                        <div class="record-meta">
                            <span class="tag">{{ typeLabel(item.type) }}</span>
                            <span>{{ formatRelatedDate(item.relatedDate) }}</span>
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
                        <small>{{ item.type === 'paper' ? '被引' : '档案记录' }}</small>
                        <RouterLink :to="`/outputs/${item.id}`" class="round-link" :aria-label="`查看${item.title}`">↗</RouterLink>
                    </div>
                </article>
            </div>
            <div v-if="total > size" class="pagination">
                <span>第 {{ page }} / {{ totalPages(total, size) }} 页，共 {{ total }} 条</span>
                <nav aria-label="成果分页">
                    <button type="button" :disabled="page <= 1" aria-label="上一页" @click="emit('page', page - 1)">‹</button>
                    <button type="button" :disabled="page >= totalPages(total, size)" aria-label="下一页"
                        @click="emit('page', page + 1)">›</button>
                </nav>
            </div>
        </template>
    </div>
</template>
