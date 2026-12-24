<script setup lang="ts">
import { ref } from 'vue'
import { request, session } from '@/api/client'
import { useTask } from '@/api/task'
import ActionButton from '@/components/ActionButton.vue'
import WorkPanel from '@/components/WorkPanel.vue'

/** 认领与管理共用网关会话，令牌仅由客户端在内存保管。 */
const username = ref(''), password = ref('')
const signedIn = ref(Boolean(session.accessToken))
const {run,busy,failed,message} = useTask()
function login() {
    run(async () => {
        try {
            const tokens = await request<{accessToken:string;csrfToken:string}>('/api/v1/auth/login',
                {method:'POST',body:{username:username.value,password:password.value},retried:true})
            session.set(tokens.accessToken,tokens.csrfToken)
            signedIn.value = true
            message.value = '登录成功'
        } finally {
            password.value = ''
        }
    })
}
function logout() {
    run(async () => {
        await request('/api/v1/auth/logout',{method:'POST'})
        session.clear()
        signedIn.value = false
        message.value = '已退出登录'
    })
}
</script>
<template>
    <WorkPanel title="账号登录" :busy="busy" :failed="failed" :message="message">
        <form v-if="!signedIn" @submit.prevent="login">
            <label>账号<input required autocomplete="username" v-model.trim="username" /></label>
            <label>密码<input required type="password" autocomplete="current-password" v-model="password" /></label>
            <ActionButton type="submit" text="登录" variant="signal" />
        </form>
        <section v-else>
            <ActionButton to="/claim/status" text="我的申请" />
            <ActionButton to="/admin/collection" text="管理工作台" />
            <ActionButton text="退出登录" @click="logout" />
        </section>
    </WorkPanel>
</template>
