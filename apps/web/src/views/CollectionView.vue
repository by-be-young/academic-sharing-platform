<script setup lang="ts">
import { ref, onMounted } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useTask } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 任务状态和下游回执分列；停止及重开携带服务端最新版本。 */
const page = ref(1), total = ref(0), rows = ref<api.CollectionTask[]>([])
const status = ref<api.CollectionTask['status']>(), sourceId = ref('')
const mode = ref<api.CollectionTaskRequest['mode']>('incremental')
const reasons = ref<Record<string,string>>({})
const states = {PENDING:'等待中',RUNNING:'运行中',SUCCESS:'成功',FAILED:'失败',RETRYING:'重试中',STOPPED:'已停止'}
async function refresh(next:number) {
    rows.value = []
    const data = await api.listCollectionTasks({page:next,size:20,status:status.value})
    rows.value = data.items
    total.value = data.total
    page.value = data.page
}
function load(next:number) { run(()=>refresh(next)) }
onMounted(()=>load(1))
function create() {
    run(async ()=>{
        const task = await api.createCollectionTask({sourceId:sourceId.value,mode:mode.value,windowStart:null,windowEnd:null})
        sourceId.value = ''
        status.value = undefined
        await refresh(1)
        message.value = '已创建任务 '+task.id
    })
}
function change(task:api.CollectionTask) {
    run(async ()=>{
        const action = ['FAILED','STOPPED'].includes(task.status) ? 'reopen' : 'stop'
        await api.actOnCollectionTask(task.id,{action,version:task.version,reason:reasons.value[task.id]!})
        delete reasons.value[task.id]
        await refresh(page.value)
        message.value = '操作已提交，请刷新查看回执'
    })
}
</script>
<template>
    <WorkPanel admin title="采集任务" :busy="busy" :failed="failed" :message="message" :page="page" :total="total" @load="load">
        <form @submit.prevent="create">
            <label>已登记来源编号<input v-model.trim="sourceId" required /></label>
            <label>采集方式<select v-model="mode"><option value="incremental">增量</option><option value="full">全量</option></select></label>
            <ActionButton text="创建任务" type="submit" variant="signal" />
        </form>
        <label>按状态筛选<select v-model="status" @change="load(1)">
            <option :value="undefined">全部状态</option>
            <option v-for="(label,key) in states" :key="key" :value="key">{{ label }}</option>
        </select></label>
        <p v-if="!busy && !failed && !rows.length">暂无匹配任务</p>
        <article v-for="task in rows" :key="task.id">
            <h3>{{ task.id }} · {{ states[task.status] }} {{ task.resultStatus }}</h3>
            <p>进度 {{ task.processed }} / {{ task.total ?? '未知' }} · 获取 {{ task.fetched }} · 失败 {{ task.failed }} · 第 {{ task.attempt }} 次</p>
            <p>索引 {{ task.downstream.indexState }} · 统计 {{ task.downstream.statsState }} · {{ task.progressUpdatedAt }}</p>
            <p>{{ task.failureReasons.join('、') }} {{ task.operation?.state }}</p>
            <form v-if="task.status!=='SUCCESS' && (!task.operation || task.operation.state==='completed')" @submit.prevent="change(task)">
                <label>操作理由<input required v-model.trim="reasons[task.id]" /></label>
                <ActionButton type="submit" :text="['FAILED','STOPPED'].includes(task.status)?'重新开启':'停止任务'" />
            </form>
        </article>
    </WorkPanel>
</template>
