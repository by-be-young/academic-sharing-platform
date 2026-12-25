<script setup lang="ts">
/**
 * 契约 OutputSummary 列表：行视图用于检索结果，卡片视图用于网格浏览。
 * 行内以方章、图标元信息、引用刻度与状态徽章表达要点，悬停或聚焦时右侧滑出速览卡（装饰性重复行内信息）。
 * 只渲染契约字段：缺失引用数显示“—”，未认领作者给出徽章，不补造任何数值。
 */
import { computed } from 'vue'
import { RouterLink } from 'vue-router'

import type { OutputSummary } from '@/api/contract'
import { authorLine, formatRelatedDate } from '@/api/format'

import Icon from './Icon.vue'
import MeterBar from './MeterBar.vue'
import StatusBadge from './StatusBadge.vue'
import TypeSeal from './TypeSeal.vue'

const props = withDefaults(defineProps<{ items: OutputSummary[]; view?: 'rows' | 'cards' }>(), {
    view: 'rows',
})

/** 当前结果集内的最大被引数：刻度条按它归一，缺失不计入。 */
const peakCitations = computed(() => Math.max(1, ...props.items.map((item) => item.citationCount ?? 0)))

function hasUnclaimed(item: OutputSummary): boolean {
    return item.authors.some((author) => author.claimState === 'unclaimed')
}

function claimedCount(item: OutputSummary): number {
    return item.authors.filter((author) => author.claimState === 'claimed').length
}

function citeLabel(item: OutputSummary): string {
    return item.citationCount === null ? '被引：引用未知' : `被引：${item.citationCount} / ${peakCitations.value} 次`
}
</script>

<template>
    <div class="arc-list" :class="`is-${view}`">
        <template v-if="view === 'rows'">
            <article v-for="(item, index) in items" :key="item.id" class="arc-row">
                <span class="arc-row-index mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
                <TypeSeal :type="item.type" compact />
                <div class="arc-row-main">
                    <h3 class="arc-row-title">
                        <RouterLink :to="{ name: 'output-detail', params: { id: item.id } }">{{ item.title }}</RouterLink>
                    </h3>
                    <div class="arc-row-meta">
                        <span class="arc-meta">
                            <Icon name="calendar" :size="16" />
                            <span class="mono">{{ formatRelatedDate(item.relatedDate) }}</span>
                        </span>
                        <span v-if="item.authors[0]?.institutionNames.length" class="arc-meta arc-meta-inst">
                            <Icon name="building" :size="16" />
                            <span>{{ item.authors[0].institutionNames[0] }}</span>
                        </span>
                        <span class="arc-meta arc-meta-authors">
                            <Icon name="user" :size="16" />
                            <span>{{ authorLine(item.authors.map((author) => author.name)) }}</span>
                        </span>
                        <StatusBadge v-if="hasUnclaimed(item)" icon="unclaimed" label="含未认领" />
                    </div>
                </div>
                <div class="arc-row-side">
                    <div class="arc-cite" :class="{ 'is-unknown': item.citationCount === null }">
                        <strong class="mono">{{ item.citationCount ?? '—' }}</strong>
                        <span class="arc-cite-label">
                            <Icon name="quote" :size="16" />
                            {{ item.citationCount === null ? '引用未知' : '被引' }}
                        </span>
                    </div>
                    <MeterBar
                        v-if="item.citationCount !== null"
                        class="arc-row-meter"
                        :label="citeLabel(item)"
                        :value="item.citationCount"
                        :max="peakCitations"
                        size="sm"
                    />
                    <span class="arc-row-arrow" aria-hidden="true"><Icon name="forward" :size="20" /></span>
                </div>

                <div class="arc-peek" aria-hidden="true">
                    <div class="arc-peek-head">
                        <TypeSeal :type="item.type" />
                        <span class="mono">#{{ item.id }}</span>
                    </div>
                    <p class="arc-peek-title">{{ item.title }}</p>
                    <dl class="arc-peek-grid">
                        <div>
                            <dt>日期</dt>
                            <dd class="mono">{{ formatRelatedDate(item.relatedDate) }}</dd>
                        </div>
                        <div>
                            <dt>被引</dt>
                            <dd class="mono">{{ item.citationCount ?? '未知' }}</dd>
                        </div>
                        <div>
                            <dt>作者</dt>
                            <dd class="mono">{{ item.authors.length }} 位</dd>
                        </div>
                        <div>
                            <dt>已认领</dt>
                            <dd class="mono">{{ claimedCount(item) }} / {{ item.authors.length }}</dd>
                        </div>
                    </dl>
                    <span class="arc-peek-hint">
                        <Icon name="forward" :size="16" />
                        查看详情
                    </span>
                </div>
            </article>
        </template>

        <div v-else class="arc-cards">
            <article v-for="item in items" :key="item.id" class="arc-card">
                <div class="arc-card-head">
                    <TypeSeal :type="item.type" />
                    <StatusBadge v-if="hasUnclaimed(item)" icon="unclaimed" label="含未认领" />
                </div>
                <h3 class="arc-card-title">
                    <RouterLink :to="{ name: 'output-detail', params: { id: item.id } }">{{ item.title }}</RouterLink>
                </h3>
                <p class="arc-card-authors">
                    <Icon name="user" :size="16" />
                    <span>{{ authorLine(item.authors.map((author) => author.name)) }}</span>
                </p>
                <div class="arc-card-foot">
                    <span class="arc-meta">
                        <Icon name="calendar" :size="16" />
                        <span class="mono">{{ formatRelatedDate(item.relatedDate) }}</span>
                    </span>
                    <div class="arc-card-cite">
                        <span class="arc-cite-mini" :class="{ 'is-unknown': item.citationCount === null }">
                            <Icon name="quote" :size="16" />
                            <strong class="mono">{{ item.citationCount ?? '—' }}</strong>
                        </span>
                        <MeterBar
                            v-if="item.citationCount !== null"
                            :label="citeLabel(item)"
                            :value="item.citationCount"
                            :max="peakCitations"
                            size="sm"
                        />
                    </div>
                </div>
                <span class="arc-card-arrow" aria-hidden="true"><Icon name="forward" :size="20" /></span>
            </article>
        </div>
    </div>
</template>