<script setup lang="ts">
/**
 * 页面 02 学者目录：调用 /api/v1/search/scholars（q 必填）。
 * 结果只含公开档案卡；未认领档案带徽章，不按认领状态过滤。
 * 卡片以缩写圈、机构图标与认领徽章表达身份，结果过多时提示细化姓名而不是伪造分页。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { ApiError, api } from '@/api/client'
import { BROWSE_SORT, BROWSE_YEAR_FROM } from '@/api/browse'
import type { ScholarSearch } from '@/api/contract'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import { navigateShared } from '@/composables/viewTransition'

interface AuthorChip {
    id: string
    name: string
}

const route = useRoute()
const router = useRouter()
const keyword = ref('')
const status = ref<'idle' | 'loading' | 'ready' | 'forbidden' | 'error'>('idle')
const result = ref<ScholarSearch | null>(null)
const failure = ref<ApiError | null>(null)
const authorChips = ref<AuthorChip[]>([])
const bootstrapping = ref(false)
const terms = computed(() => (typeof route.query.q === 'string' ? route.query.q.trim() : ''))
const truncated = computed(() => !!result.value && result.value.total > result.value.items.length)
let run = 0

function search(): void {
    router.push({ query: keyword.value.trim() ? { q: keyword.value.trim() } : {} })
}

function clearKeyword(): void {
    keyword.value = ''
    router.push({ query: {} })
}

/** 保留真实 href，组合键与中键可继续在新标签页打开。 */
function scholarHref(id: string): string {
    return router.resolve({ name: 'scholar-detail', params: { id } }).href
}

/** 缩写圈从目录卡变形到学者门户的档案卡；组合键与中键保留浏览器默认行为。 */
function openScholar(event: MouseEvent, id: string): void {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
        return
    }
    event.preventDefault()
    void navigateShared(`scholar:${id}`, () => router.push({ name: 'scholar-detail', params: { id } }))
}

/**
 * 无关键词时不再停在空态：读取最近线上成果，去重收集作者作为“最近成果作者速览”，
 * 并自动用首位作者姓名发起一次合法检索（学者检索 q 必填）。
 * 若最近成果没有作者信息或请求失败，则降级为提示输入姓名的空态。
 */
async function bootstrapAuthors(token: number): Promise<void> {
    bootstrapping.value = true
    status.value = 'idle'
    result.value = null
    try {
        const recent = await api.searchOutputs({
            yearFrom: BROWSE_YEAR_FROM,
            sort: BROWSE_SORT,
            size: 8,
        })
        if (token !== run) return
        const seen = new Set<string>()
        const chips: AuthorChip[] = []
        for (const item of recent.items ?? []) {
            for (const author of item.authors ?? []) {
                if (!author.id || !author.name || seen.has(author.id)) continue
                seen.add(author.id)
                chips.push({ id: author.id, name: author.name })
                if (chips.length >= 8) break
            }
            if (chips.length >= 8) break
        }
        authorChips.value = chips
        bootstrapping.value = false
        if (!chips.length) return
        status.value = 'loading'
        await router.replace({ name: 'scholars', query: { q: chips[0].name } })
    } catch {
        if (token !== run) return
        bootstrapping.value = false
    }
}

async function load(): Promise<void> {
    const token = ++run
    keyword.value = terms.value
    if (!terms.value) {
        // 已有速览作者（例如用户清空了关键词）时直接回到首位作者，不停留在空态。
        if (authorChips.value.length) {
            await router.replace({ name: 'scholars', query: { q: authorChips.value[0].name } })
            return
        }
        await bootstrapAuthors(token)
        return
    }
    status.value = 'loading'
    failure.value = null
    try {
        const response = await api.searchScholars({ q: terms.value, page: 1, size: 20 })
        if (token !== run) return
        result.value = response
        status.value = 'ready'
    } catch (error) {
        if (token !== run) return
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '学者检索失败')
        failure.value = apiError
        result.value = null
        status.value = apiError.isForbidden ? 'forbidden' : 'error'
    }
}

watch(
    () => route.query.q,
    () => void load(),
    { immediate: true },
)
</script>

