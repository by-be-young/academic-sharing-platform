<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import ApiFeedback from '@/components/ApiFeedback.vue'
import OutputList from '@/components/OutputList.vue'
import PageHeading from '@/components/PageHeading.vue'
import { displayDate, displayUtc, localReturn, publicExternalUrl } from '@/api/display'
import { typeName } from '@/api/contracts'
import { gateway } from '@/api/gateway'
import { useGatewayResource } from '@/composables/useGatewayResource'

const route = useRoute()
const id = computed(() => String(route.params.id))
const back = computed(() => localReturn(route.query.from, '/search'))
const main = useGatewayResource(() => {
    const target = id.value
    return (signal) => gateway.getOutput(target, signal)
})
const record = computed(() => main.data.value?.data)
const version = computed(() => main.data.value?.headers.get('X-Resource-Version'))
const related = useGatewayResource(() => {
    const target = record.value?.summary.id
    return target ? (signal) => gateway.getRelatedOutputs(target, signal).then((r) => r.data) : null
})
const supplement = useGatewayResource(() => {
    const target = record.value?.summary.id
    return target ? (signal) => gateway.getOutputSupplement(target, signal).then((r) => r.data) : null
})
const completeness = useGatewayResource(() => {
    const target = record.value?.summary.id
    return target ? (signal) => gateway.getSourceCompleteness(target, signal).then((r) => r.data) : null
})
const institutionNames = computed(() => new Map(record.value?.institutions.map(({ id: key, name }) => [key, name])))
const supplementalLinks = computed(() => (supplement.data.value?.links ?? []).flatMap((link) => {
    const href = publicExternalUrl(link.url)
    return href ? [{ ...link, href }] : []
}))
const publicSources = computed(() => (record.value?.sources ?? []).flatMap((source) => {
    const href = publicExternalUrl(source.url)
    return href ? [{ ...source, href }] : []
}))
const details = computed((): [string, string | number | null | undefined][] => {
    const row = record.value?.typeDetails
    if (!row) return []
    switch (row.type) {
        case 'paper': return [['DOI', row.doi], ['期刊或会议', row.venue]]
        case 'patent': return [['专利号', row.patentNumber], ['发明人', row.inventors?.join('、')],
            ['申请人', row.applicants?.join('、')], ['申请日期', displayDate(row.applicationDate)],
            ['授权日期', displayDate(row.grantDate)], ['法律状态', row.legalStatus]]
        case 'project': return [['项目编号', row.projectNumber], ['负责人', row.principal],
            ['依托机构', row.institution?.name], ['项目类别', row.category],
            ['起始日期', displayDate(row.startDate)], ['结束日期', displayDate(row.endDate)]]
        case 'award': return [['奖项名称', row.awardName], ['等级', row.level], ['获奖年份', row.awardYear],
            ['获奖者', row.recipients?.join('、')], ['获奖机构', row.institution?.name]]
    }
})
const linkNames = { source: '来源', code: '代码', dataset: '数据集' }
const missingNames: Record<string, string> = { url: '公开链接', license: '许可', attribution: '署名', sources: '来源' }
const feedback = ref('')
watch(id, () => { feedback.value = '' })

