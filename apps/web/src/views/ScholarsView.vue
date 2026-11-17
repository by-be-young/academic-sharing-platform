<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import { scholars, outputs, fieldName } from '@/data/demo'
const route = useRoute()
const router = useRouter()
const query = ref(typeof route.query.q === 'string' ? route.query.q : '')
watch(
    () => route.query.q,
    (q) => {
        query.value = typeof q === 'string' ? q : ''
    },
)
const items = computed(() => {
    const q = typeof route.query.q === 'string' ? route.query.q.trim().toLowerCase() : ''
    return scholars.filter((s) =>
        [s.name, s.institution, fieldName(s.field)].join(' ').toLowerCase().includes(q),
    )
})
function search(): void {
    router.push({ query: query.value.trim() ? { q: query.value.trim() } : {} })
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="DIRECTORY / 02"
            en="SCHOLAR DIRECTORY"
            title="研究者之间，连接无限。"
            description="发现研究者与他们的学术足迹。全部为虚构样例档案。"
        />
        <form class="search-toolbar" @submit.prevent="search">
            <label class="sr-only" for="scholar-query">检索学者</label
            ><span class="search-symbol" aria-hidden="true">⌕</span
            ><input
                id="scholar-query"
                v-model="query"
                type="search"
                placeholder="按姓名、机构或学科检索"
            /><ActionButton text="查找学者" size="sm" variant="signal" :rail="false" type="submit" />
        </form>
        <div class="section-heading">
            <span class="eyebrow">ALL RESEARCHERS / {{ String(items.length).padStart(2, '0') }}</span
            ><span class="muted">认领标识仅为样例状态</span>
        </div>
        <div v-if="items.length" class="scholar-grid">
            <RouterLink
                v-for="scholar in items"
                :key="scholar.id"
                :to="`/scholars/${scholar.id}`"
                class="scholar-card"
                ><div class="record-meta">
                    <span class="mono">#{{ scholar.id }}</span
                    ><span class="tag" :class="{ 'tag-success': scholar.claimed }">{{
                        scholar.claimed ? '已认领 · 样例' : '未认领'
                    }}</span>
                </div>
                <div class="scholar-card-title">
                    <span class="scholar-avatar mono">{{ scholar.initials }}</span>
                    <div>
                        <h2>{{ scholar.name }}</h2>
                        <p>{{ scholar.institution }}</p>
                    </div>
                    <span class="card-arrow" aria-hidden="true">↗</span>
                </div>
                <p class="scholar-bio">{{ scholar.bio }}</p>
                <div class="scholar-card-foot">
                    <span>{{ fieldName(scholar.field) }}</span><span class="mono"
                        >{{ outputs.filter((o) => o.authors.includes(scholar.id)).length }} OUTPUTS</span
                    >
                </div></RouterLink
            >
        </div>
        <div v-else class="empty-state">
            <h2>没有匹配的学者</h2>
            <p>请尝试其他姓名、机构或学科。</p>
            <ActionButton text="查看全部学者" size="sm" @click="router.push({ query: {} })" />
        </div>
    </div>
</template>
