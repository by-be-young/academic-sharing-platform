<script setup lang="ts">
/**
 * 账号入口：左侧身份通行证图形、右侧登录表单。
 * 复用网关会话与 useTask 的错误/忙碌反馈；登录后收为身份卡与两个工作入口，不再保留裸按钮列表。
 */
import { computed, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import { request, session } from '@/api/client'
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
    if (!value.startsWith('/') || value.startsWith('//') || value.startsWith('/login')) return ''
    return value
})

const displayName = computed(() => username.value.trim() || '已登录账号')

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

function login(): void {
    run(async () => {
        try {
            const tokens = await request<{ accessToken: string; csrfToken: string }>('/api/v1/auth/login',
                { method: 'POST', body: { username: username.value, password: password.value }, retried: true })
            session.set(tokens.accessToken, tokens.csrfToken)
            signedIn.value = true
            message.value = '登录成功'
            if (redirect.value) await router.replace(redirect.value)
        } finally {
            password.value = ''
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
                    <span class="eyebrow">SIGN IN / 账号验证</span>
                    <h1 id="access-title">账号登录</h1>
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

                    <ActionButton class="access-submit" type="submit" text="登录" variant="signal" icon="→" />
                    <p v-if="message" class="access-feedback" :class="{ 'is-error': failed }" role="status">
                        <Icon :name="failed ? 'failure' : 'success'" :size="16" />
                        <span>{{ message }}</span>
                    </p>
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

                <p v-if="message" class="access-feedback access-feedback-outside" :class="{ 'is-error': failed }" role="status">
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

<style scoped>
.access {
    padding-top: clamp(var(--asp-space-3), 3vw, var(--asp-space-5));
    padding-bottom: var(--asp-space-6);
    min-height: 640px;
}

.access-top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--asp-space-2);
    padding-bottom: var(--asp-space-2);
    border-bottom: 1px solid var(--asp-line);
    color: var(--asp-coast);
}

.access-slashes {
    color: var(--asp-signal);
    letter-spacing: -0.08em;
    font-weight: 900;
}

.access-top-code {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
    white-space: nowrap;
}

.access-grid {
    display: grid;
    grid-template-columns: minmax(0, 1.05fr) minmax(420px, 0.95fr);
    align-items: stretch;
    border: 1px solid var(--asp-line-strong);
    border-top: 0;
    background: var(--asp-panel);
    animation: access-rise var(--asp-dur-slow) var(--asp-ease) both;
}

.access-visual {
    position: relative;
    display: flex;
    flex-direction: column;
    gap: var(--asp-space-3);
    min-height: 560px;
    padding: clamp(var(--asp-space-3), 3vw, var(--asp-space-5));
    overflow: hidden;
    background-color: var(--asp-archive);
    color: var(--asp-archive-ink);
    border: 0;
    border-radius: 0;
}

.access-visual::before {
    content: '';
    position: absolute;
    inset: 0;
    background-image: var(--asp-dots);
    opacity: 0.55;
    pointer-events: none;
}

.access-visual-head,
.access-visual-foot {
    position: relative;
    z-index: 1;
}

.access-visual-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--asp-space-2);
}

.access-visual-head .eyebrow {
    color: var(--asp-signal);
}

.access-pass-no {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-archive-muted);
}

.access-orbit {
    position: relative;
    z-index: 1;
    align-self: center;
    display: grid;
    place-items: center;
    width: min(100%, 420px);
    aspect-ratio: 1;
    margin-block: auto;
}

.access-orbit svg {
    grid-area: 1 / 1;
    width: 100%;
    height: 100%;
    overflow: visible;
}

.access-ring {
    fill: none;
    stroke: var(--asp-archive-muted);
    stroke-width: 1;
    opacity: 0.42;
}

.access-ring.is-dashed {
    stroke-dasharray: 3 7;
    opacity: 0.55;
    animation: access-turn var(--asp-dur-ambient) linear infinite;
    transform-origin: 180px 180px;
}

.access-ring.is-strong {
    stroke: var(--asp-signal);
    stroke-width: 1.5;
    opacity: 0.85;
}

.access-tick {
    stroke: var(--asp-archive-muted);
    stroke-width: 1;
    opacity: 0.6;
}

.access-node {
    fill: var(--asp-archive);
    stroke: var(--asp-archive-ink);
    stroke-width: 1.5;
}

.access-node.is-signal {
    fill: var(--asp-signal);
    stroke: var(--asp-signal);
}

.access-mesh {
    fill: none;
    stroke: var(--asp-archive-muted);
    stroke-width: 0.8;
    opacity: 0.35;
    stroke-dasharray: 2 6;
}

.access-core {
    grid-area: 1 / 1;
    display: grid;
    place-items: center;
    width: 112px;
    height: 112px;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    clip-path: polygon(18% 0, 100% 0, 100% 82%, 82% 100%, 0 100%, 0 18%);
    animation: access-core 420ms var(--asp-ease-reveal) both;
}

.access-angle {
    position: absolute;
    right: 3%;
    bottom: 9%;
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-archive-muted);
}

.access-visual-foot {
    display: grid;
    grid-template-columns: minmax(0, 1fr) auto;
    align-items: end;
    gap: var(--asp-space-3);
    padding-top: var(--asp-space-3);
    border-top: 1px solid var(--asp-archive-line);
}

.access-visual-foot strong {
    display: block;
    font-size: var(--asp-fs-h3);
    font-weight: 800;
}

