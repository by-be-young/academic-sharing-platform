<script setup lang="ts">
import { ref } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useRoute } from 'vue-router'
import { useTask, upload } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 由门户预填档案编号，提交后显示服务端申请号。 */
const route = useRoute()
const scholar = ref(String(route.query.scholar ?? ''))
const name = ref(''), institution = ref(''), email = ref(''), statement = ref(''), outputs = ref('')
const files = ref<HTMLInputElement>()
const submitted = ref(false)
function submit() {
    if (submitted.value) return
    run(async () => {
        const result = await api.submitClaim({
            scholarId: scholar.value, applicantName: name.value, contactEmail: email.value,
            institution: institution.value || null, statement: statement.value,
            previousApplicationId: route.query.previous ? String(route.query.previous) : null,
            selectedOutputIds: [...new Set(outputs.value.split(/[,，\s]+/).filter(Boolean))],
            evidenceIds: await upload(Array.from(files.value?.files ?? [])),
        })
        submitted.value = true
        message.value = '申请已提交 · ' + result.id + ' · ' + result.status
    })
}
</script>
<template>
    <WorkPanel title="认领申请" :busy="busy" :failed="failed" :message="message">
        <form v-if="!submitted" @submit.prevent="submit">
            <h2>核对档案与申请人信息</h2>
            <label>学者编号<input required v-model.trim="scholar" /></label>
            <label>姓名<input required maxlength="255" v-model.trim="name" /></label>
            <label>机构<input maxlength="255" v-model.trim="institution" /></label>
            <label>联系邮箱<input required type="email" maxlength="320" v-model.trim="email" /></label>
            <label>关联成果编号，逗号分隔<input v-model="outputs" /></label>
            <label>申请说明<textarea maxlength="1024" v-model="statement" /></label>
            <label>证明材料 · PDF、JPG、PNG，单件 5 MB，合计 20 MB
                <input type="file" ref="files" multiple accept="application/pdf,image/jpeg,image/png" />
            </label>
            <ActionButton variant="signal" type="submit" text="提交认领" />
        </form>
        <ActionButton to="/claim/status" text="查看申请反馈" />
    </WorkPanel>
</template>
