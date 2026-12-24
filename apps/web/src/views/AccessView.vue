<script setup lang="ts">
import { ref } from 'vue'
import WorkPanel from '@/components/WorkPanel.vue'
import ActionButton from '@/components/ActionButton.vue'
import * as api from '@/api/workbench'
import { useTask } from '@/api/task'

const { busy, failed, message, run } = useTask()

/** 权限变更只展示服务端回执，提交成功后清空理由。 */
const account = ref(''), reason = ref('')
const permission = ref<api.PermissionChange['permission']>('collection:manage')
const grant = ref(true)
function submit() {
    run(async () => {
        const receipt = await (grant.value ? api.grantPermission : api.revokePermission)(
            account.value, { permission: permission.value, reason: reason.value })
        message.value = receipt.accountId + (receipt.granted ? ' 已授予 ' : ' 已撤销 ') + receipt.permission
        reason.value = ''
    })
}
</script>
<template>
    <WorkPanel admin title="权限管理" :busy="busy" :failed="failed" :message="message">
        <form @submit.prevent="submit">
            <label>账号编号<input v-model.trim="account" required /></label>
            <label>权限范围<select v-model="permission">
                <option value="collection:manage">采集管理</option><option value="claim:review">认领审核</option>
                <option value="data:govern">数据治理</option><option value="permission:configure">权限配置</option>
            </select></label>
            <label>操作<select v-model="grant"><option :value="true">授予</option><option :value="false">撤销</option></select></label>
            <label>变更理由<input required v-model.trim="reason" /></label>
            <ActionButton type="submit" variant="signal" :text="grant ? '确认授予' : '确认撤销'" />
        </form>
    </WorkPanel>
</template>
