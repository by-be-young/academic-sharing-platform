<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import OutputList from '@/components/OutputList.vue'
import { outputs, scholars, fieldName, typeName } from '@/data/demo'
const route = useRoute()
const output = computed(() => outputs.find((o) => o.id === route.params.id))
const related = computed(() =>
    outputs.filter((o) => o.field === output.value?.field && o.id !== output.value?.id).slice(0, 2),
)
const feedback = ref('')
const recommendationState = ref('ready')
/** 复制只操作当前浏览器剪贴板，不调用任何业务接口。 */
async function copyCitation(): Promise<void> {
    if (!output.value) return
    const o = output.value
    const text = `${o.authors.map((id) => scholars.find((s) => s.id === id)?.name).join(', ')}. ${o.title}. ${o.venue}, ${o.year}. [虚构样例]`
    try {
        await navigator.clipboard.writeText(text)
        feedback.value = '已复制样例引用，内容包含“虚构样例”标记。'
    } catch {
        feedback.value = '无法访问剪贴板，请手动复制下方档案信息。'
    }
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="RECORD / 04" en="OUTPUT RECORD" title="成果详情"
            ><RouterLink class="text-link" :to="{ path: '/search', query: { type: 'paper' } }"
                >← 浏览档案</RouterLink
            ></PageHeading
        >
        <template v-if="output"
            ><div class="detail-layout">
                <aside class="record-panel dark-panel">
                    <div class="record-meta">
                        <span class="mono">{{ output.id }}</span><span class="tag">{{
                            typeName(output.type)
                        }}</span>
                    </div>
                    <div class="record-emblem" aria-hidden="true">
                        <svg viewBox="0 0 200 160">
                            <path
                                d="M45 20H155V140H45ZM65 50H135M65 70H135M65 90H115M65 115H95M30 10H20V30M170 10H180V30M20 130V150H40M180 130V150H160"
                                fill="none"
                                stroke="currentColor"
                                stroke-width="2"
                            />
                        </svg>
                    </div>
                    <span class="eyebrow">ARCHIVE METADATA</span>
                    <dl class="metadata">
                        <div>
                            <dt>成果类型</dt>
                            <dd>{{ typeName(output.type) }}</dd>
                        </div>
                        <div>
                            <dt>发表年份</dt>
                            <dd class="mono">{{ output.year }}</dd>
                        </div>
                        <div>
                            <dt>学科领域</dt>
                            <dd>{{ fieldName(output.field) }}</dd>
                        </div>
                        <div>
                            <dt>样例引用</dt>
                            <dd class="mono">{{ output.type === 'paper' ? output.citations : '不适用' }}</dd>
                        </div>
                        <div>
                            <dt>来源状态</dt>
                            <dd>虚构样例 · 无真实来源</dd>
                        </div>
                    </dl>
                    <ActionButton text="复制样例引用" size="sm" variant="signal" @click="copyCitation" />
                    <p v-if="feedback" class="inline-feedback" role="status">{{ feedback }}</p>
                </aside>
                <article class="record-body">
                    <div class="eyebrow">RESEARCH OUTPUT / {{ output.year }}</div>
                    <h2 class="record-title">{{ output.title }}</h2>
                    <p class="record-subtitle">{{ output.englishTitle }}</p>
                    <div class="author-links">
                        <RouterLink v-for="id in output.authors" :key="id" :to="`/scholars/${id}`"
                            >{{ scholars.find((s) => s.id === id)?.name
                            }}<span v-if="!scholars.find((s) => s.id === id)?.claimed" class="muted"
                                >（未认领）</span
                            >
                            ↗</RouterLink
                        >
                    </div>
                    <p class="muted">{{ output.venue }} · {{ output.date }}</p>
                    <section class="record-section">
                        <span class="eyebrow">01 / ABSTRACT</span>
                        <h3>摘要</h3>
                        <p>{{ output.abstract }}</p>
                    </section>
                    <section class="record-section">
                        <span class="eyebrow">02 / KEYWORDS</span>
                        <h3>关键词</h3>
                        <div class="keyword-links">
                            <RouterLink
                                v-for="word in output.keywords"
                                :key="word"
                                :to="{ path: '/search', query: { q: word } }"
                                >{{ word }} ↗</RouterLink
                            >
                        </div>
                    </section>
                    <section class="record-section">
                        <span class="eyebrow">03 / RESEARCH CONTEXT</span>
                        <h3>研究问题与开放资源</h3>
                        <p>研究问题、创新点与代码 / 数据集关联尚无来源支持，当前不生成或推测这些内容。</p>
                    </section>
                    <div class="notice">
                        <strong>来源信息完整度 · 无真实来源</strong>
                        <p>
                            此记录用于界面演示，没有真实 DOI、原文或可下载附件。独立来源数为
                            0；准入状态不适用，字段完整情况待来源核验。此标识不是学术质量评分。
                        </p>
                    </div>
                </article>
            </div>
            <section v-if="related.length" class="related-section">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">IN THE SAME DISCIPLINE</span>
                        <h2>相关发现 · 推荐展示样张</h2>
                    </div>
                </div>
                <label for="recommendation-state">推荐状态样张</label
                ><select id="recommendation-state" v-model="recommendationState">
                    <option value="ready">固定公开样例</option>
                    <option value="cold">缺少标题或关键词</option>
                    <option value="empty">无合适候选</option>
                    <option value="error">暂时无法加载</option>
                </select>
                <p class="fine-print">
                    仅使用公开标题与关键词的设计范围；下面仍是同领域固定样例，不代表推荐算法已发布或对学术质量的评价。
                </p>
                <OutputList v-if="recommendationState === 'ready'" :items="related" compact />
                <div v-else class="notice" :role="recommendationState === 'error' ? 'alert' : 'status'">
                    {{
                        recommendationState === 'cold'
                            ? '信息不足，暂时不能生成推荐。补充标题或关键词后再查看。'
                            : recommendationState === 'empty'
                              ? '当前范围没有合适的推荐候选，可继续按学科浏览。'
                              : '推荐暂时无法加载，成果正文和现有检索仍可使用。'
                    }}
                </div>
            </section></template
        >
        <div v-else class="empty-state">
            <h2>未找到这项成果</h2>
            <p>该样例档案不存在，请返回成果档案重新选择。</p>
            <ActionButton to="/search" text="返回成果档案" />
        </div>
    </div>
</template>
