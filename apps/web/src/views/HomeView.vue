<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import ApiFeedback from '@/components/ApiFeedback.vue'
import OutputList from '@/components/OutputList.vue'
import { gateway } from '@/api/gateway'
import { useGatewayResource } from '@/composables/useGatewayResource'
import { fields, outputs, scholars } from '@/data/demo'
const query = ref('')
const router = useRouter()
// 最近归档与成果检索走同一索引，首页展示的署名和详情都能在检索页查看。
const { data: recent, loading: recentLoading, error: recentError, reload: reloadRecent } =
    useGatewayResource(() => (signal) => gateway.searchOutputs({ type: ['paper'], sort: 'recency', size: 3 }, signal)
        .then(({ data }) => data.items))

function search(): void {
    router.push({ path: '/search', query: query.value.trim() ? { q: query.value.trim() } : {} })
}
</script>
<template>
    <div class="home wrap">

        <section class="restored-hero">
            <div class="restored-eyebrow"><span>Academic Outputs Platform</span><span class="rule" aria-hidden="true" /><span>数据链路 · 采集 → 清洗 → 消歧 → 检索 → 统计</span></div>
            <h1 class="restored-lockup"><span>格物</span><span class="restored-lockup-tail"><span>志</span><span class="restored-latin"><span>Scholaris</span><small>Gewuzhi</small></span></span></h1>
            <p class="restored-sub">学术成果分享平台</p>
            <form class="restored-search" @submit.prevent="search">
                <label class="sr-only" for="home-query">检索学术成果</label>
                <input id="home-query" v-model="query" type="search" placeholder="检索成果标题、作者或研究关键词" />
                <ActionButton text="检索" variant="signal" type="submit" />
            </form>
            <div class="restored-summary"><p>汇聚论文、专利、科研项目与获奖信息，沿着成果与学者的关联，发现研究方向，整理学术足迹。</p><div><span class="eyebrow">ARCHIVE / UI PREVIEW</span><p>目录概况为静态样例</p><small>最近归档来自成果检索服务。</small></div></div>
        </section>
        <section class="overview-band" aria-label="本地样例数据概况">
            <div class="overview-label">
                <span class="eyebrow">ARCHIVE OVERVIEW</span><strong>知识在此汇聚</strong
                ><span class="demo-label">静态样例</span>
            </div>
            <div
                v-for="stat in [
                    { value: outputs.length, label: '成果档案', en: 'OUTPUTS' },
                    { value: scholars.length, label: '研究学者', en: 'SCHOLARS' },
                    { value: fields.length, label: '学科方向', en: 'FIELDS' },
                ]"
                :key="stat.en"
                class="overview-stat"
            >
                <span class="mono">{{ String(stat.value).padStart(2, '0') }}</span>
                <div>
                    <strong>{{ stat.label }}</strong><small>{{ stat.en }}</small>
                </div>
            </div>
        </section>
        <section class="home-section">
            <div class="section-heading">
                <div>
                    <span class="eyebrow">01 / EXPLORE BY DISCIPLINE</span>
                    <h2>从你的研究领域出发</h2>
                </div>
                <RouterLink class="text-link" to="/search">全部成果 ↗</RouterLink>
            </div>
            <div class="discipline-grid">
                <RouterLink
                    v-for="(field, i) in fields"
                    :key="field.code"
                    :to="{ path: '/search', query: { field: field.code } }"
                    class="discipline-card"
                    ><div class="record-meta">
                        <span class="mono">0{{ i + 1 }} / {{ field.code }}</span
                        ><span aria-hidden="true">↗</span>
                    </div>
                    <h3>{{ field.name }}</h3>
                    <span class="eyebrow">{{ field.en }}</span>
                    <div class="discipline-bottom">
                        <span class="mono">{{
                            String(outputs.filter((o) => o.field === field.code).length).padStart(2, '0')
                        }}</span><span>项样例成果</span>
                    </div></RouterLink
                >
            </div>
        </section>
        <section class="home-section home-latest" aria-labelledby="home-recent-heading">
            <div class="section-heading">
                <div>
                    <span class="eyebrow">02 / RECENT ADDITIONS</span>
                    <h2 id="home-recent-heading">最近归档</h2>
                </div>
                <RouterLink
                    class="text-link"
                    :to="{ path: '/search', query: { type: 'paper', sort: 'recency' } }"
                    >浏览论文 ↗</RouterLink
                >
            </div>
            <div class="latest-layout">
                <div class="archive-note">
                    <span class="eyebrow">A LIVING ARCHIVE</span>
                    <h3>知识的价值，<br />在于被发现。</h3>
                    <p>在成果之间建立连接，让研究的脉络更加清晰。</p>
                    <span class="mono">SCHOLARIS — 001</span>
                </div>
                <ApiFeedback v-if="recentLoading || recentError" :loading="recentLoading" :error="recentError"
                    compact @retry="reloadRecent" />
                <OutputList v-else-if="recent?.length" :items="recent" return-to="/" compact />
                <p v-else class="empty-state" role="status">暂无公开论文。</p>
            </div>
        </section>
        <section class="claim-banner">
            <div>
                <span class="eyebrow">YOUR RESEARCH, YOUR PROFILE</span>
                <h2>为你的研究，建立一个坐标。</h2>
                <p>找到你的学者档案，了解门户认领与维护流程。</p>
            </div>
            <ActionButton to="/scholars" text="发现学者门户" variant="signal" />
        </section>
    </div>
</template>
