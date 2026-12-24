<script setup lang="ts">
/**
 * 页面 03 学者门户：只读消费 /api/v1/scholars/{id}。
 * 两个板块各自有 panelStatus，任一板块不可用时其余板块照常展示，不把整页判为失败。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import ScholarTimeline from '@/components/ScholarTimeline.vue'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { ApiError, api } from '@/api/client'
import type { ScholarPortal } from '@/api/contract'
import { formatAsOf } from '@/api/format'

const route = useRoute()
const status = ref<'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'>('loading')
const portal = ref<ScholarPortal | null>(null)
const failure = ref<ApiError | null>(null)

const scholarId = computed(() => String(route.params.id ?? ''))
const counts = computed(() => portal.value?.outputCounts ?? null)
const fieldsState = computed(() => portal.value?.panelStatus.researchFields.state ?? 'unavailable')
const countsState = computed(() => portal.value?.panelStatus.outputCounts.state ?? 'unavailable')

let sequence = 0
async function load(): Promise<void> {
    const current = ++sequence
    status.value = 'loading'
    failure.value = null
    try {
        const result = await api.getScholarPortal(scholarId.value)
        if (sequence !== current) return
        portal.value = result
        status.value = 'ready'
    } catch (error) {
        if (sequence !== current) return
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '门户读取失败')
        failure.value = apiError
        status.value = apiError.isForbidden
            ? 'forbidden'
            : apiError.isNotFound
              ? 'notFound'
              : 'error'
    }
}

watch(scholarId, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="PROFILE / 03" en="SCHOLAR PROFILE"
            :title="portal ? portal.scholar.name + '的学者门户' : '学者门户'">
            <RouterLink class="text-link" to="/scholars">← 学者目录</RouterLink>
        </PageHeading>

        <StatePanel v-if="status === 'loading'" kind="loading" title="正在读取门户" message="正在从网关读取学者档案与板块状态。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看该门户"
            message="当前身份没有访问该学者门户的权限。">
            <ActionButton to="/scholars" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'notFound'" kind="empty" title="未找到该学者档案"
            message="档案可能已合并、撤下或链接有误。">
            <ActionButton to="/scholars" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="门户暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>

        <div v-else-if="portal" class="detail-layout">
            <aside class="profile-panel dark-panel">
                <div class="record-meta">
                    <span class="mono">#{{ portal.scholar.id }}</span>
                    <span class="tag">{{ portal.scholar.claimState === 'claimed' ? '已认领' : '未认领' }}</span>
                </div>
                <h2>{{ portal.scholar.name }}</h2>
                <p>{{ portal.scholar.institutionNames.join('、') || '机构未详' }}</p>
                <div class="profile-rule" />
                <span class="eyebrow">ORCID</span>
                <p class="mono">{{ portal.scholar.orcid ?? '未提供' }}</p>
                <p class="fine-print">门户版本 {{ portal.version }}</p>
                <ActionButton :to="`/profile/manage?scholar=${portal.scholar.id}`" text="维护此门户" size="sm" />
                <ActionButton v-if="portal.scholar.claimState === 'unclaimed'"
                    :to="`/claim?scholar=${portal.scholar.id}`" variant="signal" text="认领此门户" size="sm" />
            </aside>

            <section class="profile-outputs">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / RESEARCH FIELDS</span>
                        <h2>研究领域</h2>
                    </div>
                    <span class="tag" :class="{ muted: fieldsState !== 'ready' }">
                        {{ fieldsState }}{{ fieldsState === 'stale' ? ' · ' + formatAsOf(portal.panelStatus.researchFields.dataAsOf) : '' }}
                    </span>
                </div>
                <p v-if="fieldsState === 'unavailable'" class="muted">
                    该板块暂时不可用；其余板块不受影响，数据时间 {{ formatAsOf(portal.panelStatus.researchFields.dataAsOf) }}。
                </p>
                <ul v-else class="keyword-links">
                    <li v-for="field in portal.researchFields ?? []" :key="field">
                        <RouterLink :to="{ path: '/search', query: { field } }">{{ field }} ↗</RouterLink>
                    </li>
                </ul>

                <div class="section-heading">
                    <div>
                        <span class="eyebrow">PANEL / OUTPUT COUNTS</span>
                        <h2>成果计数</h2>
                    </div>
                    <span class="tag" :class="{ muted: countsState !== 'ready' }">
                        {{ countsState }}{{ countsState === 'stale' ? ' · ' + formatAsOf(portal.panelStatus.outputCounts.dataAsOf) : '' }}
                    </span>
                </div>
                <p v-if="countsState === 'unavailable'" class="muted">
                    该板块暂时不可用；研究领域与门户档案仍可查看。
                </p>
                <div v-else-if="counts" class="profile-count">
                    <div v-for="key in (['paper', 'patent', 'project', 'award'] as const)" :key="key">
                        <strong class="mono">{{ counts[key] }}</strong>
                        <span>{{ { paper: '论文', patent: '专利', project: '项目', award: '获奖' }[key] }}</span>
                    </div>
                </div>
                <p class="fine-print">
                    计数只统计可公开、未归并、未删除的成果；数据时间 {{ formatAsOf(portal.panelStatus.outputCounts.dataAsOf) }}。
                </p>
                <ActionButton text="按成果类型继续检索" size="sm"
                    @click="$router.push({ path: '/search', query: { q: portal.scholar.name } })" />
                <ScholarTimeline :key="scholarId" :id="scholarId" />
            </section>
        </div>
    </div>
</template>