.access-visual-foot p {
    margin: 4px 0 0;
    max-width: 24em;
    font-size: var(--asp-fs-meta);
    line-height: 1.7;
    color: var(--asp-archive-muted);
}

.access-perms {
    display: grid;
    grid-template-columns: repeat(2, auto);
    gap: 6px 14px;
    margin: 0;
    padding: 0;
    list-style: none;
    font-size: var(--asp-fs-meta);
}

.access-perms li {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    white-space: nowrap;
}

.access-perms :deep(.icon) {
    color: var(--asp-signal);
}

.access-panel {
    display: flex;
    flex-direction: column;
    justify-content: center;
    gap: var(--asp-space-3);
    min-width: 0;
    padding: clamp(var(--asp-space-4), 5vw, 72px);
    background: var(--asp-panel);
}

.access-panel-head .eyebrow {
    color: var(--asp-ink-muted);
}

.access-panel-head h1 {
    margin: 8px 0 0;
    font-size: clamp(32px, 3vw, 44px);
    line-height: 1.2;
}

.access-form {
    display: grid;
    gap: 8px;
    margin-top: var(--asp-space-1);
}

.access-label {
    margin-top: 12px;
    font-size: var(--asp-fs-meta);
    font-weight: 600;
    letter-spacing: 0.04em;
    color: var(--asp-ink-muted);
}

.access-field {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr);
    align-items: center;
    gap: 4px;
    min-height: 54px;
    padding-inline: 14px 8px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-input);
    transition: border-color var(--asp-dur-fast) var(--asp-ease), box-shadow var(--asp-dur-fast) var(--asp-ease);
}

.access-field:focus-within {
    border-color: var(--asp-line-strong);
    box-shadow: inset 0 0 0 1px var(--asp-line-strong);
}

.access-field-icon {
    display: grid;
    place-items: center;
    color: var(--asp-ink-muted);
}

.access-field input {
    min-height: 48px;
    padding: 0 8px;
    border: 0;
    background: transparent;
    border-radius: 0;
    outline: none;
}

.access-field input:focus-visible {
    outline: none;
}

.access-submit {
    margin-top: var(--asp-space-2);
    justify-self: start;
}

.access-feedback {
    display: inline-flex;
    align-items: center;
    gap: 8px;
    margin: 8px 0 0;
    padding: 8px 12px;
    border: 1px solid var(--asp-line);
    background: var(--asp-sunken);
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink);
}

.access-feedback.is-error {
    border-color: var(--asp-danger);
    background: var(--asp-danger-weak);
}

.access-feedback-outside {
    margin-top: 0;
}

.access-meta {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 18px;
    margin-top: var(--asp-space-2);
    padding-top: var(--asp-space-2);
    border-top: 1px solid var(--asp-line);
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.access-meta span,
.access-signed .access-feedback {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.access-signed {
    display: grid;
    gap: var(--asp-space-2);
    margin-top: var(--asp-space-1);
}

.access-user {
    display: flex;
    align-items: center;
    gap: 12px;
    padding: 14px;
    background: var(--asp-sunken);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-md);
}

.access-user strong {
    display: block;
    font-size: var(--asp-fs-h3);
    line-height: 1.4;
}

.access-user-mark {
    display: grid;
    place-items: center;
    width: 30px;
    height: 30px;
    margin-left: auto;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    border-radius: var(--asp-radius-circle);
}

.access-links {
    display: grid;
    gap: 8px;
}

.access-tile {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto;
    align-items: center;
    gap: 12px;
    padding: 14px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-md);
    transition: border-color var(--asp-dur-fast) var(--asp-ease), transform var(--asp-dur-fast) var(--asp-ease);
}

.access-tile:hover {
    border-color: var(--asp-line-strong);
    transform: translateX(4px);
}

.access-tile-icon {
    display: grid;
    place-items: center;
    width: 44px;
    height: 44px;
    background: var(--asp-ink);
    color: var(--asp-panel);
    border-radius: var(--asp-radius-sm);
}

.access-tile-text strong,
.access-tile-text small {
    display: block;
}

.access-tile-text small {
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-meta);
}

@keyframes access-rise {
    from { opacity: 0; transform: translateY(10px); }
    to { opacity: 1; transform: translateY(0); }
}

@keyframes access-core {
    from { opacity: 0; transform: scale(0.9) rotate(-4deg); }
    to { opacity: 1; transform: scale(1) rotate(0); }
}

@keyframes access-turn {
    to { transform: rotate(360deg); }
}

@media (prefers-reduced-motion: reduce) {
    .access-grid,
    .access-core,
    .access-ring.is-dashed {
        animation: none;
    }
}

@media (max-width: 960px) {
    .access-grid {
        grid-template-columns: minmax(0, 1fr);
    }
    .access-visual {
        min-height: 0;
    }
    .access-orbit {
        width: min(100%, 300px);
        margin-block: var(--asp-space-2);
    }
    .access-panel {
        padding: var(--asp-space-4);
    }
}

@media (max-width: 640px) {
    .access-top-code {
        display: none;
    }
    .access-visual {
        padding: var(--asp-space-3);
    }
    .access-orbit {
        width: min(100%, 230px);
    }
    .access-core {
        width: 84px;
        height: 84px;
    }
    .access-visual-foot {
        grid-template-columns: minmax(0, 1fr);
        gap: var(--asp-space-2);
    }
    .access-panel {
        padding: var(--asp-space-3);
    }
    .access-submit {
        justify-self: stretch;
    }
}
</style>