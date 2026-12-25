<script setup lang="ts">
import { computed, ref } from 'vue'
import { RouterLink, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import CountUp from '@/components/CountUp.vue'
import DisciplineThumb from '@/components/DisciplineThumb.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import TerrainMap from '@/components/TerrainMap.vue'
import TypeSeal from '@/components/TypeSeal.vue'
import type { IconName } from '@/components/icons'
import { fields, outputTypes, outputs, scholars, type OutputType, type Scholar } from '@/data/demo'

const query = ref('')
const router = useRouter()

function search(): void {
    const q = query.value.trim()
    router.push({ path: '/archive/outputs', query: q ? { q } : {} })
}

const quickLinks: { to: string; icon: IconName; label: string }[] = [
    { to: '/archive/outputs', icon: 'archive', label: '成果检索' },
    { to: '/archive/scholars', icon: 'user', label: '学者门户' },
    { to: '/stats/overview', icon: 'stats', label: '统计分析' },
    { to: '/workbench', icon: 'grid', label: '工作台' },
]

const overview = computed<{ key: string; label: string; en: string; icon: IconName; value: number }[]>(() => [
    { key: 'outputs', label: '成果档案', en: 'OUTPUTS', icon: 'archive', value: outputs.length },
    { key: 'scholars', label: '研究学者', en: 'SCHOLARS', icon: 'user', value: scholars.length },
    { key: 'fields', label: '学科方向', en: 'FIELDS', icon: 'book', value: fields.length },
])

const typeOrder: OutputType[] = ['paper', 'patent', 'project', 'award']

const typeStats = computed(() =>
    typeOrder.map((value) => {
        const meta = outputTypes.find((item) => item.value === value)
        const count = outputs.filter((item) => item.type === value).length
        return { value, label: meta?.label ?? value, count }
    }),
)

const typeAria = computed(
    () => `成果类型占比：${typeStats.value.map((item) => `${item.label} ${item.count} 项`).join('，')}`,
)

const fieldStats = computed(() => {
    const counts = fields.map((field) => outputs.filter((item) => item.field === field.code).length)
    const max = Math.max(1, ...counts)
    return fields.map((field, index) => ({
        ...field,
        count: counts[index] ?? 0,
        ratio: (counts[index] ?? 0) / max,
        share: Math.round(((counts[index] ?? 0) / outputs.length) * 100),
    }))
})

function scholarsOf(ids: string[]): Scholar[] {
    return ids
        .map((id) => scholars.find((person) => person.id === id))
        .filter((person): person is Scholar => Boolean(person))
}

const latest = computed(() =>
    outputs.slice(0, 3).map((item) => ({
        ...item,
        authorList: scholarsOf(item.authors),
        fieldName: fields.find((field) => field.code === item.field)?.name ?? item.field,
    })),
)

const maxCitations = computed(() => Math.max(1, ...latest.value.map((item) => item.citations)))

const pad2 = (value: number): string => String(value).padStart(2, '0')
</script>

<template>
    <div class="home wrap hm-home">
        <section class="atlas hm-hero">
            <div class="atlas-intro hm-intro">
                <div class="atlas-kicker mono"><i aria-hidden="true"></i> SCHOLARIS <span>/</span> 学术成果分享平台</div>
                <h1>格物志</h1>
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
            <TerrainMap />
        </section>

        <section id="archive-overview" class="hm-overview" aria-label="本地样例数据概况">
            <header class="hm-overview-head">
                <div class="hm-overview-title">
                    <span class="eyebrow">ARCHIVE OVERVIEW</span>
                    <h2>档案概览</h2>
                </div>
                <span class="demo-label hm-legend"><Icon name="info" :size="13" aria-hidden="true" />静态样例</span>
            </header>

            <div class="hm-metrics">
                <article
                    v-for="(stat, index) in overview"
                    :key="stat.key"
                    class="hm-metric"
                    :style="{ '--i': index }"
                >
                    <span class="hm-metric-icon" aria-hidden="true"><Icon :name="stat.icon" :size="20" /></span>
                    <div class="hm-metric-body">
                        <span class="hm-metric-num mono"><CountUp :to="stat.value" /></span>
                        <span class="hm-metric-label">{{ stat.label }}</span>
                        <span class="hm-metric-en mono">{{ stat.en }}</span>
                    </div>
                </article>
            </div>

            <div class="hm-distributions">
                <article class="hm-dist">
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
                            :style="{ flexGrow: type.count, '--i': index }"
                        ><i></i></span>
                    </div>
                    <ul class="hm-type-legend">
                        <li v-for="type in typeStats" :key="type.value">
                            <TypeSeal :type="type.value" compact />
                            <span class="hm-type-name">{{ type.label }}</span>
                            <strong class="mono">{{ pad2(type.count) }}</strong>
                        </li>
                    </ul>
                </article>

                <article class="hm-dist">
                    <header class="hm-dist-head">
                        <span class="eyebrow">DISCIPLINES</span>
                        <h3>学科分布</h3>
                    </header>
                    <ul class="hm-field-bars">
                        <li v-for="(field, index) in fieldStats" :key="field.code">
                            <div class="hm-field-line">
                                <span><span class="mono hm-field-code">{{ field.code }}</span>{{ field.name }}</span>
                                <strong class="mono">{{ pad2(field.count) }}<small> / {{ field.share }}%</small></strong>
                            </div>
                            <div class="hm-bar" role="img" :aria-label="`${field.name} ${field.count} 项，占样例成果 ${field.share}%`">
                                <i :style="{ '--ratio': field.ratio, '--i': index }"></i>
                            </div>
                        </li>
                    </ul>
                </article>
            </div>
        </section>

        <section class="home-section hm-section" aria-labelledby="hm-discipline-title">
            <div class="section-heading hm-section-head">
                <div>
                    <span class="eyebrow">01 / EXPLORE BY DISCIPLINE</span>
                    <h2 id="hm-discipline-title">按学科浏览</h2>
                </div>
                <RouterLink class="text-link" to="/archive/outputs">全部成果 ↗</RouterLink>
            </div>
            <div class="discipline-grid">
                <article
                    v-for="(field, index) in fieldStats"
                    :key="field.code"
                    class="discipline-card hm-disc-card"
                    :style="{ '--i': index }"
                >
                    <div class="hm-disc-thumb">
                        <DisciplineThumb :scene="index" />
                    </div>
                    <div class="hm-disc-content">
                        <div class="hm-disc-meta">
                            <span class="mono">0{{ index + 1 }} / {{ field.code }}</span>
                            <span class="mono hm-disc-share">占最大方向 {{ Math.round(field.ratio * 100) }}%</span>
                        </div>
                        <h3>{{ field.name }}</h3>
                        <span class="eyebrow">{{ field.en }}</span>
                        <div class="hm-bar hm-disc-bar" role="img" :aria-label="`${field.name}共 ${field.count} 项样例成果`">
                            <i :style="{ '--ratio': field.ratio, '--i': index }"></i>
                        </div>
                        <div class="discipline-bottom">
                            <strong class="mono">{{ pad2(field.count) }}</strong>
                            <span>项成果</span>
                        </div>
                    </div>
                </article>
            </div>
        </section>

        <section class="home-section home-latest hm-section" aria-labelledby="hm-latest-title">
            <div class="section-heading hm-section-head">
                <div>
                    <span class="eyebrow">02 / RECENT ADDITIONS</span>
                    <h2 id="hm-latest-title">最近归档</h2>
                </div>
                <RouterLink class="text-link" :to="{ path: '/archive/outputs', query: { type: 'paper', sort: 'recency' } }">
                    浏览论文 ↗
                </RouterLink>
            </div>
            <div class="hm-output-grid">
                <article
                    v-for="(item, index) in latest"
                    :key="item.id"
                    class="hm-output-card"
                    :style="{ '--i': index }"
                >
                    <header class="hm-card-top">
                        <TypeSeal :type="item.type" />
                        <span class="hm-card-field mono">{{ item.field }} · {{ item.fieldName }}</span>
                        <span class="hm-card-year mono">{{ item.year }}</span>
                    </header>
                    <h3 class="hm-card-title">{{ item.title }}</h3>
                    <div class="hm-card-authors">
                        <span class="hm-avatars" aria-hidden="true">
                            <ScholarAvatar v-for="person in item.authorList" :key="person.id" :name="person.name" size="sm" />
                        </span>
                        <span class="hm-author-names">{{ item.authorList.map((person) => person.name).join(' · ') }}</span>
                    </div>
                    <div class="hm-cite">
                        <span class="hm-cite-cap mono">CITED</span>
                        <div class="hm-cite-track" role="img" :aria-label="`示例引用 ${item.citations} 次`">
                            <i :style="{ '--ratio': item.citations / maxCitations, '--i': index }"></i>
                        </div>
                        <strong class="mono">{{ pad2(item.citations) }}</strong>
                    </div>
                </article>
            </div>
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