<template>
    <div class="wrap arc-page">
        <header class="arc-masthead">
            <div class="arc-masthead-main">
                <span class="eyebrow">ARCHIVE / 02 · SCHOLAR DIRECTORY</span>
                <h1>学者目录</h1>
            </div>
            <dl class="arc-masthead-stats" aria-label="当前检索概况">
                <div>
                    <dt>命中</dt>
                    <dd class="mono">{{ status === 'ready' ? (result?.total ?? 0) : '—' }}</dd>
                </div>
                <div>
                    <dt>显示</dt>
                    <dd class="mono">{{ result?.items.length ?? 0 }}</dd>
                </div>
            </dl>
        </header>

        <form class="arc-searchbar" role="search" @submit.prevent="search">
            <span class="arc-searchbar-icon" aria-hidden="true"><Icon name="search" :size="20" /></span>
            <label class="sr-only" for="scholar-query">检索学者</label>
            <input
                id="scholar-query"
                v-model="keyword"
                type="search"
                :placeholder="authorChips[0] ? `按姓名检索学者，例如 ${authorChips[0].name}` : '输入姓名检索学者'"
                autocomplete="off"
            />
            <button
                v-if="keyword.trim()"
                type="button"
                class="arc-searchbar-clear"
                aria-label="清空关键词"
                @click="clearKeyword"
            >
                <Icon name="close" :size="16" />
            </button>
            <ActionButton text="查找学者" size="sm" variant="signal" :rail="false" type="submit" />
        </form>

        <nav v-if="authorChips.length" class="arc-author-strip" aria-label="最近成果作者速览">
            <span class="arc-author-strip-label">
                <Icon name="user" :size="15" aria-hidden="true" />
                <span>最近成果作者</span>
            </span>
            <div class="arc-author-chips">
                <RouterLink
                    v-for="author in authorChips"
                    :key="author.id"
                    :to="{ name: 'scholars', query: { q: author.name } }"
                    class="arc-author-chip"
                    :class="{ 'is-active': author.name === terms }"
                    :aria-current="author.name === terms ? 'page' : undefined"
                >
                    <ScholarAvatar :name="author.name" size="sm" />
                    <span class="arc-author-chip-name">{{ author.name }}</span>
                </RouterLink>
            </div>
        </nav>

        <div v-if="status === 'loading' || bootstrapping" class="arc-scholar-grid" aria-hidden="true">
            <SkeletonBlock v-for="card in 6" :key="card" variant="card" :count="1" label="正在检索学者" />
        </div>
        <StatePanel
            v-else-if="status === 'forbidden'"
            kind="forbidden"
            title="无权检索学者"
            message="当前身份没有访问学者检索的权限。"
        >
            <ActionButton text="返回成果档案" size="sm" to="/archive/outputs" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'error'"
            kind="error"
            title="学者检索暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`"
        >
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'idle'"
            kind="empty"
            art="search"
            title="暂时没有可速览的作者"
            message="最近成果暂未提供可识别的作者姓名；请在上方输入学者姓名进行检索。"
        />
        <StatePanel
            v-else-if="!result || result.items.length === 0"
            kind="empty"
            art="search"
            title="没有匹配的学者"
            message="试试更短的姓名，或确认是否使用了全名。"
        />

        <template v-else>
            <div class="arc-scholar-grid">
                <a
                    v-for="(scholar, index) in result.items"
                    :key="scholar.id"
                    :href="scholarHref(scholar.id)"
                    class="arc-scholar scholar-card"
                    @click="openScholar($event, scholar.id)"
                >
                    <span class="arc-scholar-index mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
                    <div class="arc-scholar-top">
                        <ScholarAvatar :name="scholar.name" size="md" :data-vt="`scholar:${scholar.id}`" />
                        <StatusBadge
                            :tone="scholar.claimState === 'claimed' ? 'success' : 'neutral'"
                            :icon="scholar.claimState === 'claimed' ? 'claim' : 'unclaimed'"
                            :label="scholar.claimState === 'claimed' ? '已认领' : '未认领'"
                        />
                    </div>
                    <h2 class="arc-scholar-name">{{ scholar.name }}</h2>
                    <p class="arc-scholar-inst">
                        <Icon name="building" :size="16" />
                        <span>{{ scholar.institutionNames.join('、') || '机构未详' }}</span>
                    </p>
                    <div class="arc-scholar-foot">
                        <span class="mono arc-scholar-id">#{{ scholar.id }}</span>
                        <span class="arc-card-arrow" aria-hidden="true"><Icon name="forward" :size="20" /></span>
                    </div>
                    <span class="arc-scholar-rule" aria-hidden="true" />
                </a>
            </div>
            <p v-if="truncated" class="arc-hint">
                <Icon name="info" :size="16" />
                仅显示前 {{ result.items.length }} 位，共 {{ result.total }} 位；请补充姓名关键词缩小范围。
            </p>
        </template>
    </div>
</template>