<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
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
        <div class="index-strip">
            <span>OPEN KNOWLEDGE. CONNECTED.</span><span class="mono">VOL. 01 / 学术档案</span>
        </div>
        <section class="home-hero">
            <div class="hero-copy">
                <div class="eyebrow">
                    <span class="signal-mark" />学术成果分享平台 <span class="mono">EST. 2026</span>
                </div>
                <h1>让每一次探索，<br />都有迹可循<span class="title-dot">.</span></h1>
                <p>从一篇论文，到一片知识网络。<br />发现学术成果，连接研究者，整理属于你的学术足迹。</p>
                <form class="hero-search" @submit.prevent="search">
                    <label class="sr-only" for="home-query">检索学术成果</label
                    ><span class="search-symbol" aria-hidden="true">⌕</span>
                    <input
                        id="home-query"
                        v-model="query"
                        type="search"
                        placeholder="输入标题、作者或研究关键词"
                    />
                    <ActionButton text="检索" variant="signal" size="sm" :rail="false" type="submit" />
                </form>
                <div class="hot-queries">
                    <span>探索方向</span
                    ><RouterLink
                        v-for="word in ['知识图谱', '复杂网络', '材料计算']"
                        :key="word"
                        :to="{ path: '/search', query: { q: word } }"
                        >{{ word }} ↗</RouterLink
                    >
                </div>
                <div class="hero-bottom">
                    <span class="mono">01 — DISCOVER / CONNECT / ARCHIVE</span><span>向下探索 ↓</span>
                </div>
            </div>
            <div class="archive-visual" aria-label="知识关联装饰示意">
                <div class="visual-top"><span>RESEARCH ATLAS</span><span class="mono">FIG. 001</span></div>
                <svg class="atlas" viewBox="0 0 480 330" aria-hidden="true">
                    <g class="atlas-grid">
                        <path
                            d="M0 55H480M0 110H480M0 165H480M0 220H480M0 275H480M80 0V330M160 0V330M240 0V330M320 0V330M400 0V330"
                        />
                    </g>
                    <g class="atlas-links">
                        <path
                            d="M80 220L160 100L240 165L320 55L400 110L320 255L240 165L160 275L80 220L240 165L400 110M160 100L320 55M160 100L320 255M320 255L160 275M80 220L80 55L160 100M400 110L400 275L320 255"
                        />
                    </g>
                    <g class="atlas-nodes">
                        <rect x="74" y="214" width="12" height="12" />
                        <rect x="154" y="94" width="12" height="12" />
                        <rect x="314" y="49" width="12" height="12" />
                        <rect x="394" y="104" width="12" height="12" />
                        <rect x="314" y="249" width="12" height="12" />
                        <rect x="154" y="269" width="12" height="12" />
                        <rect x="76" y="51" width="8" height="8" />
                        <rect x="396" y="271" width="8" height="8" />
                    </g>
                    <rect class="atlas-core" x="225" y="150" width="30" height="30" />
                    <g class="atlas-cross">
                        <path d="M209 145v-10h10M261 135h10v10M209 185v10h10M261 195h10v-10" />
                    </g>
                    <g class="atlas-labels">
                        <text x="94" y="207">DISCOVERY</text>
                        <text x="174" y="85">RESEARCH</text>
                        <text x="274" y="185">KNOWLEDGE</text>
                        <text x="329" y="284">CONNECTION</text>
                    </g>
                </svg>
                <div class="visual-bottom">
                    <div>
                        <span class="mono visual-index">12<span> / RECORDS</span></span>
                        <p>每一项成果，都是连接的起点。</p>
                    </div>
                    <span class="visual-cross" aria-hidden="true">＋</span>
                </div>
                <span class="visual-side" aria-hidden="true">SCHOLARIS / KNOWLEDGE INFRASTRUCTURE</span>
            </div>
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
                    <h3>知识的价值，<br />在于被发现。</h3>
                    <p>在成果之间建立连接，让研究的脉络更加清晰。</p>
                    <span class="mono">SCHOLARIS — 001</span>
                </div>
                <OutputList :items="outputs.slice(0, 3)" compact />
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
