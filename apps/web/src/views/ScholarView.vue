<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import OutputList from '@/components/OutputList.vue'
import { scholars, outputs, outputTypes, fieldName } from '@/data/demo'
const route = useRoute()
const router = useRouter()
const scholar = computed(() => scholars.find((s) => s.id === route.params.id))
const allOutputs = computed(() => outputs.filter((o) => o.authors.includes(scholar.value?.id ?? '')))
const visible = computed(() =>
    allOutputs.value.filter((o) => !route.query.type || o.type === route.query.type),
)
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="PROFILE / 03"
            en="SCHOLAR PROFILE"
            :title="scholar ? scholar.name + '的学者门户' : '未找到学者档案'"
            ><RouterLink class="text-link" to="/scholars">← 学者目录</RouterLink></PageHeading
        >
        <div v-if="scholar" class="detail-layout">
            <aside class="profile-panel dark-panel">
                <div class="record-meta">
                    <span class="mono">#{{ scholar.id }}</span
                    ><span class="tag">{{ scholar.claimed ? '已认领 · 样例' : '未认领' }}</span>
                </div>
                <span class="profile-avatar mono">{{ scholar.initials }}</span>
                <h2>{{ scholar.name }}</h2>
                <p>{{ scholar.institution }}</p>
                <div class="profile-rule" />
                <span class="eyebrow">RESEARCH INTERESTS</span>
                <p>{{ fieldName(scholar.field) }}</p>
                <p class="profile-bio">{{ scholar.bio }}</p>
                <div class="profile-count">
                    <strong class="mono">{{ String(allOutputs.length).padStart(2, '0') }}</strong><span
                        >项关联样例成果</span
                    >
                </div>
                <ActionButton
                    v-if="!scholar.claimed"
                    :to="`/claim?scholar=${scholar.id}`"
                    variant="signal"
                    text="认领此门户"
                    size="sm"
                />
                <ActionButton v-else text="查看门户维护样张" to="/profile/manage" size="sm" />
            </aside>
            <section class="profile-outputs">
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">RESEARCH OUTPUTS</span>
                        <h2>学术成果</h2>
                    </div>
                    <span class="mono">{{ allOutputs.length }} RECORDS</span>
                </div>
                <div class="pill-tabs" aria-label="成果类型">
                    <button
                        type="button"
                        :class="{ 'is-active': !route.query.type }"
                        @click="router.push({ query: {} })"
                    >
                        全部</button
                    ><button
                        v-for="type in outputTypes"
                        :key="type.value"
                        type="button"
                        :class="{ 'is-active': route.query.type === type.value }"
                        @click="router.push({ query: { type: type.value } })"
                    >
                        {{ type.label }}
                    </button>
                </div>
                <div class="notice">
                    <strong>研究足迹</strong>
                    <p>下方按类型筛选关联成果；时间轴样张按归档年份展示，不将仅有年份的数据补为真实月日。</p>
                    <ol class="year-trail">
                        <li
                            v-for="y in [...new Set(visible.map((o) => o.year))].sort((a, b) => b - a)"
                            :key="y"
                        >
                            <strong class="mono">{{ y }}</strong><span
                                >{{ visible.filter((o) => o.year === y).length }} 项</span
                            >
                        </li>
                    </ol>
                </div>
                <OutputList v-if="visible.length" :items="visible" compact />
                <div v-else class="empty-state">
                    <h3>暂无此类型的关联成果</h3>
                    <p>切换其他成果类型继续浏览。</p>
                </div>
            </section>
        </div>
        <div v-else class="empty-state">
            <p>该样例档案不存在，可能已移除或链接有误。</p>
            <ActionButton to="/scholars" text="返回学者目录" />
        </div>
    </div>
</template>
