<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
/**
 * 页面 04 成果详情：档案栏、正文、来源追溯、来源完整度与相关成果。
 * 详情失败按状态整页处理：403 整页无权限、404 未找到；相关成果、来源完整度与补充信息失败只降级各自板块。
 * 排版：左侧深色档案栏用图标加值的元信息网格与类型专属字段；右侧正文小节可折叠；
 * 来源追溯用时间轴；完整度用三段刻度加缺失字段芯片；相关成果用横向卡片条。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import { ApiError, api } from '@/api/client'
import type { OutputDetail, OutputSummary, RelatedResults, SourceCompleteness, TypeDetails } from '@/api/contract'
import { authorLine, fieldLabel, formatRelatedDate } from '@/api/format'
import { usePanel } from '@/api/usePanel'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import MeterBar from '@/components/MeterBar.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatePanel from '@/components/StatePanel.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import TimelineRail from '@/components/TimelineRail.vue'
import TypeSeal from '@/components/TypeSeal.vue'
import type { IconName } from '@/components/icons'
import type { TimelineEntry } from '@/components/ui-types'

interface Fact {
    key: string
    label: string
    value: string
    icon: IconName
    mono?: boolean
}

interface AuthorshipEntry extends TimelineEntry {
    order: number | null
    role: string | null
}

interface SourceEntry extends TimelineEntry {
    url: string
    collectedAt: string
    license: string | null
}

const LINK_LABELS: Record<'source' | 'dataset' | 'code', string> = {
    source: '来源',
    dataset: '数据集',
    code: '代码',
}

const route = useRoute()
const status = ref<'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'>('loading')
const detail = ref<OutputDetail | null>(null)
const related = ref<RelatedResults | null>(null)
const completeness = ref<SourceCompleteness | null>(null)
const relatedFailed = ref(false)
const completenessFailed = ref(false)
const failure = ref<ApiError | null>(null)

const outputId = computed(() => String(route.params.id ?? ''))
const details = computed<TypeDetails | null>(() => detail.value?.typeDetails ?? null)
const supplement = usePanel(api.getSupplement)

const sample = computed(() => detail.value?.summary.title.startsWith('SYNTHETIC'))
const copyMessage = ref('')
let sequence = 0

/** 档案栏元信息网格：图标 + 标签 + 值。 */
const metaFacts = computed<Fact[]>(() => {
    const info = detail.value
    if (!info) return []
    return [
        { key: 'date', label: '来源日期', value: formatRelatedDate(info.summary.relatedDate), icon: 'calendar', mono: true },
        {
            key: 'citation',
            label: '被引',
            value: info.summary.citationCount === null ? '未知' : String(info.summary.citationCount),
            icon: 'quote',
            mono: true,
        },
        { key: 'field', label: '领域', value: info.fields.map((field) => fieldLabel(field)).join('、') || '未分类', icon: 'tag' },
        {
            key: 'institution',
            label: '机构',
            value: info.institutions.map((institution) => institution.name).join('、') || '机构未详',
            icon: 'building',
        },
    ]
})

