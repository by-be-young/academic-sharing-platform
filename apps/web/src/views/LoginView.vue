<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import { gateway, GatewayError } from '@/api/gateway'
import { localReturn } from '@/api/display'

const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const busy = ref(false)
const error = ref<GatewayError>()
const identity = gateway.identity
const returnTarget = () => {
    const target = localReturn(route.query.returnTo, '/')
    return router.resolve(target).name === 'login' ? '/' : target
}

/** 表单仅把授权凭据交给网关，成功后恢复触发登录的站内路径。 */
async function submit() {
    if (busy.value) return
    error.value = undefined
    busy.value = true
    try {
        await gateway.signIn(username.value.trim(), password.value)
        password.value = ''
        await router.replace(returnTarget())
    } catch (failure) {
        error.value = failure instanceof GatewayError ? failure : new GatewayError(0, null, null, '登录失败')
    } finally {
        busy.value = false
    }
}
async function logout() {
    if (busy.value) return
    error.value = undefined
    busy.value = true
    try {
        await gateway.signOut()
    } catch (failure) {
        error.value = failure instanceof GatewayError ? failure : new GatewayError(0, null, null, '退出失败')
    } finally {
        busy.value = false
    }
}
</script>

<template>
    <div class="workspace wrap">
        <PageHeading code="IDENTITY / 13" en="ACCESS YOUR WORKSPACE" title="登录格物志" />
        <div class="detail-layout">
            <aside class="profile-panel dark-panel">
                <span class="eyebrow">IDENTITY &amp; ACCESS</span>
                <h2>账号与档案</h2>
                <p>公开成果可直接浏览。受限档案和门户维护按账号权限开放。</p>
            </aside>
            <section class="content-panel">
                <template v-if="identity">
                    <h2>{{ identity.username }}</h2>
                    <ActionButton :to="returnTarget()" text="返回档案" size="sm" />
                    <ActionButton text="退出登录" size="sm" :disabled="busy" @click="logout" />
                </template>
                <form v-else @submit.prevent="submit">
                    <label for="login-account">账号</label>
                    <input id="login-account" v-model="username" autocomplete="username" required />
                    <label for="login-password">密码</label>
                    <input id="login-password" v-model="password" type="password" autocomplete="current-password" required />
                    <ActionButton :text="busy ? '正在登录' : '登录'" type="submit" variant="signal" size="sm" :disabled="busy" />
                </form>
                <div v-if="error" class="notice" role="alert">
                    <p v-if="identity">退出未完成，请重新点击退出登录。</p>
                    <p v-else>{{ error.status === 401 ? '账号或密码有误，请核对后重试。' : '身份服务暂时不可用，请稍后重试。' }}</p>
                    <p v-if="error.traceId">追踪 ID <code>{{ error.traceId }}</code></p>
                </div>
            </section>
        </div>
    </div>
</template>
