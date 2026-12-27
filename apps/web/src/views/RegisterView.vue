<script setup lang="ts">
/**
 * 自助注册：左侧身份通行证图形、右侧注册表单，与登录页共用 access.css。
 * 账号 3～64 位字母、数字、下划线、点或连字符；密码至少 12 字符且 UTF-8 不超过 72 字节。
 * 注册成功即登录，新账号默认零权限，管理权限由管理员授予。
 */
import { computed, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { ApiError, request, session } from '@/api/client'
import { useTask } from '@/api/task'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import type { IconName } from '@/components/icons'

const route = useRoute()
const router = useRouter()
const username = ref(''), password = ref(''), confirm = ref('')
const signedIn = ref(Boolean(session.accessToken))
const { run, busy, failed, message } = useTask()

const USERNAME_PATTERN = /^[A-Za-z0-9_.-]{3,64}$/
const PASSWORD_MIN = 12
const PASSWORD_MAX_BYTES = 72
const encoder = new TextEncoder()

/** 只接受站内回跳，注册成功后回到原目标；不回到登录或注册页自身。 */
const redirect = computed(() => {
    const raw = route.query.redirect
    const value = Array.isArray(raw) ? raw[0] : raw
    if (typeof value !== 'string') return ''
    if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/login') || value.startsWith('/register')) return ''
    return value
})

const loginTo = computed(() => redirect.value ? { path: '/login', query: { redirect: redirect.value } } : '/login')
const displayName = computed(() => username.value.trim() || '新注册账号')

const PERMISSIONS: ReadonlyArray<{ icon: IconName; label: string }> = [
    { icon: 'claim', label: '学者认领' },
    { icon: 'id-card', label: '门户维护' },
    { icon: 'database', label: '采集管理' },
    { icon: 'locked', label: '审核权限' },
]

const WORK_ENTRIES: ReadonlyArray<{ to: string; icon: IconName; label: string; hint: string }> = [
    { to: '/workbench/claims', icon: 'claim', label: '我的申请', hint: '查看认领进度' },
    { to: '/workbench/admin/collection', icon: 'database', label: '管理工作台', hint: '采集、审核与治理' },
]

/** 前端先按契约规则提示，服务端仍会再次校验。 */
function validate(): string {
    if (!USERNAME_PATTERN.test(username.value)) return '账号需为 3～64 位字母、数字、下划线、点或连字符'
    if (password.value.length < PASSWORD_MIN) return '密码至少需要 12 个字符'
    if (encoder.encode(password.value).length > PASSWORD_MAX_BYTES) return '密码过长，请控制在 72 字节以内'
    if (password.value !== confirm.value) return '两次输入的密码不一致'
    return ''
}

function errorText(error: unknown): unknown {
    if (!(error instanceof ApiError)) return error
    if (error.status === 409) return new Error('该账号已被注册，换一个账号名或直接登录')
    if (error.status === 400) return new Error('账号或密码不符合要求，请按提示修改后重试')
    if (error.status === 429) return new Error('尝试过于频繁，请稍后再试')
    if (error.status === 403) return new Error('当前未开放自助注册')
    return error
}

function register(): void {
    run(async () => {
        const problem = validate()
        if (problem) throw new Error(problem)
        try {
            const tokens = await request<{ accessToken: string; csrfToken: string }>('/api/v1/auth/register',
                { method: 'POST', body: { username: username.value, password: password.value }, retried: true })
            password.value = ''
            confirm.value = ''
            session.set(tokens.accessToken, tokens.csrfToken)
            signedIn.value = true
            message.value = '注册成功，已自动登录'
            if (redirect.value) await router.replace(redirect.value)
        } catch (error) {
            throw errorText(error)
        }
    })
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
            <span class="access-top-code mono">SCHOLARIS · ACCESS 02</span>
        </header>

        <div class="access-grid">
            <aside class="access-visual dark-panel" aria-label="账号用途">
                <div class="access-visual-head">
                    <span class="eyebrow">IDENTITY PASS</span>
                    <span class="mono access-pass-no">NO. 0002 / 2026</span>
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
                        <strong>建立通行身份</strong>
                        <p>注册后可申请认领学者门户；管理权限由管理员按需授予。</p>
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
                    <span class="eyebrow">REGISTER / 创建账号</span>
                    <h1 id="access-title">注册账号</h1>
                </div>

                <form v-if="!signedIn" class="access-form" @submit.prevent="register">
                    <label class="access-label" for="register-username">账号</label>
                    <div class="access-field">
                        <span class="access-field-icon" aria-hidden="true"><Icon name="user" :size="20" /></span>
                        <input id="register-username" required autocomplete="username" placeholder="3～64 位字母、数字、下划线、点或连字符" v-model.trim="username" />
                    </div>

                    <label class="access-label" for="register-password">密码</label>
                    <div class="access-field">
                        <span class="access-field-icon" aria-hidden="true"><Icon name="locked" :size="20" /></span>
                        <input id="register-password" required type="password" autocomplete="new-password" placeholder="至少 12 个字符" v-model="password" />
                    </div>
                    <p class="access-hint">密码至少 12 个字符，UTF-8 编码不超过 72 字节。</p>

                    <label class="access-label" for="register-confirm">确认密码</label>
                    <div class="access-field">
                        <span class="access-field-icon" aria-hidden="true"><Icon name="locked" :size="20" /></span>
                        <input id="register-confirm" required type="password" autocomplete="new-password" placeholder="再次输入密码" v-model="confirm" />
                    </div>

                    <ActionButton class="access-submit" type="submit" :text="busy ? '注册中…' : '注册并登录'" variant="signal" icon="→" :disabled="busy" />
                    <p v-if="message" class="access-feedback" :class="{ 'is-error': failed }" role="status">
                        <Icon :name="failed ? 'failure' : 'success'" :size="16" />
                        <span>{{ message }}</span>
                    </p>
                    <p class="access-switch">已有账号？<RouterLink :to="loginTo">去登录</RouterLink></p>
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

                    <p v-if="message" class="access-feedback" :class="{ 'is-error': failed }" role="status">
                        <Icon :name="failed ? 'failure' : 'success'" :size="16" />
                        <span>{{ message }}</span>
                    </p>

                    <p class="access-note">
                        <Icon name="info" :size="16" />
                        <span>新账号默认没有管理权限，如需认领审核、采集管理、数据治理或权限配置，请联系管理员授予。</span>
                    </p>

                    <div class="access-links">
                        <RouterLink v-for="entry in WORK_ENTRIES" :key="entry.to" :to="entry.to" class="access-tile">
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

                <div v-if="!signedIn" class="access-meta">
                    <span><Icon name="locked" :size="16" /> 令牌仅在当前会话内存保管</span>
                    <span><Icon name="info" :size="16" /> 不保存明文密码</span>
                </div>
            </section>
        </div>
    </div>
</template>

<style scoped src="../styles/access.css"></style>