/** 类型专属字段：按契约判别列展开为图标行，不拼接自定义字段。 */
const typeFacts = computed<Fact[]>(() => {
    const value = details.value
    if (!value) return []
    if (value.type === 'paper') {
        return [
            { key: 'venue', label: '期刊 / 会议', value: value.venue ?? '未收录', icon: 'book' },
            { key: 'doi', label: 'DOI', value: value.doi ?? '未收录', icon: 'link', mono: true },
        ]
    }
    if (value.type === 'patent') {
        return [
            { key: 'number', label: '专利号', value: value.patentNumber ?? '未收录', icon: 'id-card', mono: true },
            { key: 'application', label: '申请日', value: formatRelatedDate(value.applicationDate), icon: 'calendar', mono: true },
            { key: 'grant', label: '授权日', value: formatRelatedDate(value.grantDate), icon: 'calendar', mono: true },
            { key: 'legal', label: '法律状态', value: value.legalStatus ?? '未收录', icon: 'info' },
            { key: 'inventors', label: '发明人', value: value.inventors.join('、') || '未收录', icon: 'user' },
            { key: 'applicants', label: '申请人', value: value.applicants.join('、') || '未收录', icon: 'building' },
        ]
    }
    if (value.type === 'project') {
        return [
            { key: 'number', label: '项目编号', value: value.projectNumber ?? '未收录', icon: 'id-card', mono: true },
            { key: 'principal', label: '负责人', value: value.principal ?? '未收录', icon: 'user' },
            { key: 'institution', label: '依托机构', value: value.institution?.name ?? '未收录', icon: 'building' },
            {
                key: 'period',
                label: '起止',
                value: `${formatRelatedDate(value.startDate)} – ${formatRelatedDate(value.endDate)}`,
                icon: 'calendar',
                mono: true,
            },
        ]
    }
    return [
        { key: 'name', label: '奖项', value: value.awardName ?? '未收录', icon: 'award' },
        { key: 'level', label: '等级', value: value.level ?? '未收录', icon: 'rank' },
        { key: 'year', label: '年度', value: value.awardYear === null ? '未收录' : String(value.awardYear), icon: 'calendar', mono: true },
        { key: 'recipients', label: '获奖者', value: value.recipients.join('、') || '未收录', icon: 'user' },
        { key: 'institution', label: '机构', value: value.institution?.name ?? '未收录', icon: 'building' },
    ]
})

const authorshipEntries = computed<AuthorshipEntry[]>(() =>
    (detail.value?.authorships ?? []).map((author) => ({
        key: `${author.scholarId}-${author.authorOrder ?? 'x'}`,
        title: author.name,
        order: author.authorOrder,
        role: author.role,
        icon: 'user' as IconName,
        tone: 'ink' as const,
    })),
)

const sourceEntries = computed<SourceEntry[]>(() =>
    (detail.value?.sources ?? []).map((source) => ({
        key: source.sourceId,
        title: source.sourceId,
        url: source.url,
        collectedAt: source.collectedAt,
        license: source.license ?? null,
        icon: 'database' as IconName,
        tone: 'ink' as const,
    })),
)

const completenessAria = computed(() => {
    const value = completeness.value
    if (!value) return '来源完整度'
    const missing = value.missingFields.length ? value.missingFields.join('、') : '无'
    return `来源完整度：已挂接 ${value.sourceCount} 条，已准入 ${value.registeredSourceCount} 条，缺失字段 ${missing}，口径 ${value.ruleVersion}`
})

const relatedBasis = computed(() => {
    const basis = related.value?.basis ?? 'publicTitleAndKeywords'
    return basis === 'publicTitleAndKeywords' ? '依据：公开标题与关键词' : basis
})

async function copyCitation(): Promise<void> {
    if (!detail.value || details.value?.type !== 'paper') return
    const current = sequence
    const { summary } = detail.value
    const authors = summary.authors.map((author) => author.name).join('、') || '作者未收录'
    const year = summary.relatedDate.value?.slice(0, 4) || '年份未收录'
    const { venue, doi } = details.value
    const prefix = sample.value ? '【合成样例】' : ''
    const citation = prefix + [authors, summary.title, venue, year,
        doi ? 'DOI: ' + doi : '成果编号 ' + summary.id].filter(Boolean).join('. ')
    try {
        await navigator.clipboard.writeText(citation)
        if (current === sequence) copyMessage.value = '引用已复制'
    } catch {
        if (current === sequence) copyMessage.value = '复制失败，请检查剪贴板权限。'
    }
}

async function load(): Promise<void> {
    const current = ++sequence
    copyMessage.value = ''
    related.value = null
    completeness.value = null
    failure.value = null
    relatedFailed.value = false
    completenessFailed.value = false
    if (!detail.value || detail.value.summary.id !== outputId.value) status.value = 'loading'
    try {
        const output = await api.getOutput(outputId.value)
        if (current !== sequence) return
        detail.value = output
        status.value = 'ready'
    } catch (error) {
        if (current !== sequence) return
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '详情读取失败')
        detail.value = null
        failure.value = apiError
        status.value = apiError.isForbidden ? 'forbidden' : apiError.isNotFound ? 'notFound' : 'error'
        return
    }
    // 补充信息独立于正文、相关成果和来源完整度。
    void supplement.load(outputId.value)
    const [relatedResult, completenessResult] = await Promise.allSettled([
        api.getRelated(outputId.value),
        api.getSourceCompleteness(outputId.value),
    ])
    if (current !== sequence) return
    if (relatedResult.status === 'fulfilled') related.value = relatedResult.value
    else relatedFailed.value = true
    if (completenessResult.status === 'fulfilled') completeness.value = completenessResult.value
    else completenessFailed.value = true
}

