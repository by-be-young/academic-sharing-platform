<script setup lang="ts">
import { ref, onMounted } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useTask } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 只展示审计服务已脱敏的快照，按追踪号和对象定位事件。 */
const page = ref(1), total = ref(0), rows = ref<api.AuditEvent[]>([])
const filters = ref({traceId:'', actorId:'', objectType:'', objectId:'', result:''})
function load(next:number) {
    run(async () => {
        rows.value = []
        const data = await api.listAuditEvents({...filters.value,page:next,size:20})
        rows.value = data.items
        page.value = data.page
        total.value = data.total
    })
}
onMounted(()=>load(1))
</script>
<template>
    <WorkPanel admin title="审计记录" :busy="busy" :failed="failed" :message="message" :page="page" :total="total" @load="load">
        <form @submit.prevent="load(1)">
            <label>追踪号<input v-model.trim="filters.traceId" /></label>
            <label>操作人<input v-model.trim="filters.actorId" /></label>
            <label>对象类型<input v-model.trim="filters.objectType" /></label>
            <label>对象编号<input v-model.trim="filters.objectId" /></label>
            <label>结果<input v-model.trim="filters.result" /></label>
            <ActionButton type="submit" text="筛选" variant="signal" />
        </form>
        <p v-if="!busy && !failed && !rows.length">暂无匹配事件</p>
        <article v-for="row in rows" :key="row.id">
            <h3>{{ row.action }} · {{ row.result }}</h3>
            <p>{{ row.createdAt }} · {{ row.actorType }} {{ row.actorId }} · {{ row.objectType }} {{ row.objectId }} · {{ row.traceId }}</p>
            <p>{{ row.detail }}</p>
            <strong>变更前</strong><pre>{{ JSON.stringify(row.beforeValue,null,2) }}</pre>
            <strong>变更后</strong><pre>{{ JSON.stringify(row.afterValue,null,2) }}</pre>
        </article>
    </WorkPanel>
</template>
