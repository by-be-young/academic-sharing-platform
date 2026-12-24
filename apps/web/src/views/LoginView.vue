<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import { request, session } from '@/api/client'
import { useTask } from '@/api/task'

/** 认领与管理共用网关会话，令牌仅由客户端在内存保管，不写入持久化存储。 */
const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const signedIn = ref(Boolean(session.accessToken))
const { run, busy, failed, message } = useTask()

/** 只接受站内绝对路径作为登录后的返回目标，避免开放重定向。 */
function redirectTarget(): string {
    const raw = route.query.redirect
    return typeof raw === 'string' && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/claim/status'
}

function login(): void {
    void run(async () => {
        try {
            const tokens = await request<{ accessToken: string; csrfToken: string }>('/api/v1/auth/login', {
                method: 'POST',
                body: { username: username.value, password: password.value },
                retried: true,
            })
            session.set(tokens.accessToken, tokens.csrfToken)
            signedIn.value = true
            message.value = '登录成功'
            await router.push(redirectTarget())
        } finally {
            password.value = ''
        }
    })
}

function logout(): void {
    void run(async () => {
        await request('/api/v1/auth/logout', { method: 'POST' })
        session.clear()
        signedIn.value = false
        message.value = '已退出登录'
    })
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="IDENTITY / 13"
            en="ACCESS YOUR WORKSPACE"
            title="回到你的研究现场"
            description="浏览公开档案无需登录。申请认领与维护门户需要通过身份与权限校验。"
        />
        <div class="detail-layout">
            <aside class="profile-panel dark-panel">
                <span class="eyebrow">IDENTITY & ACCESS</span>
                <h2>账号、档案、资格<br />各司其职</h2>
                <p>登录账号用于识别申请人；学者档案用于组织学术信息；审核通过才授予对应管理资格。</p>
                <p>申请人不能审核自己的申请，四类管理权限分别授权。</p>
            </aside>
            <section class="content-panel">
                <h2>{{ signedIn ? '已登录' : '账号登录' }}</h2>
                <p v-if="!signedIn" class="muted">使用平台账号登录；凭据仅用于本次网关鉴权，不写入浏览器存储。</p>
                <form v-if="!signedIn" @submit.prevent="login">
                    <label for="login-account">账号</label>
                    <input id="login-account" v-model.trim="username" required autocomplete="username" />
                    <label for="login-password">密码</label>
                    <input id="login-password" v-model="password" required type="password" autocomplete="current-password" />
                    <ActionButton text="登录" type="submit" variant="signal" size="sm" :disabled="busy" />
                </form>
                <div v-else class="button-row">
                    <ActionButton to="/claim/status" text="我的申请" size="sm" />
                    <ActionButton to="/profile/manage" text="维护门户" size="sm" />
                    <ActionButton to="/admin/collection" text="管理工作台" size="sm" />
                    <ActionButton text="退出登录" size="sm" variant="plate" :disabled="busy" @click="logout" />
                </div>
                <p v-if="message" :class="failed ? 'form-error' : 'notice'" :role="failed ? 'alert' : 'status'">
                    {{ message }}
                </p>
                <p class="fine-print">
                    会话失效时返回登录页并保留安全的站内返回目标；无权限操作使用独立的禁止访问页面，不显示为无数据。
                    需要查看公开档案可直接<RouterLink class="text-link" to="/scholars">进入学者目录</RouterLink>。
                </p>
            </section>
        </div>
    </div>
</template>