/** 相关成果卡片与时间轴条目共用的摘要展示。 */
function relatedDate(item: OutputSummary): string {
    return formatRelatedDate(item.relatedDate)
}

watch(outputId, () => void load(), { immediate: true })
</script>

<template>
    <div class="wrap arc-page">
        <StatePanel
            v-if="status === 'loading'"
            kind="loading"
            title="正在读取成果"
            message="正在从网关读取成果详情与来源。"
        />
        <StatePanel
            v-else-if="status === 'forbidden'"
            kind="forbidden"
            title="无权查看这项成果"
            message="该成果未公开，当前身份不是署名学者，也没有数据治理或认领审核权限。"
        >
            <ActionButton :to="{ name: 'search' }" text="返回成果档案" size="sm" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'notFound'"
            kind="empty"
            title="未找到这项成果"
            message="成果可能已归并、删除或链接有误。"
        >
            <ActionButton :to="{ name: 'search' }" text="返回成果档案" size="sm" />
        </StatePanel>
        <StatePanel
            v-else-if="status === 'error'"
            kind="error"
            title="成果暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`"
        >
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>

        <template v-else-if="detail">
            <div class="arc-record-layout">
                <aside class="arc-record-panel dark-panel" aria-label="成果档案信息">
                    <div class="arc-record-panel-head">
                        <TypeSeal :type="detail.summary.type" :data-vt="`output:${detail.summary.id}`" />
                        <span class="mono arc-record-number">#{{ detail.summary.id }}</span>
                    </div>

                    <span class="eyebrow">ARCHIVE METADATA</span>
                    <ul class="arc-fact-grid">
                        <li v-for="fact in metaFacts" :key="fact.key">
                            <span class="arc-fact-icon" aria-hidden="true"><Icon :name="fact.icon" :size="16" /></span>
                            <span class="arc-fact-body">
                                <span class="arc-fact-label">{{ fact.label }}</span>
                                <span class="arc-fact-value" :class="{ mono: fact.mono }">{{ fact.value }}</span>
                            </span>
                        </li>
                    </ul>

                    <span class="eyebrow">TYPE DETAILS</span>
                    <dl class="arc-type-facts">
                        <div v-for="fact in typeFacts" :key="fact.key">
                            <dt>
                                <Icon :name="fact.icon" :size="16" />
                                <span>{{ fact.label }}</span>
                            </dt>
                            <dd :class="{ mono: fact.mono }">{{ fact.value }}</dd>
                        </div>
                    </dl>
                </aside>

                <div class="arc-record-main">
                    <article class="arc-record-body record-body">
                        <header class="arc-record-head">
                            <div class="arc-record-overline">
                                <span class="eyebrow">RESEARCH OUTPUT / {{ formatRelatedDate(detail.summary.relatedDate) }}</span>
                                <span v-if="sample" class="demo-label">合成样例</span>
                            </div>
                            <h1 class="record-title">{{ detail.summary.title }}</h1>
                            <div class="arc-record-authors">
                                <RouterLink
                                    v-for="author in detail.summary.authors"
                                    :key="author.id"
                                    class="arc-author"
                                    :to="{ name: 'scholar-detail', params: { id: author.id } }"
                                >
                                    <ScholarAvatar :name="author.name" size="sm" />
                                    <span class="arc-author-name">{{ author.name }}</span>
                                    <StatusBadge v-if="author.claimState === 'unclaimed'" icon="unclaimed" label="未认领" />
                                    <Icon name="external" :size="16" />
                                </RouterLink>
                            </div>
                            <div class="arc-record-tools">
                                <ActionButton
                                    v-if="details?.type === 'paper'"
                                    class="arc-copy"
                                    text="复制引用"
                                    size="sm"
                                    :rail="false"
                                    icon="⧉"
                                    @click="copyCitation"
                                />
                                <span role="status" class="arc-copy-msg" :class="{ 'is-error': copyMessage.includes('失败') }">
                                    <template v-if="copyMessage">
                                        <Icon :name="copyMessage === '引用已复制' ? 'check' : 'warning'" :size="16" />
                                        {{ copyMessage }}
                                    </template>
                                </span>
                            </div>
                        </header>

                        <details class="arc-fold" open>
                            <summary class="arc-fold-head">
                                <span class="arc-fold-icon" aria-hidden="true"><Icon name="file" :size="20" /></span>
                                <span class="arc-fold-titles">
                                    <span class="eyebrow">01 / ABSTRACT</span>
                                    <h3 class="arc-fold-title">摘要</h3>
                                </span>
                                <span class="arc-fold-chevron" aria-hidden="true"><Icon name="expand" :size="16" /></span>
                            </summary>
                            <div class="arc-fold-body">
                                <p v-if="detail.abstract">{{ detail.abstract }}</p>
                                <p v-else class="arc-quiet">来源未提供摘要，本页不生成摘要。</p>
                            </div>
                        </details>

                        <details class="arc-fold" open>
                            <summary class="arc-fold-head">
                                <span class="arc-fold-icon" aria-hidden="true"><Icon name="rows" :size="20" /></span>
                                <span class="arc-fold-titles">
                                    <span class="eyebrow">02 / AUTHORSHIPS</span>
                                    <h3 class="arc-fold-title">署名顺序</h3>
                                </span>
                                <span class="arc-fold-chevron" aria-hidden="true"><Icon name="expand" :size="16" /></span>
                            </summary>
                            <div class="arc-fold-body">
                                <TimelineRail v-if="authorshipEntries.length" :items="authorshipEntries" label="署名顺序">
                                    <template #item="{ item }">
                                        <p class="arc-order-row">
                                            <strong class="mono arc-order-num">{{ (item as AuthorshipEntry).order ?? '—' }}</strong>
                                            <span class="arc-order-name">{{ item.title }}</span>
                                            <span v-if="(item as AuthorshipEntry).role" class="arc-order-role">
                                                {{ (item as AuthorshipEntry).role }}
                                            </span>
                                        </p>
                                    </template>
                                </TimelineRail>
                                <p v-else class="arc-quiet">暂无署名记录。</p>
                            </div>
                        </details>

                        <details class="arc-fold" open>
                            <summary class="arc-fold-head">
                                <span class="arc-fold-icon" aria-hidden="true"><Icon name="tag" :size="20" /></span>
                                <span class="arc-fold-titles">
                                    <span class="eyebrow">03 / KEYWORDS</span>
                                    <h3 class="arc-fold-title">关键词</h3>
                                </span>
                                <span class="arc-fold-chevron" aria-hidden="true"><Icon name="expand" :size="16" /></span>
                            </summary>
                            <div class="arc-fold-body">
                                <div v-if="detail.keywords.length" class="arc-keywords">
                                    <RouterLink
                                        v-for="word in detail.keywords"
                                        :key="word"
                                        class="arc-keyword"
                                        :title="word"
                                        :to="{ name: 'search', query: { q: word, searchIn: 'keyword' } }"
                                    >
                                        <span>{{ word }}</span>
                                        <Icon name="external" :size="16" />
                                    </RouterLink>
                                </div>
                                <p v-else class="arc-quiet">来源未提供关键词。</p>
                            </div>
                        </details>

                        <details class="arc-fold" open>
                            <summary class="arc-fold-head">
                                <span class="arc-fold-icon" aria-hidden="true"><Icon name="source" :size="20" /></span>
                                <span class="arc-fold-titles">
                                    <span class="eyebrow">04 / SOURCES</span>
                                    <h3 class="arc-fold-title">来源追溯</h3>
                                </span>
                                <span class="arc-fold-chevron" aria-hidden="true"><Icon name="expand" :size="16" /></span>
                            </summary>
                            <div class="arc-fold-body">
                                <TimelineRail v-if="sourceEntries.length" :items="sourceEntries" label="来源追溯" dense>
                                    <template #item="{ item }">
                                        <p class="arc-source-id mono">{{ item.title }}</p>
                                        <p class="arc-source-meta">
                                            <a
                                                class="arc-source-link"
                                                :href="(item as SourceEntry).url"
                                                rel="noreferrer noopener"
                                                target="_blank"
                                            >
                                                {{ (item as SourceEntry).url }}
                                            </a>
                                        </p>
                                        <p class="arc-source-meta mono">
                                            采集 {{ (item as SourceEntry).collectedAt }}
                                            <template v-if="(item as SourceEntry).license"> · {{ (item as SourceEntry).license }}</template>
                                        </p>
                                    </template>
                                </TimelineRail>
                                <p v-else class="arc-quiet">该成果尚无公开来源记录。</p>
                            </div>
                        </details>

                        <details class="arc-fold supplement" open>
                            <summary class="arc-fold-head">
                                <span class="arc-fold-icon" aria-hidden="true"><Icon name="sparkle" :size="20" /></span>
                                <span class="arc-fold-titles">
                                    <span class="eyebrow">05 / SUPPLEMENT</span>
                                    <h3 class="arc-fold-title">补充信息</h3>
                                </span>
                                <StatusBadge
                                    v-if="supplement.data?.generated"
                                    tone="info"
                                    icon="sparkle"
                                    label="自动生成"
                                />
                                <span class="arc-fold-chevron" aria-hidden="true"><Icon name="expand" :size="16" /></span>
                            </summary>
                            <div class="arc-fold-body">
                                <SkeletonBlock
                                    v-if="supplement.loading"
                                    variant="text"
                                    :count="2"
                                    label="正在读取补充信息"
                                />
                                <p v-else-if="supplement.message" class="arc-quiet">
                                    <Icon name="warning" :size="16" />
                                    补充信息暂时无法读取。
                                </p>
                                <template v-else-if="supplement.data">
                                    <p v-if="supplement.data.generated" class="arc-supp-origin mono">
                                        <MethodHelp topic="supplement" />来源：{{ detail.sources.map((s) => s.attribution || s.url).join('、') || '未提供' }}
                                    </p>
                                    <ul v-if="supplement.data.questions.length" class="arc-supp-list">
                                        <li v-for="question in supplement.data.questions" :key="question">
                                            <span class="arc-supp-label"><Icon name="help" :size="16" />研究问题</span>
                                            <span>{{ question }}</span>
                                        </li>
                                    </ul>
                                    <ul v-if="supplement.data.contributions.length" class="arc-supp-list">
                                        <li v-for="item in supplement.data.contributions" :key="item">
                                            <span class="arc-supp-label"><Icon name="check" :size="16" />研究贡献</span>
                                            <span>{{ item }}</span>
                                        </li>
                                    </ul>
                                    <p v-else class="arc-quiet">
                                        <Icon name="check" :size="16" />
                                        研究贡献：暂无补充信息
                                    </p>
                                    <ul v-if="supplement.data.links.length" class="arc-supp-list">
                                        <li v-for="link in supplement.data.links" :key="link.url">
                                            <span class="arc-supp-label">
                                                <Icon
                                                    :name="link.kind === 'code' ? 'code' : link.kind === 'dataset' ? 'dataset' : 'link'"
                                                    :size="16"
                                                />
                                                {{ LINK_LABELS[link.kind] }}
                                            </span>
                                            <a
                                                v-if="/^https?:\/\//i.test(link.url)"
                                                class="arc-source-link"
                                                :href="link.url"
                                                target="_blank"
                                                rel="noopener noreferrer"
                                            >{{ link.url }}</a>
                                            <span v-else class="mono">{{ link.url }}</span>
                                        </li>
                                    </ul>
                                    <p v-else class="arc-quiet">
                                        <Icon name="link" :size="16" />
                                        相关链接：暂无补充信息
                                    </p>
                                </template>
                            </div>
                        </details>

                        <section class="arc-completeness notice" aria-label="来源完整度">
                            <header class="arc-completeness-head">
                                <h3><span class="arc-completeness-icon" aria-hidden="true"><Icon name="check" :size="20" /></span>来源完整度<MethodHelp topic="sources" /></h3>
                                <span v-if="completeness" class="arc-rule mono">口径 {{ completeness.ruleVersion }}</span>
                            </header>
                            <p v-if="completenessFailed" class="arc-quiet">
                                <Icon name="warning" :size="16" />
                                完整度暂时无法读取，成果正文与来源仍可查看。
                            </p>
                            <p v-else-if="!completeness" class="arc-quiet">正在读取完整度…</p>
                            <template v-else>
                                <div class="arc-comp-items" role="img" :aria-label="completenessAria">
                                    <div class="arc-comp-item">
                                        <span class="arc-comp-label"><Icon name="link" :size="16" />已挂接来源</span>
                                        <strong class="mono">{{ completeness.sourceCount }}<small>条</small></strong>
                                    </div>
                                    <div class="arc-comp-item">
                                        <span class="arc-comp-label"><Icon name="check" :size="16" />已准入</span>
                                        <strong class="mono">{{ completeness.registeredSourceCount }}<small>条</small></strong>
                                    </div>
                                    <div class="arc-comp-item">
                                        <span class="arc-comp-label"><Icon name="tag" :size="16" />缺失字段</span>
                                        <strong class="mono">{{ completeness.missingFields.length }}<small>项</small></strong>
                                    </div>
                                </div>
                                <MeterBar
                                    :label="`来源准入比例：${completeness.registeredSourceCount} / ${completeness.sourceCount}`"
                                    :value="completeness.registeredSourceCount"
                                    :max="Math.max(1, completeness.sourceCount)"
                                    size="lg"
                                    tone="signal"
                                />
                                <p class="arc-completeness-line">
                                    已挂接 {{ completeness.sourceCount }} 条来源，其中已准入
                                    {{ completeness.registeredSourceCount }} 条；缺失字段：{{
                                        completeness.missingFields.length ? completeness.missingFields.join('、') : '无'
                                    }}（口径 {{ completeness.ruleVersion }}）。此标识不是学术质量评分。
                                </p>
                                <ul v-if="completeness.missingFields.length" class="arc-missing-chips" aria-label="缺失字段清单">
                                    <li v-for="field in completeness.missingFields" :key="field">
                                        <span class="arc-chip-static mono">{{ field }}</span>
                                    </li>
                                </ul>
                            </template>
                        </section>
                    </article>

                    <section class="arc-related" aria-label="相关成果">
                        <div class="arc-related-head">
                            <div>
                                <span class="eyebrow">RELATED / PUBLIC TITLE &amp; KEYWORDS</span>
                                <h2>相关成果<MethodHelp topic="related" /></h2>
                            </div>
                            <span class="arc-basis">{{ relatedBasis }}</span>
                        </div>
                        <p v-if="relatedFailed" class="arc-quiet">
                            <Icon name="warning" :size="16" />
                            相关成果暂时无法读取；正文与来源不受影响。
                        </p>
                        <ol v-else-if="related && related.items.length" class="arc-related-strip">
                            <li v-for="item in related.items" :key="item.id">
                                <RouterLink
                                    class="arc-related-card"
                                    :to="{ name: 'output-detail', params: { id: item.id } }"
                                >
                                    <div class="arc-related-top">
                                        <TypeSeal :type="item.type" compact />
                                        <span class="arc-related-date mono">{{ relatedDate(item) }}</span>
                                    </div>
                                    <p class="arc-related-title">{{ item.title }}</p>
                                    <p class="arc-related-authors">{{ authorLine(item.authors.map((author) => author.name)) }}</p>
                                    <span class="arc-related-arrow" aria-hidden="true"><Icon name="forward" :size="16" /></span>
                                </RouterLink>
                            </li>
                        </ol>
                        <p v-else class="arc-quiet">当前范围没有可公开的相关成果。</p>
                    </section>
                </div>
            </div>
        </template>
    </div>
</template>