<script setup lang="ts">
/**
 * 账号入口：左侧身份通行证图形、右侧登录表单，底部引导注册账号。
 * 复用网关会话与 useTask 的错误/忙碌反馈；登录后收为身份卡与两个工作入口，不再保留裸按钮列表。
 */
import { computed, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { request, session, type SessionIdentity } from '@/api/client'
import { firstAdminPath } from '@/api/permissions'
import { useTask } from '@/api/task'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import type { IconName } from '@/components/icons'

const route = useRoute()
const router = useRouter()
const username = ref(''), password = ref('')
const signedIn = ref(Boolean(session.accessToken))
const { run, busy, failed, message } = useTask()

/** 只接受站内工作台路径回跳，避免开放重定向或回到登录页自身。 */
const redirect = computed(() => {
    const raw = route.query.redirect
    const value = Array.isArray(raw) ? raw[0] : raw
    if (typeof value !== 'string') return ''
    if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/login') || value.startsWith('/register')) return ''
    return value
})

/** 注册入口带上站内回跳目标；注册成功后按同一目标返回。 */
const registerTo = computed(() => redirect.value ? { path: '/register', query: { redirect: redirect.value } } : '/register')

const displayName = computed(() => session.identity?.username || username.value.trim() || '已登录账号')

const PERMISSIONS: ReadonlyArray<{ icon: IconName; label: string }> = [
    { icon: 'claim', label: '学者认领' },
    { icon: 'id-card', label: '门户维护' },
    { icon: 'database', label: '采集管理' },
    { icon: 'locked', label: '审核权限' },
]

/** 零权限账号不显示管理工作台入口；有管理权限时直接落到第一个可访问模块。 */
const workEntries = computed<ReadonlyArray<{ to: string; icon: IconName; label: string; hint: string }>>(() => {
    if (!signedIn.value) return []
    const entries: Array<{ to: string; icon: IconName; label: string; hint: string }> = [
        { to: '/workbench/claims', icon: 'claim', label: '我的申请', hint: '查看认领进度' },
    ]
    const adminPath = firstAdminPath()
    if (adminPath) entries.push({ to: adminPath, icon: 'database', label: '管理工作台', hint: '采集、审核与治理' })
    return entries
})

function login(): void {
    if (!username.value.trim() || !password.value) {
        failed.value = true
        message.value = '请输入账号和密码'
        return
    }
    run(async () => {
        try {
            const tokens = await request<{ accessToken: string; csrfToken: string; identity?: SessionIdentity }>('/api/v1/auth/login',
                { method: 'POST', body: { username: username.value, password: password.value }, retried: true })
            session.set(tokens.accessToken, tokens.csrfToken, tokens.identity ?? null)
            signedIn.value = true
            message.value = '登录成功'
            if (redirect.value) await router.replace(redirect.value)
        } finally {
            password.value = ''
        }
    }, 'login')
}

function logout(): void {
    run(async () => {
        await request('/api/v1/auth/logout', { method: 'POST' })
        session.clear()
        signedIn.value = false
        message.value = '已退出登录'
    })
}
</script>

<template>
    <div class="access wrap">
        <header class="access-top">
            <span class="eyebrow"><span class="access-slashes" aria-hidden="true">///</span> ACCOUNT / IDENTITY GATE</span>
            <span class="access-top-code mono">SCHOLARIS · ACCESS 01</span>
        </header>

        <div class="access-grid">
            <aside class="access-visual dark-panel" aria-label="账号用途">
                <div class="access-visual-head">
                    <span class="eyebrow">IDENTITY PASS</span>
                    <span class="mono access-pass-no">NO. 0001 / 2026</span>
                </div>

                <div class="access-orbit" aria-hidden="true">
                    <svg viewBox="0 0 360 360" focusable="false">
                        <circle cx="180" cy="180" r="148" class="access-ring is-dashed" />
                        <circle cx="180" cy="180" r="112" class="access-ring" />
                        <circle cx="180" cy="180" r="72" class="access-ring is-strong" />
                        <path d="M180 22v36M180 302v36M22 180h36M302 180h36" class="access-tick" />
                        <path d="M180 68v18M180 274v18M68 180h18M274 180h18" class="access-tick" />
                        <circle cx="180" cy="32" r="7" class="access-node is-signal" />
                        <circle cx="320" cy="226" r="6" class="access-node" />
                        <circle cx="48" cy="238" r="5" class="access-node" />
                        <circle cx="242" cy="54" r="5" class="access-node" />
                        <path d="M180 32 320 226 48 238 242 54Z" class="access-mesh" />
                    </svg>
                    <span class="access-core"><Icon name="id-card" :size="56" /></span>
                    <span class="access-angle mono">036°</span>
                </div>

                <div class="access-visual-foot">
                    <div>
                        <strong>通行身份</strong>
                        <p>认领、维护与管理工作台共用同一会话。</p>
                    </div>
                    <ul class="access-perms">
                        <li v-for="permission in PERMISSIONS" :key="permission.label">
                            <Icon :name="permission.icon" :size="16" />
                            <span>{{ permission.label }}</span>
                        </li>
                    </ul>
                </div>
            </aside>

            <section class="access-panel" aria-labelledby="access-title">
                <div class="access-panel-head">
                    <span class="eyebrow">{{ signedIn ? 'ACCOUNT / 账号状态' : 'SIGN IN / 账号验证' }}</span>
                    <h1 id="access-title">{{ signedIn ? '账号概览' : '账号登录' }}</h1>
                </div>

                <form v-if="!signedIn" class="access-form" @submit.prevent="login">
                    <label class="access-label" for="login-username">账号</label>
                    <div class="access-field">
                        <span class="access-field-icon" aria-hidden="true"><Icon name="user" :size="20" /></span>
                        <input id="login-username" required autocomplete="username" placeholder="输入账号" v-model.trim="username" />
                    </div>

                    <label class="access-label" for="login-password">密码</label>
                    <div class="access-field">
                        <span class="access-field-icon" aria-hidden="true"><Icon name="locked" :size="20" /></span>
                        <input id="login-password" required type="password" autocomplete="current-password" placeholder="输入密码" v-model="password" />
                    </div>

                    <ActionButton class="access-submit" type="submit" :text="busy ? '登录中…' : '登录'" variant="signal" icon="→" :disabled="busy" />
                    <p class="access-switch">还没有账号？<RouterLink :to="registerTo">注册账号</RouterLink></p>
                </form>

                <div v-else class="access-signed">
                    <div class="access-user">
                        <ScholarAvatar :name="displayName" size="md" />
                        <div>
                            <span class="eyebrow">SIGNED IN</span>
                            <strong>{{ displayName }}</strong>
                        </div>
                        <span class="access-user-mark" aria-hidden="true"><Icon name="check" :size="16" /></span>
                    </div>

                    <div class="access-links">
                        <RouterLink v-for="entry in workEntries" :key="entry.to" :to="entry.to" class="access-tile">
                            <span class="access-tile-icon" aria-hidden="true"><Icon :name="entry.icon" :size="24" /></span>
                            <span class="access-tile-text">
                                <strong>{{ entry.label }}</strong>
                                <small>{{ entry.hint }}</small>
                            </span>
                            <Icon name="forward" :size="20" />
                        </RouterLink>
                    </div>

                    <ActionButton text="退出登录" icon="←" :disabled="busy" @click="logout" />
                </div>

                <p v-if="message" class="access-feedback" :class="{ 'is-error': failed, 'access-feedback-outside': signedIn }" role="status">
                    <Icon :name="failed ? 'failure' : 'success'" :size="16" />
                    <span>{{ message }}</span>
                </p>
                <div v-if="!signedIn" class="access-meta">
                    <span><Icon name="locked" :size="16" /> 令牌仅在当前会话内存保管</span>
                    <span><Icon name="info" :size="16" /> 不保存明文密码</span>
                </div>
            </section>
        </div>
    </div>
</template>

<style scoped src="../styles/access.css"></style>