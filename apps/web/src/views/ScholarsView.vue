<script setup lang="ts">
/**
 * 页面 02 学者目录：调用 /api/v1/search/scholars（q 必填）。
 * 结果只含公开档案卡；未认领档案带标识，不按认领状态过滤。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { ApiError, api } from '@/api/client'
import type { ScholarSearch } from '@/api/contract'

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const status = ref<'idle' | 'loading' | 'ready' | 'forbidden' | 'error'>('idle')
const result = ref<ScholarSearch | null>(null)
const failure = ref<ApiError | null>(null)
const terms = computed(() => (typeof route.query.q === 'string' ? route.query.q.trim() : ''))

function search(): void {
    router.push({ query: keyword.value.trim() ? { q: keyword.value.trim() } : {} })
}

async function load(): Promise<void> {
    keyword.value = terms.value
    if (!terms.value) {
        status.value = 'idle'
        result.value = null
        return
    }
    status.value = 'loading'
    failure.value = null
    try {
        result.value = await api.searchScholars({ q: terms.value, page: 1, size: 20 })
        status.value = 'ready'
    } catch (error) {
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '学者检索失败')
        failure.value = apiError
        status.value = apiError.isForbidden ? 'forbidden' : 'error'
    }
}

watch(() => route.query.q, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="DIRECTORY / 02" en="SCHOLAR DIRECTORY" title="研究者之间，连接无限。"
            description="按姓名或机构查找公开学者档案。" />
        <form class="search-toolbar" @submit.prevent="search">
            <label class="sr-only" for="scholar-query">检索学者</label>
            <span class="search-symbol" aria-hidden="true">⌕</span>
            <input id="scholar-query" v-model="keyword" type="search" placeholder="按姓名检索" />
            <ActionButton text="查找学者" size="sm" variant="signal" :rail="false" type="submit" />
        </form>

        <div class="section-heading">
            <span class="eyebrow">MATCHED SCHOLARS / {{ String(result?.total ?? 0).padStart(2, '0') }}</span>
            <span class="muted">{{ result ? `第 ${result.page ?? 1} 页 · ${result.size} 条/页` : '输入姓名开始检索' }}</span>
        </div>

        <StatePanel v-if="status === 'loading'" kind="loading" title="正在检索学者" message="正在从网关读取公开学者档案。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权检索学者"
            message="当前身份没有访问学者检索的权限。">
            <ActionButton text="返回成果档案" size="sm" to="/search" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="学者检索暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>
        <StatePanel v-else-if="status === 'idle'" kind="empty" title="先输入姓名"
            message="学者检索需要一个姓名关键词；不接受空查询。" />
        <StatePanel v-else-if="!result || result.items.length === 0" kind="empty" title="没有匹配的学者"
            message="试试更短的姓名，或确认是否使用了全名。" />

        <div v-else class="scholar-grid">
            <RouterLink v-for="scholar in result.items" :key="scholar.id" :to="`/scholars/${scholar.id}`"
                class="scholar-card">
                <div class="record-meta">
                    <span class="mono">#{{ scholar.id }}</span>
                    <span class="tag" :class="{ 'tag-success': scholar.claimState === 'claimed' }">
                        {{ scholar.claimState === 'claimed' ? '已认领' : '未认领' }}
                    </span>
                </div>
                <div class="scholar-card-title">
                    <div>
                        <h2>{{ scholar.name }}</h2>
                        <p>{{ scholar.institutionNames.join('、') || '机构未详' }}</p>
                    </div>
                    <span class="card-arrow" aria-hidden="true">↗</span>
                </div>
            </RouterLink>
        </div>
    </div>
</template>
