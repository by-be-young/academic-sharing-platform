<script setup lang="ts">
/** 以完善度接口核验维护资格，使用当前门户版本提交，冲突后保留输入供重读比较。 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, ApiError } from '@/api/client'
import type { PortalCompleteness, ScholarPortal } from '@/api/contract'

const route = useRoute()
const scholarId = computed(() => String(route.query.scholar ?? ''))
const portal = ref<ScholarPortal | null>(null)
const checklist = ref<PortalCompleteness['missingItems']>([])
const status = ref<'loading' | 'ready' | 'error' | 'forbidden'>('loading')
const message = ref('')
const saving = ref(false)
const name = ref('')
const orcid = ref('')
const fields = ref('')
const visibility = ref<'' | 'public' | 'restricted'>('')
const fieldsEditable = ref(false)
const conflict = ref(false)
let loadSequence = 0

async function load(): Promise<void> {
    const sequence = ++loadSequence
    const id = scholarId.value
    status.value = 'loading'
    message.value = ''
    conflict.value = false
    visibility.value = ''
    if (!id) {
        status.value = 'error'
        message.value = '请从学者门户进入维护页面。'
        return
    }
    try {
        const completeness = await api.getPortalCompleteness(id)
        if (sequence !== loadSequence) return
        const current = await api.getScholarPortal(id)
        if (sequence !== loadSequence) return
        portal.value = current
        checklist.value = completeness.missingItems
        name.value = current.scholar.name
        orcid.value = current.scholar.orcid ?? ''
        fields.value = (current.researchFields ?? []).join(', ')
        fieldsEditable.value = current.researchFields !== null
        status.value = 'ready'
    } catch (error) {
        if (sequence !== loadSequence) return
        status.value = error instanceof ApiError && error.status === 403 ? 'forbidden' : 'error'
        message.value = error instanceof ApiError ? error.message : '门户维护读取失败'
    }
}

async function save(kind: 'profile' | 'visibility'): Promise<void> {
    if (!portal.value || status.value !== 'ready' || saving.value || conflict.value) return
    if (kind === 'visibility' && !visibility.value) return
    saving.value = true
    message.value = ''
    const current = portal.value
    const id = scholarId.value
    try {
        const key = globalThis.crypto.randomUUID()
        const version = current.version
        const receipt = kind === 'profile'
            ? await api.updateScholarPortal(id, {
                version, name: name.value, orcid: orcid.value || null,
                ...(fieldsEditable.value ? { researchFields: fields.value.split(',').map(s => s.trim()).filter(Boolean) } : {}),
            }, key)
            : await api.setPortalVisibility(id, {
                version, portalInformation: visibility.value as 'public' | 'restricted', claimEvidence: 'authorized_only',
            }, key)
        if (portal.value !== current || scholarId.value !== id) return
        current.version = receipt.version
        message.value = '已保存。'
        try {
            const refreshed = await api.getPortalCompleteness(id)
            if (portal.value === current && scholarId.value === id) checklist.value = refreshed.missingItems
        } catch (error) {
            if (portal.value !== current || scholarId.value !== id) return
            if (error instanceof ApiError && error.isForbidden) {
                status.value = 'forbidden'
                message.value = '保存后已无权读取完善提示。'
                return
            }
            message.value = '已保存，完善提示刷新失败，请重新读取。'
        }
    } catch (error) {
        if (portal.value !== current || scholarId.value !== id) return
        conflict.value = error instanceof ApiError && error.status === 409
        if (error instanceof ApiError && error.status === 403) status.value = 'forbidden'
        message.value = conflict.value ? '对象版本已变化，输入已保留。请重新读取后核对并提交。'
            : error instanceof ApiError ? error.message : '保存失败，请重试。'
    } finally {
        saving.value = false
    }
}

function itemLink(item: PortalCompleteness['missingItems'][number]): string {
    return item.kind === 'missingField' ? `#profile-${item.field}` : `/outputs/${item.targetId}`
}
function itemLabel(item: PortalCompleteness['missingItems'][number]): string {
    const labels: Record<string, string> = { orcid: 'ORCID', institutionNames: '所属机构', researchFields: '研究领域' }
    return item.kind === 'missingField' ? `补充${labels[item.field ?? ''] ?? item.field}`
        : item.kind === 'unlinkedOutput' ? `核对未关联成果 ${item.targetId}` : `补齐成果来源 ${item.targetId}`
}
watch(scholarId, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="PROFILE / 03" title="门户维护" en="MAINTAIN YOUR PROFILE">
            <RouterLink v-if="scholarId" :to="`/scholars/${scholarId}`" class="text-link">返回学者门户</RouterLink>
        </PageHeading>
        <StatePanel v-if="status === 'loading'" kind="loading" title="正在读取维护资格与门户" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权维护此门户" :message="message" />
        <StatePanel v-else-if="status === 'error'" kind="error" title="门户维护暂时不可用" :message="message">
            <ActionButton text="重新读取" @click="load" />
        </StatePanel>
        <div v-else class="detail-layout">
            <aside class="profile-panel dark-panel">
                <h2>完善提示 · {{ checklist.length }} 项</h2>
                <ul class="maintenance-list">
                    <li v-for="(item, index) in checklist" :key="index"><a :href="itemLink(item)">{{ itemLabel(item) }}</a></li>
                </ul>
                <p v-if="!checklist.length">当前维护清单为空。</p>
            </aside>
            <section class="content-panel">
                <form @submit.prevent="save('profile')">
                    <h2>门户信息</h2>
                    <label for="profile-name">姓名</label><input id="profile-name" v-model="name" required />
                    <label for="profile-orcid">ORCID</label><input id="profile-orcid" v-model="orcid" pattern="[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]" />
                    <label for="profile-researchFields">研究领域代码，以英文逗号分隔</label>
                    <input id="profile-researchFields" v-model="fields" :disabled="!fieldsEditable" />
                    <p id="profile-institutionNames">所属机构 {{ portal?.scholar.institutionNames.join('、') || '未提供' }}</p>
                    <ActionButton text="保存门户信息" type="submit" :disabled="saving || conflict" />
                </form>
                <form @submit.prevent="save('visibility')">
                    <h2>对象可见性</h2>
                    <label for="portal-visibility">门户展示信息整体的目标可见性</label>
                    <select id="portal-visibility" v-model="visibility" required><option value="" disabled>选择可见性</option><option value="public">公开</option><option value="restricted">受限</option></select>
                    <p>认领材料仅授权对象可访问。</p>
                    <p v-if="visibility === 'restricted'">保存后，未获授权的访客将无法查看门户信息。</p>
                    <ActionButton text="应用可见性" type="submit" :disabled="saving || conflict" />
                </form>
                <p v-if="message" class="notice" role="status">{{ message }}</p>
                <ActionButton text="重新读取门户" :disabled="saving" @click="load" />
            </section>
        </div>
    </div>
</template>
