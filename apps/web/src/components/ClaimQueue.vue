<script setup lang="ts">
import { ref, onMounted } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useTask, upload, download } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 申请人和审核人使用各自的列表与详情接口，申诉与原申请分别绑定版本。 */
const props = defineProps<{review:boolean}>()
const appeals = ref(false), page = ref(1), total = ref(0)
type Entry = api.Claim | api.ClaimAppeal
const rows = ref<Entry[]>([]), selected = ref<Entry>(), detail = ref<api.ClaimDetail>()
const reason = ref(''), files = ref<HTMLInputElement>()
const clear = ref(false), valid = ref(false), consistent = ref(false)

async function refresh(next:number) {
    const list = appeals.value
        ? props.review ? api.listClaimAppealsForReview : api.listMyClaimAppeals
        : props.review ? api.listClaimsForReview : api.listMyClaims
    selected.value = undefined
    rows.value = []
    total.value = 0
    const result = await list({page:next, size:20})
    rows.value = result.items
    page.value = result.page
    total.value = result.total
}
function load(next:number) { run(() => refresh(next)) }
onMounted(() => load(1))
function open(row:Entry) {
    run(async () => {
        selected.value = undefined
        detail.value = 'claimId' in row ? undefined :
            await (props.review ? api.getClaimForReview : api.getMyClaim)(row.id)
        selected.value = detail.value ?? row
        reason.value = ''
        clear.value = valid.value = consistent.value = false
    })
}
function decide(row:Entry, decision:api.ClaimReview['decision']) {
    run(async () => {
        const review = appeals.value ? api.reviewClaimAppeal : api.reviewClaim
        await review(row.id, {decision, reason:reason.value, version:row.version,
            checkClear:clear.value, checkValid:valid.value, checkConsistent:consistent.value})
        await refresh(page.value)
        message.value = '审核结果已提交'
    })
}
function supplement(row:Entry) {
    run(async () => {
        const evidenceIds = await upload(Array.from(files.value?.files ?? []))
        const version = row.version
        if (row.status === 'rejected') await api.requestClaimAppeal(row.id,{version,reason:reason.value,evidenceIds})
        else await api.supplementClaimEvidence(row.id,{version,evidenceIds})
        await refresh(page.value)
        message.value = '已提交，请查看最新进度'
    })
}
</script>
<template>
    <WorkPanel :admin="review" :title="review ? '认领审核' : '申请反馈'" :busy="busy" :failed="failed" :message="message" :page="page" :total="total" @load="load">
        <section>
            <ActionButton text="认领申请" :variant="appeals?'quiet':'plate'" @click="appeals=false;load(1)" />
            <ActionButton text="申诉记录" :variant="appeals?'plate':'quiet'" @click="appeals=true;load(1)" />
        </section>
        <p v-if="!busy && !failed && !rows.length">暂无记录</p>
        <article v-for="row in rows" :key="row.id">
            <strong>{{ row.id }}</strong>{{ row.status }} · {{ row.submittedAt }}
            <ActionButton text="查看详情" @click="open(row)" />
            <template v-if="selected?.id === row.id">
                <p v-if="detail">学者 {{ detail.scholarId }} · {{ detail.applicantName }} · {{ detail.institution }} · {{ detail.contactEmail }}<br />
                    {{ detail.statement }} {{ detail.missingConditions.join('，') }} · 关联成果 {{ detail.selectedOutputIds.join('、') }}</p>
                <p v-if="'claimId' in selected">原申请 {{ selected.claimId }} · {{ selected.reason }}</p>
                <p v-if="selected.reviewReason">审核意见 {{ selected.reviewReason }}</p>
                <p v-if="detail?.previousApplicationId">上次申请 {{ detail.previousApplicationId }}</p>
                <ActionButton v-if="!review && detail?.status === 'rejected'" text="重新申请"
                    :to="`/claim?scholar=${encodeURIComponent(detail.scholarId)}&previous=${encodeURIComponent(detail.id)}`" />
                <ActionButton v-for="id in ('evidenceIds' in selected ? selected.evidenceIds : detail?.evidence.map(e=>e.id))"
                    :key="id" :text="'下载材料 '+id" @click="run(()=>download(id))" />
                <template v-if="review && selected.status==='pending_review' && detail?.queueState!=='held'">
                    <label><input type="checkbox" v-model="clear" />材料清晰</label>
                    <label><input type="checkbox" v-model="valid" />证明有效</label>
                    <label><input type="checkbox" v-model="consistent" />身份一致</label>
                    <label>审核依据<input v-model.trim="reason" /></label>
                    <ActionButton text="通过" variant="signal" :disabled="!reason || !clear || !valid || !consistent" @click="decide(selected,'approve')" />
                    <ActionButton text="驳回" :disabled="!reason" @click="decide(selected,'reject')" />
                </template>
                <form v-if="!review && !appeals && ['pending_conditions','rejected'].includes(selected.status)" @submit.prevent="supplement(selected)">
                    <label v-if="selected.status==='rejected'">申诉理由<input v-model.trim="reason" required /></label>
                    <label>新增证明材料<input type="file" multiple ref="files" required accept=".pdf,.png,.jpg,.jpeg" /></label>
                    <ActionButton type="submit" :text="selected.status==='rejected' ? '提交申诉' : '补交材料'" />
                </form>
            </template>
        </article>
    </WorkPanel>
</template>
