<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import ActionButton from '@/components/ActionButton.vue'
import CountUp from '@/components/CountUp.vue'
import SectionHead from '@/components/SectionHead.vue'
import { useUtcClock } from '@/composables/useScrollProgress'
import { fields, latestOutputs, metrics, pageIndex, statEntries } from '@/data/home'

const router = useRouter()
const clock = useUtcClock()
const query = ref('')

/** 演示用：接入 search-service 后由 /api/v1/search/outputs 返回 */
const dataTime = '2026-09-29 08:12 UTC'

function submitSearch(): void {
    const q = query.value.trim()
    router.push(q ? { path: '/search', query: { q } } : '/search')
}

/** 统计卡片里的装饰柱：确定性生成，避免每次渲染跳动 */
function plotBars(seed: number): Array<{ left: number; height: number; hot: boolean; delay: number }> {
    return Array.from({ length: 14 }, (_, i) => ({
        left: 6 + i * 15,
        height: 12 + Math.round(Math.abs(Math.sin((seed * 3 + i) * 1.7)) * 38),
        hot: i === 7 || i === 12,
        delay: i * 26 + 120,
    }))
}
</script>

<template>
    <!-- ④ Hero -->
    <section class="hero">
        <div class="wrap">
            <div class="hero-eyebrow">
                <span>Academic Outputs Platform</span>
                <span class="rule" aria-hidden="true" />
                <span>数据链路 · 采集 → 清洗 → 消歧 → 检索 → 统计</span>
            </div>

            <!-- 品牌字标：三字 2+1 错落，右下留位给拉丁字标 -->
            <h1 class="lockup">
                <span class="lockup-row">格物</span>
                <span class="lockup-row lockup-row--tail">
                    <span class="lockup-tail">志</span>
                    <span class="lockup-latin">
                        <span class="lockup-latin-main">Scholaris</span>
                        <span class="lockup-latin-sub">Gewuzhi</span>
                    </span>
                </span>
            </h1>

            <!-- 平台定位：次级强调 -->
            <p class="hero-sub">学术成果分享平台</p>

            <form class="searchbar" v-reveal="2" @submit.prevent="submitSearch">
                <input v-model="query" class="search-input" type="search" aria-label="检索"
                    placeholder="检索成果 / 学者 / 机构，或输入 DOI、专利号">
                <!-- 页面主行动 → 黄色强调态 -->
                <ActionButton variant="signal" text="检索" type="submit" />
            </form>

            <div class="hero-grid">
                <p class="hero-lead" v-reveal="3">
                    多源采集论文、专利、科研项目与获奖数据，经清洗、去重、消歧后建立基础成果库，
                    为科研从业人员提供权威的学者门户、成果检索与统计分析能力。
                </p>

                <div class="hero-meta" v-reveal="4">
                    <div class="status">
                        <span class="status-dot" aria-hidden="true" />
                        <span>索引在线 · 已同步</span>
                    </div>
                    <div class="status">
                        <small>数据截至 <time>{{ dataTime }}</time></small>
                    </div>
                    <div class="status">
                        <small>本机时间 <time class="num">{{ clock }}</time> UTC</small>
                    </div>
                </div>
            </div>
        </div>
    </section>

    <!-- ⑤ 平台指标 -->
    <section class="section">
        <div class="wrap">
            <SectionHead v-reveal no="01" title="平台指标" en="Overview" />

            <div class="metrics">
                <div v-for="(m, i) in metrics" :key="m.label" class="metric" v-reveal="i + 1">
                    <span class="metric-label">{{ m.label }}</span>
                    <CountUp :to="m.value" />
                </div>
            </div>
        </div>
    </section>

    <!-- ⑥ 热门领域 -->
    <section class="section">
        <div class="wrap">
            <SectionHead v-reveal no="02" title="热门领域" en="Fields">
                <ActionButton to="/search" size="xs" text="全部领域" />
            </SectionHead>

            <div class="fields" v-reveal>
                <div v-for="f in fields" :key="f.code" class="field">
                    <span class="field-code">{{ f.code }}</span>
                    <span class="field-name">{{ f.name }}</span>
                    <!-- 单个按钮、无强调 → 浅灰态，统一放卡片右下角 -->
                    <div class="action-row">
                        <span class="field-count num">{{ f.count }}</span>
                        <ActionButton :to="`/search?field=${f.code}`" size="xs" text="浏览" />
                    </div>
                </div>
            </div>
        </div>
    </section>

    <!-- ⑦ 最新成果 -->
    <section class="section">
        <div class="wrap">
            <SectionHead v-reveal no="03" title="最新成果" en="Latest Outputs">
                <ActionButton to="/search?sort=publishDate,desc" size="xs" text="全部成果" />
            </SectionHead>

            <div class="outputs">
                <article v-for="(o, i) in latestOutputs" :key="o.id" class="card" v-reveal="i + 1">
                    <div class="card-top">
                        <span class="tag">{{ o.tag }}</span>
                        <span class="page-route">{{ o.serial }}</span>
                    </div>
                    <h3 class="card-title">{{ o.title }}</h3>
                    <div class="card-meta">
                        <span v-for="item in o.meta" :key="item">{{ item }}</span>
                    </div>
                    <div class="action-row">
                        <ActionButton :to="`/outputs/${o.id}`" size="xs" text="查看详情" />
                    </div>
                </article>
            </div>
        </div>
    </section>

    <!-- ⑧ 统计分析入口 -->
    <section class="section">
        <div class="wrap">
            <SectionHead v-reveal no="04" title="统计分析" en="Analytics">
                <ActionButton to="/stats" size="xs" text="进入统计页" />
            </SectionHead>

            <div class="entries">
                <div v-for="(s, i) in statEntries" :key="s.key" class="entry" v-reveal="i + 1">
                    <div class="entry-plot" aria-hidden="true">
                        <i v-for="(b, k) in plotBars(i)" :key="k" :class="{ hot: b.hot }"
                            :style="{ left: `${b.left}px`, height: `${b.height}px`, animationDelay: `${b.delay}ms` }" />
                    </div>
                    <span class="entry-title">{{ s.title }}</span>
                    <p class="entry-desc">{{ s.desc }}</p>
                    <div class="action-row">
                        <ActionButton :to="s.to" size="xs" :text="s.key" />
                    </div>
                </div>
            </div>
        </div>
    </section>

    <!-- ⑨ 全部页面入口 -->
    <section class="section">
        <div class="wrap">
            <SectionHead v-reveal no="05" title="页面索引" en="Page Index">
                <span class="page-flag">首轮仅首页完成</span>
            </SectionHead>

            <div class="pages" v-reveal>
                <RouterLink v-for="p in pageIndex" :key="p.route" class="page-card" :to="p.route">
                    <span class="page-route">{{ p.route }}</span>
                    <span class="page-name">{{ p.name }}</span>
                    <span class="page-note">{{ p.note }}</span>
                    <span class="page-flag" :data-state="p.done ? 'done' : undefined">
                        {{ p.done ? '原型已完成' : '待补原型' }}
                    </span>
                </RouterLink>
            </div>
        </div>
    </section>

    <!-- ⑩ 认领 CTA -->
    <section class="section">
        <div class="wrap">
            <div class="cta" v-reveal>
                <div>
                    <h2>认领你的学者门户</h2>
                    <p>通过机构邮箱或学术身份验证后，你可以维护个人档案、管理归属你的学术成果，并对错误数据进行纠错。</p>
                </div>
                <!-- 多个按钮同排：推荐项（黄）+ 对比项（深灰） -->
                <div class="action-row">
                    <ActionButton to="/scholars" variant="plate" text="先看看门户" />
                    <ActionButton to="/claim" variant="signal" icon="↻" text="开始认领" />
                </div>
            </div>
        </div>
    </section>
</template>
