<script setup lang="ts">
import { ref, onMounted, watch } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useTask } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 修改治理依据即废弃预览，执行时只提交已核对的预览标识与版本。 */
const page = ref(1), total = ref(0), rows = ref<api.GovernanceItem[]>([])
const item = ref<api.GovernanceItem>(), preview = ref<api.GovernancePreview>()
const execution = ref<api.GovernanceExecution>()
const reason = ref(''), target = ref(''), action = ref<api.GovernanceChange['action']>('merge')
watch([item,reason,target,action],()=>{ preview.value=undefined; execution.value=undefined })
function load(next:number) {
    run(async () => {
        item.value = undefined
        rows.value = []
        const data = await api.listGovernanceItems({page:next,size:20})
        rows.value = data.items
        page.value = data.page
        total.value = data.total
    })
}
onMounted(()=>load(1))
function inspect(row:api.GovernanceItem) {
    run(async () => {
        preview.value = undefined
        preview.value = await api.previewGovernance(row.id, {version:row.version,action:action.value,
            reason:reason.value, ...(action.value==='merge' ? {targetId:target.value} : {})})
    })
}
function execute(row:api.GovernanceItem, plan:api.GovernancePreview) {
    run(async () => {
        try {
            const receipt = await api.executeGovernance(row.id,{previewId:plan.previewId,version:plan.version})
            execution.value = receipt
            const actual = new Set(receipt.affectedIds)
            const equal = actual.size===plan.affectedIds.length && plan.affectedIds.every(id=>actual.has(id))
            message.value = equal ? '执行与预览的影响对象一致' : '影响对象有差异，请按审计号核查'
            failed.value = !equal
        } catch (error) {
            preview.value = undefined
            throw error
        }
    })
}
</script>
<template>
    <WorkPanel admin title="数据治理" :busy="busy" :failed="failed" :message="message" :page="page" :total="total" @load="load">
        <p v-if="!busy && !failed && !rows.length">暂无治理项</p>
        <article v-for="row in rows" :key="row.id">
            <strong>{{ row.kind }} · {{ row.objectId }}</strong>{{ row.status }} · v{{ row.version }}
            <span>{{ row.evidence?.summary }}</span>
            <ActionButton v-if="row.status==='pending'" text="核对治理项" @click="item=row;reason='';target=''" />
            <template v-if="item===row">
                <form v-if="!execution" @submit.prevent="inspect(row)">
                    <label>操作<select v-model="action"><option value="merge">合并</option><option value="correct">纠正</option><option value="restore">恢复</option></select></label>
                    <label v-if="action==='merge'">保留成果编号<input v-model.trim="target" required /></label>
                    <label>依据<input v-model.trim="reason" required /></label>
                    <ActionButton text="预览影响" type="submit" />
                </form>
                <template v-if="preview">
                    <p>预览 · 成果 {{ preview.affectedOutputs }} · 学者 {{ preview.affectedScholars }} · 检索 {{ preview.affectedSearch }} · 对象 {{ preview.affectedIds.join('、') }}</p>
                    <p v-if="execution">执行 · 对象 {{ execution.affectedIds.join('、') }} · 审计号 {{ execution.auditId }}</p>
                    <ActionButton v-else variant="signal" text="确认执行" @click="execute(row,preview)" />
                </template>
            </template>
        </article>
    </WorkPanel>
</template>
