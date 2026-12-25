<script setup lang="ts">
/**
 * 页面 04 成果详情：详情、来源追溯、来源完整度与相关成果。
 * 详情失败按状态整页处理：403 整页无权限、404 未找到；相关成果与完整度失败只降级局部。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import SummaryList from '@/components/SummaryList.vue'
import { usePanel } from '@/api/usePanel'
import { ApiError, api } from '@/api/client'
import type { OutputDetail, RelatedResults, SourceCompleteness, TypeDetails } from '@/api/contract'
import { formatRelatedDate, typeLabel } from '@/api/format'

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
const linkLabels = { source: '来源', dataset: '数据集', code: '代码' }
const sample = computed(() => detail.value?.summary.title.startsWith('SYNTHETIC'))
const copyMessage = ref('')
let sequence = 0

async function copyCitation(): Promise<void> {
    if (!detail.value || details.value?.type !== 'paper') return
    const current = sequence
    const { summary } = detail.value
    const authors = summary.authors.map(author => author.name).join('、') || '作者未收录'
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
    status.value = 'loading'
    failure.value = null
    relatedFailed.value = false
    completenessFailed.value = false
    try {
        const output = await api.getOutput(outputId.value)
        if (current !== sequence) return
        detail.value = output
        status.value = 'ready'
    } catch (error) {
        if (current !== sequence) return
        const apiError = error instanceof ApiError ? error : new ApiError(0, 50001, '详情读取失败')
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

watch(outputId, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="RECORD / 04" en="OUTPUT RECORD" title="成果详情">
            <RouterLink class="text-link" :to="{ path: '/search', query: { type: 'paper' } }">← 浏览档案</RouterLink>
        </PageHeading>

        <StatePanel v-if="status === 'loading'" kind="loading" title="正在读取成果" message="正在从网关读取成果详情与来源。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看这项成果"
            message="该成果未公开，当前身份不是署名学者，也没有数据治理或认领审核权限。">
            <ActionButton to="/search" text="返回成果档案" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'notFound'" kind="empty" title="未找到这项成果"
            message="成果可能已归并、删除或链接有误。">
            <ActionButton to="/search" text="返回成果档案" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="成果暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>

        <template v-else-if="detail">
            <div class="detail-layout">
                <aside class="record-panel dark-panel">
                    <div class="record-meta">
                        <span class="mono">{{ detail.summary.id }}</span>
                        <span class="tag">{{ typeLabel(detail.summary.type) }}</span>
                    </div>
                    <span class="eyebrow">ARCHIVE METADATA</span>
                    <dl class="metadata">
                        <div><dt>成果类型</dt><dd>{{ typeLabel(detail.summary.type) }}</dd></div>
                        <div>
                            <dt>来源日期</dt>
                            <dd class="mono">{{ formatRelatedDate(detail.summary.relatedDate) }}</dd>
                        </div>
                        <div>
                            <dt>被引</dt>
                            <dd class="mono">{{ detail.summary.citationCount ?? '未知' }}</dd>
                        </div>
                        <div>
                            <dt>领域</dt>
                            <dd>{{ detail.fields.join('、') || '未分类' }}</dd>
                        </div>
                    </dl>

                    <span class="eyebrow">TYPE DETAILS</span>
                    <dl class="metadata">
                        <template v-if="details?.type === 'paper'">
                            <div><dt>期刊 / 会议</dt><dd>{{ details.venue ?? '未收录' }}</dd></div>
                            <div><dt>DOI</dt><dd class="mono">{{ details.doi ?? '未收录' }}</dd></div>
                        </template>
                        <template v-else-if="details?.type === 'patent'">
                            <div><dt>专利号</dt><dd class="mono">{{ details.patentNumber ?? '未收录' }}</dd></div>
                            <div><dt>申请日</dt><dd class="mono">{{ formatRelatedDate(details.applicationDate) }}</dd></div>
                            <div><dt>授权日</dt><dd class="mono">{{ formatRelatedDate(details.grantDate) }}</dd></div>
                            <div><dt>法律状态</dt><dd>{{ details.legalStatus ?? '未收录' }}</dd></div>
                            <div><dt>发明人</dt><dd>{{ details.inventors.join('、') || '未收录' }}</dd></div>
                            <div><dt>申请人</dt><dd>{{ details.applicants.join('、') || '未收录' }}</dd></div>
                        </template>
                        <template v-else-if="details?.type === 'project'">
                            <div><dt>项目编号</dt><dd class="mono">{{ details.projectNumber ?? '未收录' }}</dd></div>
                            <div><dt>负责人</dt><dd>{{ details.principal ?? '未收录' }}</dd></div>
                            <div><dt>依托机构</dt><dd>{{ details.institution?.name ?? '未收录' }}</dd></div>
                            <div><dt>起止</dt><dd class="mono">{{ formatRelatedDate(details.startDate) }} – {{ formatRelatedDate(details.endDate) }}</dd></div>
                        </template>
                        <template v-else-if="details?.type === 'award'">
                            <div><dt>奖项</dt><dd>{{ details.awardName ?? '未收录' }}</dd></div>
                            <div><dt>等级</dt><dd>{{ details.level ?? '未收录' }}</dd></div>
                            <div><dt>年度</dt><dd class="mono">{{ details.awardYear ?? '未收录' }}</dd></div>
                            <div><dt>获奖者</dt><dd>{{ details.recipients.join('、') || '未收录' }}</dd></div>
                        </template>
                    </dl>
                </aside>

                <article class="record-body">
                    <div class="eyebrow">RESEARCH OUTPUT / {{ formatRelatedDate(detail.summary.relatedDate) }}</div>
                    <h2 class="record-title">{{ detail.summary.title }}</h2>
                    <div v-if="details?.type === 'paper'" class="record-meta">
                        <span v-if="sample" class="demo-label">合成样例</span>
                        <ActionButton text="复制引用" size="sm" :rail="false" icon="⧉" @click="copyCitation" />
                        <span role="status">{{ copyMessage }}</span>
                    </div>
                    <div class="author-links">
                        <RouterLink v-for="author in detail.summary.authors" :key="author.id"
                            :to="`/scholars/${author.id}`">
                            {{ author.name }}<span v-if="author.claimState === 'unclaimed'" class="muted">（未认领）</span> ↗
                        </RouterLink>
                    </div>
                    <p class="muted">
                        {{ detail.institutions.map((institution) => institution.name).join('、') || '机构未详' }}
                    </p>

                    <section class="record-section">
                        <span class="eyebrow">01 / ABSTRACT</span>
                        <h3>摘要</h3>
                        <p v-if="detail.abstract">{{ detail.abstract }}</p>
                        <p v-else class="muted">来源未提供摘要，本页不生成摘要。</p>
                    </section>

                    <section class="record-section">
                        <span class="eyebrow">02 / AUTHORSHIPS</span>
                        <h3>署名顺序</h3>
                        <ol class="year-trail">
                            <li v-for="author in detail.authorships" :key="author.scholarId">
                                <strong>{{ author.authorOrder ?? '—' }}</strong>
                                <span>{{ author.name }}<template v-if="author.role"> · {{ author.role }}</template></span>
                            </li>
                        </ol>
                    </section>

                    <section class="record-section">
                        <span class="eyebrow">03 / KEYWORDS</span>
                        <h3>关键词</h3>
                        <div v-if="detail.keywords.length" class="keyword-links">
                            <RouterLink v-for="word in detail.keywords" :key="word"
                                :to="{ path: '/search', query: { q: word } }">{{ word }} ↗</RouterLink>
                        </div>
                        <p v-else class="muted">来源未提供关键词。</p>
                    </section>

                    <section class="record-section">
                        <span class="eyebrow">04 / SOURCES</span>
                        <h3>来源追溯</h3>
                        <ul v-if="detail.sources.length" class="year-trail">
                            <li v-for="source in detail.sources" :key="source.sourceId">
                                <strong class="mono">{{ source.sourceId }}</strong>
                                <span>
                                    <a :href="source.url" rel="noreferrer noopener" target="_blank">{{ source.url }}</a>
                                    · 采集 {{ source.collectedAt }}<template v-if="source.license"> · {{ source.license }}</template>
                                </span>
                            </li>
                        </ul>
                        <p v-else class="muted">该成果尚无公开来源记录。</p>
                    </section>

                    <section class="record-section supplement">
                        <span class="eyebrow">05 / SUPPLEMENT</span>
                        <h3>补充信息</h3>
                        <p v-if="supplement.loading">正在读取补充信息…</p>
                        <p v-else-if="supplement.message" class="muted">补充信息暂时无法读取。</p>
                        <template v-else-if="supplement.data">
                            <p v-if="supplement.data.generated">
                                <strong>自动生成</strong> · 来源：{{ detail.sources.map(s => s.attribution || s.url).join('、') || '未提供' }}
                            </p>
                            <p v-for="question in supplement.data.questions" :key="question">研究问题：{{ question }}</p>
                            <p v-if="!supplement.data.contributions.length" class="muted">研究贡献：暂无补充信息</p>
                            <p v-for="item in supplement.data.contributions" :key="item">研究贡献：{{ item }}</p>
                            <p v-if="!supplement.data.links.length" class="muted">相关链接：暂无补充信息</p>
                            <p v-for="link in supplement.data.links" :key="link.url">
                                {{ linkLabels[link.kind] }}：
                                <a v-if="/^https?:\/\//i.test(link.url)" class="text-link" :href="link.url"
                                    target="_blank" rel="noopener noreferrer">{{ link.url }}</a>
                                <span v-else>{{ link.url }}</span>
                            </p>
                        </template>
                    </section>

                    <div class="notice">
                        <strong>来源完整度</strong>
                        <p v-if="completenessFailed">完整度暂时无法读取，成果正文与来源仍可查看。</p>
                        <p v-else-if="completeness">
                            已挂接 {{ completeness.sourceCount }} 条来源，其中已准入
                            {{ completeness.registeredSourceCount }} 条；缺失字段：{{
                                completeness.missingFields.length ? completeness.missingFields.join('、') : '无'
                            }}（口径 {{ completeness.ruleVersion }}）。此标识不是学术质量评分。
                        </p>
                        <p v-else>正在读取完整度…</p>
                    </div>
                </article>
            </div>

            <section class="related-section">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">RELATED / PUBLIC TITLE & KEYWORDS</span>
                        <h2>相关成果</h2>
                    </div>
                    <span class="mono">{{ related?.basis ?? 'publicTitleAndKeywords' }}</span>
                </div>
                <p v-if="relatedFailed" class="muted">相关成果暂时无法读取；正文与来源不受影响。</p>
                <SummaryList v-else-if="related && related.items.length" :items="related.items" compact />
                <p v-else class="muted">当前范围没有可公开的相关成果。</p>
            </section>
        </template>
    </div>
</template>
