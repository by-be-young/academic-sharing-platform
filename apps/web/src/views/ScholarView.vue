<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute, useRouter, type LocationQueryRaw } from 'vue-router'
import ApiFeedback from '@/components/ApiFeedback.vue'
import ApiPager from '@/components/ApiPager.vue'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import OutputList from '@/components/OutputList.vue'
import { outputTypes, type PanelStatus } from '@/api/contracts'
import { displayUtc, localReturn } from '@/api/display'
import { gateway } from '@/api/gateway'
import { one } from '@/api/searchQuery'
import { useGatewayResource } from '@/composables/useGatewayResource'

const route = useRoute()
const router = useRouter()
const id = computed(() => String(route.params.id))
const back = computed(() => localReturn(route.query.from, '/scholars'))
const type = computed(() => outputTypes.find((item) => item.value === one(route.query, 'type'))?.value)
const page = computed(() => {
    const value = Number(one(route.query, 'page'))
    return Number.isSafeInteger(value) && value >= 1 ? value : 1
})
const mode = computed(() => {
    const value = one(route.query, 'view')
    return value === 'timeline' || value === 'coauthors' ? value : 'list'
})
const main = useGatewayResource(() => {
    const target = id.value
    // 主动登录或退出改变访问范围。刷新失效由原请求显示登录入口。
    void gateway.accessRevision.value
    return (signal) => gateway.getScholarPortal(target, signal).then((r) => r.data)
})
const portal = main.data
const scholar = computed(() => portal.value?.scholar)
const visibleScholarId = computed(() => scholar.value?.id)
const result = useGatewayResource(() => {
    const target = visibleScholarId.value
    const view = mode.value
    const params = { type: type.value, page: page.value, size: 20 }
    if (!target || view === 'coauthors') return null
    return (signal) => (view === 'timeline' ? gateway.getScholarTimeline(target, params, signal)
        : gateway.listScholarOutputs(target, params, signal)).then((r) => r.data)
})
const coauthors = useGatewayResource(() => {
    const target = visibleScholarId.value
    const snapshotId = one(route.query, 'snapshot') || undefined
    const current = page.value
    if (!target || mode.value !== 'coauthors') return null
    return (signal) => gateway.listScholarCoauthors(target, { snapshotId, page: current, size: 20 }, signal)
        .then(({ data, headers }) => ({
            items: data, snapshot: headers.get('X-Snapshot-Id'),
            total: Number(headers.get('X-Total-Count')), size: Number(headers.get('X-Page-Size')) || 20,
        }))
})
const completeness = useGatewayResource(() => {
    const target = visibleScholarId.value
    if (!target || gateway.identity.value?.scholarId !== target) return null
    return (signal) => gateway.getPortalCompleteness(target, signal).then((r) => r.data)
})
const missingKinds = { missingField: '缺少门户字段', unlinkedOutput: '待关联成果', missingSource: '缺少公开来源' }
const panelTime = (panel: PanelStatus) => (panel.state === 'stale' ? '旧数据 · ' : '数据时间 · ') + displayUtc(panel.dataAsOf)
function changeView(query: LocationQueryRaw) {
    void router.push({ query: { ...route.query, page: undefined, snapshot: undefined, ...query } })
}
function turnPage(next: number) {
    void router.push({ query: { ...route.query, page: next > 1 ? String(next) : undefined,
        snapshot: (coauthors.data.value?.snapshot ?? one(route.query, 'snapshot')) || undefined } })
}
function retryCoauthors() {
    if (coauthors.error.value?.status === 400 && one(route.query, 'snapshot')) changeView({})
    else coauthors.reload()
}
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="PROFILE / 03" en="SCHOLAR PROFILE" :title="scholar ? scholar.name + '的学者门户' : '学者门户'">
            <RouterLink class="text-link" :to="back">← 返回列表</RouterLink>
        </PageHeading>
        <ApiFeedback v-if="main.loading.value || main.error.value" :loading="main.loading.value" :error="main.error.value"
            missing-title="未找到学者档案" @retry="main.reload" />

        <div v-else-if="portal && scholar" class="detail-layout">
            <aside class="profile-panel dark-panel">
                <div class="record-meta"><span class="mono">#{{ scholar.id }}</span>
                    <span class="tag">{{ scholar.claimState === 'claimed' ? '已认领' : '未认领' }}</span></div>
                <span class="profile-avatar mono" aria-hidden="true">{{ scholar.name.slice(0, 1) }}</span>
                <h2>{{ scholar.name }}</h2>
                <p>{{ scholar.institutionNames.join('、') || '机构未提供' }}</p>
                <p>ORCID <span class="mono">{{ scholar.orcid ?? '未提供' }}</span></p>
                <div class="profile-rule" />
                <section aria-label="研究领域">
                    <h3>研究领域</h3>
                    <template v-if="portal.researchFields !== null">
                        <p>{{ portal.researchFields.join('、') || '暂无研究领域' }}</p>
                        <small>{{ panelTime(portal.panelStatus.researchFields) }}</small>
                    </template>
                    <p v-else role="status">研究领域暂时不可用</p>
                </section>
                <section aria-label="成果计数">
                    <h3>成果计数</h3>
                    <template v-if="portal.outputCounts !== null">
                        <dl class="portal-counts"><div v-for="kind in outputTypes" :key="kind.value">
                            <dt>{{ kind.label }}</dt><dd class="mono">{{ portal.outputCounts[kind.value] }}</dd>
                        </div></dl>
                        <small>{{ panelTime(portal.panelStatus.outputCounts) }}</small>
                    </template>
                    <p v-else role="status">成果计数暂时不可用</p>
                </section>
                <ActionButton v-if="!main.refreshError.value && Object.values(portal.panelStatus).some(({ state }) => state !== 'ready')"
                    :text="main.refreshing.value ? '正在更新门户信息' : '重新获取门户信息'"
                    :disabled="main.refreshing.value" size="xs" :rail="false" @click="main.refresh" />
                <ApiFeedback :error="main.refreshError.value" compact @retry="main.refresh" />
                <ActionButton v-if="scholar.claimState === 'unclaimed'" :to="'/claim?scholar=' + encodeURIComponent(scholar.id)"
                    variant="signal" text="认领此门户" size="sm" />
            </aside>

            <section class="profile-outputs">
                <div class="section-heading"><h2>学术成果</h2></div>
                <div class="pill-tabs" aria-label="门户视图">
                    <button v-for="tab in [{ id: 'list', label: '成果列表' }, { id: 'timeline', label: '研究足迹' },
                        { id: 'coauthors', label: '合作者' }]" :key="tab.id" type="button" :aria-pressed="mode === tab.id"
                        :class="{ 'is-active': mode === tab.id }" @click="changeView({ view: tab.id === 'list' ? undefined : tab.id })">{{ tab.label }}</button>
                </div>

                <template v-if="mode !== 'coauthors'">
                    <div class="pill-tabs" aria-label="成果类型">
                        <button type="button" :aria-pressed="!type" :class="{ 'is-active': !type }"
                            @click="changeView({ type: undefined })">全部</button>
                        <button v-for="kind in outputTypes" :key="kind.value" type="button" :aria-pressed="type === kind.value"
                            :class="{ 'is-active': type === kind.value }" @click="changeView({ type: kind.value })">{{ kind.label }}</button>
                    </div>
                    <ApiFeedback :loading="result.loading.value" :error="result.error.value" compact @retry="result.reload" />
                    <template v-if="result.data.value">
                        <OutputList v-if="result.data.value.items.length" :items="result.data.value.items" :return-to="route.fullPath" compact />
                        <p v-else class="notice">暂无此类型的关联成果。</p>
                        <ApiPager :previous="page > 1" :next="page * result.data.value.size < result.data.value.total"
                            :label="'第 ' + page + ' 页'" @previous="turnPage(page - 1)" @next="turnPage(page + 1)" />
                    </template>
                </template>
                <template v-else>
                    <ApiFeedback :loading="coauthors.loading.value" :error="coauthors.error.value" compact
                        missing-title="合作者快照暂时不可用" @retry="retryCoauthors" />
                    <template v-if="coauthors.data.value">
                        <ul v-if="coauthors.data.value.items.length">
                            <li v-for="person in coauthors.data.value.items" :key="person.id">
                                <RouterLink :to="{ name: 'scholar-detail', params: { id: person.id } }">{{ person.name }}</RouterLink>
                                <span v-if="person.institutionNames.length"> · {{ person.institutionNames.join('、') }}</span>
                            </li>
                        </ul>
                        <p v-else class="notice">暂无公开的合作者。</p>
                        <ApiPager :previous="page > 1"
                            :next="Boolean(coauthors.data.value.snapshot) && page * coauthors.data.value.size < coauthors.data.value.total"
                            :label="'第 ' + page + ' 页'" @previous="turnPage(page - 1)" @next="turnPage(page + 1)" />
                    </template>
                </template>

                <section v-if="gateway.identity.value?.scholarId === scholar.id" class="notice" aria-label="门户完善度">
                    <h3>门户完善度</h3>
                    <ApiFeedback :loading="completeness.loading.value" :error="completeness.error.value"
                        compact @retry="completeness.reload" />
                    <template v-if="completeness.data.value">
                        <ul v-if="completeness.data.value.missingItems.length">
                            <li v-for="item in completeness.data.value.missingItems" :key="[item.kind, item.field, item.targetId].join('-')">
                                {{ missingKinds[item.kind] }}{{ item.field || item.targetId ? ' · ' + (item.field ?? item.targetId) : '' }}
                            </li>
                        </ul>
                        <p v-else>当前没有完善度提示。</p>
                        <ActionButton :to="'/profile/manage?scholarId=' + encodeURIComponent(scholar.id)" text="前往维护" size="xs" />
                    </template>
                </section>
            </section>
        </div>
    </div>
</template>
