<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import TerrainMap from '@/components/TerrainMap.vue'
import OutputList from '@/components/OutputList.vue'
import { fields, outputs, scholars } from '@/data/demo'
const query = ref('')
const router = useRouter()
function search(): void {
    router.push({ path: '/search', query: query.value.trim() ? { q: query.value.trim() } : {} })
}
</script>
<template>
    <div class="home wrap">

        <section class="atlas">
            <div class="atlas-intro">
                <div class="atlas-kicker mono"><i aria-hidden="true"></i> SCHOLARIS <span>/</span> 学术成果分享平台</div>
                <h1>格物志</h1>
                <p>从一篇论文出发，循着作者与学科，<br class="narrow-break" />探寻研究的脉络。</p>
                <form role="search" @submit.prevent="search">
                    <label class="sr-only" for="home-query">检索学术成果</label>
                    <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="7"/><path d="m15 15 6 6"/></svg>
                    <input id="home-query" v-model="query" type="search" placeholder="标题、作者、关键词" aria-keyshortcuts="/" />
                    <kbd aria-hidden="true">/</kbd>
                    <ActionButton text="检索" :rail="false" size="sm" variant="signal" type="submit" />
                </form>
                <small>首页图示与档案为静态样例</small>
            </div>
            <TerrainMap />
            <a class="browse-index" href="#archive-overview"><span aria-hidden="true">↓</span> 浏览档案 <small class="mono">ARCHIVE INDEX</small></a>
        </section>
        <section id="archive-overview" class="overview-band" aria-label="本地样例数据概况">
            <div class="overview-label">
                <span class="eyebrow">ARCHIVE OVERVIEW</span><strong>档案概览</strong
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
                    <h2>按学科浏览</h2>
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
        <section class="home-section home-latest">
            <div class="section-heading">
                <div>
                    <span class="eyebrow">02 / RECENT ADDITIONS</span>
                    <h2>最近归档</h2>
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
                    <h3>成果档案</h3>
                    <p>查看论文的作者、学科与来源。</p>
                    <span class="mono">SCHOLARIS — 001</span>
                </div>
                <OutputList :items="outputs.slice(0, 3)" compact />
            </div>
        </section>
        <section class="claim-banner">
            <div>
                <span class="eyebrow">YOUR RESEARCH, YOUR PROFILE</span>
                <h2>认领学者门户</h2>
                <p>找到你的学者档案，了解门户认领与维护流程。</p>
            </div>
            <ActionButton to="/scholars" text="发现学者门户" variant="signal" />
        </section>
    </div>
</template>