/** 引用文本取公开详情的实有字段。 */
async function copyCitation() {
    const data = record.value
    if (!data) return
    const target = data.summary.id
    const citation = [
        data.summary.authors.map(({ name }) => name).join('、'),
        data.summary.title,
        data.typeDetails.type === 'paper' ? data.typeDetails.venue : typeName(data.summary.type),
        data.summary.relatedDate.value,
    ].filter(Boolean).join('。')
    try {
        await navigator.clipboard.writeText(citation)
        if (id.value === target) feedback.value = '已复制引用。'
    } catch {
        if (id.value === target) feedback.value = '无法访问剪贴板，请手动复制档案信息。'
    }
}
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="RECORD / 04" en="OUTPUT RECORD" title="成果详情">
            <RouterLink :to="back" class="text-link">← 返回列表</RouterLink>
        </PageHeading>
        <ApiFeedback v-if="main.loading.value || main.error.value" :loading="main.loading.value" :error="main.error.value"
            missing-title="未找到这项成果" @retry="main.reload" />
        <template v-else-if="record">
            <div class="detail-layout">
                <aside class="record-panel dark-panel">
                    <div class="record-meta"><span class="mono">{{ record.summary.id }}</span>
                        <span class="tag">{{ typeName(record.summary.type) }}</span></div>
                    <dl class="metadata">
                        <div><dt>相关日期</dt><dd class="mono">{{ displayDate(record.summary.relatedDate) }}</dd></div>
                        <div><dt>学科领域</dt><dd>{{ record.fields.join('、') || '未提供' }}</dd></div>
                        <div v-if="record.summary.type === 'paper'"><dt>引用量</dt><dd>{{ record.summary.citationCount ?? '未提供' }}</dd></div>
                        <div v-if="version"><dt>成果版本</dt><dd>{{ version }}</dd></div>
                    </dl>
                    <ActionButton text="复制引用" size="sm" variant="signal" @click="copyCitation" />
                    <p v-if="feedback" class="inline-feedback" role="status">{{ feedback }}</p>
                </aside>
                <article class="record-body">
                    <h2 class="record-title">{{ record.summary.title }}</h2>
                    <section class="record-section" aria-label="作者与署名">
                        <h3>作者与署名</h3>
                        <ul v-if="record.authorships.length" class="api-author-list">
                            <li v-for="(author, index) in record.authorships" :key="index">
                                <span v-if="author.authorOrder !== null" class="mono">{{ author.authorOrder }} · </span>
                                <RouterLink v-if="author.scholarId" :to="{ name: 'scholar-detail', params: { id: author.scholarId } }">{{ author.name }} ↗</RouterLink>
                                <span v-else>{{ author.name }}</span>
                                <span v-if="author.role"> · {{ author.role }}</span>
                                <span v-if="author.institutionIds.length"> · {{ author.institutionIds.map((key) => institutionNames.get(key) ?? key).join('、') }}</span>
                            </li>
                        </ul>
                        <p v-else>暂无公开署名。</p>
                    </section>
                    <section class="record-section" aria-label="类型详情">
                        <h3>{{ typeName(record.summary.type) }}信息</h3>
                        <dl class="api-detail-grid">
                            <div v-for="[label, value] in details" :key="label"><dt>{{ label }}</dt><dd>{{ value === '' || value == null ? '未提供' : value }}</dd></div>
                        </dl>
                    </section>
                    <section class="record-section"><h3>摘要</h3><p>{{ record.abstract ?? '摘要未提供' }}</p></section>
                    <section class="record-section"><h3>关键词</h3>
                        <div v-if="record.keywords.length" class="keyword-links">
                            <RouterLink v-for="word in record.keywords" :key="word" :to="{ path: '/search', query: { q: word } }">{{ word }} ↗</RouterLink>
                        </div><p v-else>关键词未提供。</p>
                    </section>
                    <section class="record-section" aria-label="公开来源">
                        <h3>公开来源</h3>
                        <ul v-if="publicSources.length" class="api-author-list">
                            <li v-for="source in publicSources" :key="source.sourceId + source.url">
                                <a :href="source.href" target="_blank" rel="noopener noreferrer">{{ source.attribution || '查看来源 ' + source.sourceId }} ↗</a>
                                <p>{{ displayUtc(source.collectedAt) }}<span v-if="source.license"> · {{ source.license }}</span></p>
                            </li>
                        </ul>
                        <p v-else>暂无可访问的公开来源。</p>
                    </section>
                    <section class="record-section" aria-label="成果补充说明">
                        <h3>研究问题与开放资源</h3>
                        <ApiFeedback :loading="supplement.loading.value" :error="supplement.error.value" compact @retry="supplement.reload" />
                        <template v-if="supplement.data.value">
                            <span v-if="supplement.data.value.generated" class="tag">生成内容</span>
                            <template v-if="supplement.data.value.questions.length"><h4>研究问题</h4>
                                <ul><li v-for="item in supplement.data.value.questions" :key="item">{{ item }}</li></ul></template>
                            <template v-if="supplement.data.value.contributions.length"><h4>创新点</h4>
                                <ul><li v-for="item in supplement.data.value.contributions" :key="item">{{ item }}</li></ul></template>
                            <ul v-if="supplementalLinks.length"><li v-for="link in supplementalLinks" :key="link.kind + link.href">
                                <a :href="link.href" target="_blank" rel="noopener noreferrer">打开{{ linkNames[link.kind] }} ↗</a>
                            </li></ul>
                            <p v-if="!supplement.data.value.questions.length && !supplement.data.value.contributions.length && !supplementalLinks.length">暂无补充说明。</p>
                        </template>
                    </section>
                    <section class="record-section" aria-label="来源完整度">
                        <h3>来源完整度</h3>
                        <ApiFeedback :loading="completeness.loading.value" :error="completeness.error.value" compact @retry="completeness.reload" />
                        <template v-if="completeness.data.value">
                            <p>来源 {{ completeness.data.value.sourceCount }} 条，登记源 {{ completeness.data.value.registeredSourceCount }} 个</p>
                            <p v-if="completeness.data.value.missingFields.length">
                                缺项 {{ completeness.data.value.missingFields.map((field) => missingNames[field] ?? field).join('、') }}
                            </p>
                            <small>规则版本 {{ completeness.data.value.ruleVersion }}</small>
                        </template>
                    </section>
                </article>
            </div>
            <section v-if="record.relatedOutputs.length" class="related-section">
                <div class="section-heading"><h2>已关联成果</h2></div>
                <OutputList :items="record.relatedOutputs" :return-to="back" compact />
            </section>
            <section class="related-section" aria-label="相关成果推荐">
                <div class="section-heading"><h2>相关成果推荐</h2></div>
                <ApiFeedback :loading="related.loading.value" :error="related.error.value" compact @retry="related.reload" />
                <template v-if="related.data.value">
                    <p class="fine-print">根据公开标题与关键词匹配。</p>
                    <OutputList v-if="related.data.value.items.length" :items="related.data.value.items" :return-to="back" compact />
                    <p v-else class="notice">暂无相关成果推荐。</p>
                </template>
            </section>
        </template>
    </div>
</template>
