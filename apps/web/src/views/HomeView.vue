<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import type { RouteLocationRaw } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import DisciplineThumb from '@/components/DisciplineThumb.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import TerrainMap from '@/components/TerrainMap.vue'
import TypeSeal from '@/components/TypeSeal.vue'
import type { IconName } from '@/components/icons'
import { api } from '@/api/client'
import wordmarkSvg from '@/assets/brand/wordmark.svg?raw'
import { BROWSE_SORT, BROWSE_TYPES } from '@/api/browse'
import type { OutputType, SearchResult } from '@/api/contract'
import { authorLine, fieldLabel, formatCount, formatRelatedDate, typeLabel } from '@/api/format'

const query = ref('')
/** 首页概览与检索入口同口径：默认包含合成数据，可切换为仅真实数据。 */
const showMock = ref(true)
const router = useRouter()
const route = useRoute()

/**
 * 概览卡片的锚点入口（学科方向、成果类型）：地址已带同一哈希时 RouterLink 只会产生重复导航，
 * 路由不会再次滚动，这里主动把目标区块滚入视野，保证每次点击都有响应。
 */
function onMetricClick(target: RouteLocationRaw): void {
    if (typeof target !== 'string' || !target.startsWith('#') || route.hash !== target) return
    document.getElementById(target.slice(1))?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

/** 关闭“显示合成数据”时，首页各成果入口携带同一开关，跳转后的检索范围与首页计数一致。 */
const mockQuery = computed<Record<string, string>>((): Record<string, string> => (showMock.value ? {} : { includeMock: 'false' }))

function archiveQuery(extra: Record<string, string> = {}): Record<string, string> {
    return { ...extra, ...mockQuery.value }
}

function search(): void {
    const q = query.value.trim()
    router.push({ path: '/archive/outputs', query: { ...(q ? { q } : {}), ...mockQuery.value } })
}

/** 首屏快捷入口与顶端检索区保持既有结构，不在本批改动。 */
const quickLinks: { to: string; icon: IconName; label: string }[] = [
    { to: '/archive/outputs', icon: 'archive', label: '成果检索' },
    { to: '/archive/scholars', icon: 'user', label: '学者门户' },
    { to: '/stats/overview', icon: 'stats', label: '统计分析' },
    { to: '/workbench', icon: 'grid', label: '工作台' },
]

/** 首页下半区直接消费线上检索接口，不再展示与线上数据脱节的本地演示卡片。 */
const live = ref<SearchResult | null>(null)
const liveState = ref<'loading' | 'ready' | 'error'>('loading')
const liveError = ref('')
let liveSequence = 0

async function loadLive(): Promise<void> {
    const current = ++liveSequence
    liveState.value = 'loading'
    liveError.value = ''
    try {
        const response = await api.searchOutputs({
            type: [...BROWSE_TYPES],
            sort: BROWSE_SORT,
            size: 3,
            includeMock: showMock.value,
            facets: ['type', 'field', 'year'],
        })
        if (current !== liveSequence) return
        live.value = response
        liveState.value = 'ready'
    } catch (error) {
        if (current !== liveSequence) return
        live.value = null
        liveState.value = 'error'
        liveError.value = error instanceof Error && error.message ? error.message : '线上数据读取失败'
    }
}

onMounted(() => { void loadLive() })

function onShowMockChange(): void {
    void loadLive()
}

const liveReady = computed(() => liveState.value === 'ready' && live.value !== null)

const liveFields = computed(() =>
    (live.value?.facets.field ?? [])
        .filter((bucket) => bucket.value !== 'UNCLASSIFIED')
        .map((bucket) => ({ ...bucket, name: fieldLabel(bucket.value) })),
)

const overview = computed<{ key: string; label: string; en: string; icon: IconName; value: number | null; to: RouteLocationRaw }[]>(() => [
    { key: 'outputs', label: '成果档案', en: 'OUTPUTS', icon: 'archive', value: liveReady.value ? live.value!.total : null, to: { path: '/archive/outputs', query: mockQuery.value } },
    { key: 'fields', label: '学科方向', en: 'FIELDS', icon: 'book', value: liveReady.value ? liveFields.value.length : null, to: '#hm-disciplines' },
    { key: 'types', label: '成果类型', en: 'TYPES', icon: 'grid', value: liveReady.value ? live.value!.facets.type.length : null, to: '#hm-types' },
])

const typeOrder: OutputType[] = ['paper', 'patent', 'project', 'award']

const typeStats = computed(() => {
    const buckets = live.value?.facets.type ?? []
    const total = live.value?.total ?? 0
    return typeOrder.map((value) => {
        const count = buckets.find((bucket) => bucket.value === value)?.count ?? 0
        return {
            value,
            label: typeLabel(value),
            count,
            share: total > 0 ? Math.round((count / total) * 100) : 0,
            to: { path: '/archive/outputs', query: archiveQuery({ type: value }) },
        }
    })
})

const typeAria = computed(() => {
    if (!liveReady.value) return '成果类型占比读取中'
    return `成果类型占比：${typeStats.value.map((item) => `${item.label} ${item.count} 项`).join('，')}`
})

const fieldStats = computed(() => {
    const buckets = [...liveFields.value].sort((a, b) => b.count - a.count || a.value.localeCompare(b.value))
    const total = live.value?.total ?? 0
    const max = Math.max(1, ...buckets.map((bucket) => bucket.count))
    return buckets.map((field, index) => ({
        code: field.value,
        name: field.name,
        count: field.count,
        scene: index % 3,
        ratio: field.count / max,
        share: total > 0 ? Math.round((field.count / total) * 100) : 0,
        to: { path: '/archive/outputs', query: archiveQuery({ field: field.value, sort: 'recency' }) },
    }))
})

/** 首页只展示成果数前 8 个学科（宽屏 4×2 卡与两列四行条），首屏地形取同一排序的前 3 个。 */
const featuredFields = computed(() => fieldStats.value.slice(0, 8))
const heroFields = computed(() => fieldStats.value.slice(0, 3).map(({ code, name, count }) => ({ code, name, count })))
const latest = computed(() => (liveReady.value ? live.value!.items.slice(0, 3) : []))
const maxCitations = computed(() => Math.max(1, ...latest.value.map((item) => item.citationCount ?? 0)))
</script>

<template>
    <div class="home wrap hm-home">
        <!-- 首屏保持 P5 结构与样式不变 -->
        <section class="atlas hm-hero">
            <div class="atlas-intro hm-intro">
                <div class="atlas-kicker mono"><i aria-hidden="true"></i> 学术成果分享平台</div>
                <h1 class="hm-lockup">
                    <span class="hm-lockup-art" v-html="wordmarkSvg"></span>
                </h1>
                <p class="hm-tagline">循作者与学科，探寻研究脉络。</p>
                <form role="search" @submit.prevent="search">
                    <label class="sr-only" for="home-query">检索学术成果</label>
                    <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="7" /><path d="m15 15 6 6" /></svg>
                    <input id="home-query" v-model="query" type="search" placeholder="标题、作者、关键词" aria-keyshortcuts="/" />
                    <kbd aria-hidden="true">/</kbd>
                    <ActionButton text="检索" :rail="false" size="sm" variant="signal" type="submit" />
                </form>
                <nav class="hm-quick" aria-label="首页快捷入口">
                    <RouterLink
                        v-for="(link, index) in quickLinks"
                        :key="link.to"
                        class="hm-quick-link"
                        :style="{ '--i': index }"
                        :to="link.to"
                    >
                        <span class="hm-quick-icon" aria-hidden="true"><Icon :name="link.icon" :size="20" /></span>
                        <span class="hm-quick-label">{{ link.label }}</span>
                        <span class="hm-quick-arrow" aria-hidden="true">↗</span>
                    </RouterLink>
                </nav>
                <a class="browse-index hm-scroll" href="#archive-overview">
                    <span aria-hidden="true">↓</span> 浏览档案 <small class="mono">ARCHIVE INDEX</small>
                </a>
            </div>
            <TerrainMap :fields="heroFields" :state="liveState" />
        </section>

        <section id="archive-overview" class="hm-overview" aria-label="线上成果数据概况">
            <header class="hm-overview-head">
                <div class="hm-overview-title">
                    <span class="eyebrow">LIVE OVERVIEW</span>
                    <h2>档案概览</h2>
                </div>
                <span v-if="liveState === 'loading'" class="demo-label hm-legend"><Icon name="running" :size="13" aria-hidden="true" />读取中</span>
                <button v-else-if="liveState === 'error'" type="button" class="demo-label hm-legend hm-retry" @click="loadLive">
                    <Icon name="reset" :size="13" aria-hidden="true" />读取失败，重试
                </button>
                <span v-else class="demo-label hm-legend"><Icon name="info" :size="13" aria-hidden="true" />线上检索数据</span>
                <label class="arc-mock-toggle hm-mock-toggle" for="home-include-mock">
                    <input
                        id="home-include-mock"
                        type="checkbox"
                        :checked="showMock"
                        @change="showMock = ($event.target as HTMLInputElement).checked; onShowMockChange()"
                    />
                    <span>显示合成数据</span>
                </label>
            </header>

            <div class="hm-metrics">
                <RouterLink
                    v-for="(stat, index) in overview"
                    :key="stat.key"
                    class="hm-metric hm-metric-link"
                    :style="{ '--i': index }"
                    :to="stat.to"
                    :aria-label="`${stat.label} ${formatCount(stat.value)}，点击查看`"
                    @click="onMetricClick(stat.to)"
                >
                    <span class="hm-metric-icon" aria-hidden="true"><Icon :name="stat.icon" :size="20" /></span>
                    <div class="hm-metric-body">
                        <span class="hm-metric-num mono">{{ formatCount(stat.value) }}</span>
                        <span class="hm-metric-label">{{ stat.label }}</span>
                        <span class="hm-metric-en mono">{{ stat.en }}</span>
                    </div>
                    <span class="hm-metric-go" aria-hidden="true"><Icon name="forward" :size="18" /></span>
                </RouterLink>
            </div>

            <p v-if="liveState === 'error'" class="hm-live-error" role="alert">
                <Icon name="warning" :size="16" aria-hidden="true" />
                <span>线上成果暂时读取失败（{{ liveError }}）。可重试，或直接进入成果检索。</span>
                <button type="button" class="hm-inline-btn" @click="loadLive">重试</button>
                <RouterLink class="hm-inline-btn" :to="{ path: '/archive/outputs', query: mockQuery }">进入成果检索</RouterLink>
            </p>

            <div class="hm-distributions">
                <article id="hm-types" class="hm-dist">
                    <header class="hm-dist-head">
                        <span class="eyebrow">OUTPUT TYPES</span>
                        <h3>成果类型占比</h3>
                    </header>
                    <div class="hm-type-bar" role="img" :aria-label="typeAria">
                        <span
                            v-for="(type, index) in typeStats"
                            :key="type.value"
                            class="hm-type-seg"
                            :class="`is-t${index}`"
                            :style="{ flexGrow: Math.max(1, type.count), '--i': index }"
                        ><i></i></span>
                    </div>
                    <ul class="hm-type-legend">
                        <li v-for="type in typeStats" :key="type.value">
                            <RouterLink class="hm-type-link" :to="type.to" :aria-label="`${type.label} ${liveReady ? type.count : '读取中'} 项，点击查看`">
                                <TypeSeal :type="type.value" compact />
                                <span class="hm-type-name">{{ type.label }}</span>
                                <strong class="mono">{{ liveReady ? formatCount(type.count) : '—' }}</strong>
                                <span class="hm-type-go" aria-hidden="true">→</span>
                            </RouterLink>
                        </li>
                    </ul>
                </article>

                <article class="hm-dist">
                    <header class="hm-dist-head">
                        <span class="eyebrow">DISCIPLINES</span>
                        <h3>学科分布<MethodHelp topic="fields" /></h3>
                    </header>
                    <ul v-if="featuredFields.length" class="hm-field-bars">
                        <li v-for="(field, index) in featuredFields" :key="field.code">
                            <RouterLink class="hm-field-link" :to="field.to" :aria-label="`${field.name} ${field.count} 项，占 ${field.share}%，点击查看`">
                                <div class="hm-field-line">
                                    <span><span class="mono hm-field-code">{{ field.code }}</span>{{ field.name }}</span>
                                    <strong class="mono">{{ formatCount(field.count) }}<small> / {{ field.share }}%</small></strong>
                                </div>
                                <div class="hm-bar" role="img" :aria-label="`${field.name} ${field.count} 项，占 ${field.share}%`">
                                    <i :style="{ '--ratio': field.ratio, '--i': index }"></i>
                                </div>
                            </RouterLink>
                        </li>
                    </ul>
                    <p v-else class="hm-live-placeholder">{{ liveState === 'error' ? '学科数据读取失败，请重试' : '正在读取线上学科…' }}</p>
                </article>
            </div>
        </section>

        <section id="hm-disciplines" class="home-section hm-section" aria-labelledby="hm-discipline-title">
            <div class="section-heading hm-section-head">
                <div>
                    <span class="eyebrow">01 / EXPLORE BY DISCIPLINE</span>
                    <h2 id="hm-discipline-title">按学科浏览</h2>
                </div>
                <RouterLink class="text-link" :to="{ path: '/archive/outputs', query: mockQuery }">全部成果 ↗</RouterLink>
            </div>
            <div v-if="featuredFields.length" class="discipline-grid">
                <RouterLink
                    v-for="(field, index) in featuredFields" :key="field.code"
                    class="discipline-card hm-disc-card"
                    :style="{ '--i': index }"
                    :to="field.to"
                    :aria-label="`${field.name}，${field.count} 项成果，点击查看`"
                >
                    <div class="hm-disc-thumb">
                        <DisciplineThumb :scene="field.scene" />
                    </div>
                    <div class="hm-disc-content">
                        <div class="hm-disc-meta">
                            <span class="mono">0{{ index + 1 }} / {{ field.code }}</span>
                            <span class="mono hm-disc-share">占 {{ field.share }}%</span>
                        </div>
                        <h3>{{ field.name }}</h3>
                        <span class="eyebrow">CODE {{ field.code }}</span>
                        <div class="hm-bar hm-disc-bar" role="img" :aria-label="`${field.name}共 ${field.count} 项成果`">
                            <i :style="{ '--ratio': field.ratio, '--i': index }"></i>
                        </div>
                        <div class="discipline-bottom">
                            <strong class="mono">{{ formatCount(field.count) }}</strong>
                            <span>项成果</span>
                            <span class="hm-disc-go">查看 <b aria-hidden="true">→</b></span>
                        </div>
                    </div>
                </RouterLink>
            </div>
            <p v-else class="hm-live-placeholder hm-live-placeholder--section">
                {{ liveState === 'error' ? '线上学科暂时读取失败，点击上方“重试”刷新。' : '正在读取线上学科…' }}
            </p>
        </section>

        <section class="home-section home-latest hm-section" aria-labelledby="hm-latest-title">
            <div class="section-heading hm-section-head">
                <div>
                    <span class="eyebrow">02 / RECENT ADDITIONS</span>
                    <h2 id="hm-latest-title">最近归档</h2>
                </div>
                <RouterLink class="text-link" :to="{ path: '/archive/outputs', query: archiveQuery({ type: 'paper', sort: 'recency' }) }">
                    浏览论文 ↗
                </RouterLink>
            </div>
            <div v-if="latest.length" class="hm-output-grid">
                <RouterLink
                    v-for="(item, index) in latest"
                    :key="item.id"
                    class="hm-output-card"
                    :style="{ '--i': index }"
                    :to="{ name: 'output-detail', params: { id: item.id } }"
                    :aria-label="`${item.title}，点击查看成果详情`"
                >
                    <header class="hm-card-top">
                        <TypeSeal :type="item.type" />
                        <span class="hm-card-field mono">{{ typeLabel(item.type) }} · {{ formatRelatedDate(item.relatedDate) }}</span>
                        <span class="hm-card-year mono">{{ item.relatedDate?.value ?? '未知' }}</span>
                    </header>
                    <h3 class="hm-card-title">{{ item.title }}</h3>
                    <div class="hm-card-authors">
                        <span class="hm-avatars" aria-hidden="true">
                            <ScholarAvatar v-for="person in item.authors.slice(0, 3)" :key="person.id" :name="person.name" size="sm" />
                        </span>
                        <span class="hm-author-names">{{ authorLine(item.authors.map((person) => person.name)) }}</span>
                    </div>
                    <div class="hm-cite">
                        <span class="hm-cite-cap mono">被引</span>
                        <div class="hm-cite-track" role="img" :aria-label="`被引 ${item.citationCount ?? '未知'} 次`">
                            <i :style="{ '--ratio': (item.citationCount ?? 0) / maxCitations, '--i': index }"></i>
                        </div>
                        <strong class="mono">{{ item.citationCount ?? '—' }}</strong>
                    </div>
                    <span class="hm-card-detail">查看详情 <b aria-hidden="true">→</b></span>
                </RouterLink>
            </div>
            <p v-else class="hm-live-placeholder hm-live-placeholder--section">
                {{ liveState === 'error' ? '线上最近归档暂时读取失败，点击上方“重试”刷新。' : '正在读取线上最近归档…' }}
            </p>
        </section>

        <section class="hm-claim" aria-labelledby="hm-claim-title">
            <div class="hm-claim-lead">
                <span class="hm-claim-glyph" aria-hidden="true"><Icon name="claim" :size="30" /></span>
                <div>
                    <span class="eyebrow">YOUR RESEARCH, YOUR PROFILE</span>
                    <h2 id="hm-claim-title">认领学者门户</h2>
                </div>
            </div>
            <ActionButton to="/archive/scholars" text="发现学者门户" variant="signal" :rail="false" />
        </section>
    </div>
</template>