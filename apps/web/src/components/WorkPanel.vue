<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import Icon from './Icon.vue'
import WorkGate from './WorkGate.vue'
import type { IconName } from './icons'

/**
 * 工作台公共面板：图标页头、身份徽标、消息条、忙碌提示与底部分页。
 * 写入期间继续用 fieldset disabled 锁定表单；访客进入鉴权模块时不渲染无效表单与空分页，
 * 改为展示对应模块的访问门禁并携带当前路径登录回跳。
 */
const props = withDefaults(
    defineProps<{
        title: string
        admin?: boolean
        message: string
        failed: boolean
        busy: boolean
        page?: number
        total?: number
        icon?: IconName
        code?: string
        guest?: boolean
        forbidden?: boolean
        forbiddenText?: string
        gateText?: string
        gateSecondaryLabel?: string
        gateSecondaryTo?: string
    }>(),
    {
        admin: false,
        page: undefined,
        total: undefined,
        icon: undefined,
        code: undefined,
        guest: false,
        forbidden: false,
        forbiddenText: undefined,
        gateText: undefined,
        gateSecondaryLabel: undefined,
        gateSecondaryTo: undefined,
    },
)

defineEmits<{ load: [page: number] }>()

const route = useRoute()
const loginTo = computed(() => ({
    name: 'login',
    query: { redirect: route?.fullPath ?? '/workbench/claims' },
}))
const gateMessage = computed(() => props.gateText
    ?? (props.admin
        ? '这是管理模块，登录并获得对应权限后可查看数据与执行操作。'
        : '登录工作台账号后可查看个人申请与处理进度。'))
const forbiddenMessage = computed(() => props.forbiddenText
    ?? '当前账号没有该模块的操作权限。如需使用，请联系管理员授予对应权限。')
</script>

<template>
    <div class="workspace wrap work-panel wb-page">
        <header class="wb-head">
            <span class="wb-head-glyph" aria-hidden="true">
                <Icon :name="icon ?? (admin ? 'grid' : 'claim')" :size="22" />
            </span>
            <div class="wb-head-text">
                <p class="wb-head-kicker">
                    <span class="mono">{{ code ?? (admin ? 'ADMIN' : 'CLAIM') }}</span>
                    <span aria-hidden="true">/</span>
                    <span>格物志工作台</span>
                </p>
                <h1 class="wb-head-title">{{ title }}<slot v-if="!guest && !forbidden" name="method" /></h1>
            </div>
            <div class="wb-head-chips">
                <span class="wb-chip" :class="admin ? 'is-admin' : 'is-applicant'">
                    <Icon :name="admin ? 'locked' : 'claim'" :size="15" aria-hidden="true" />
                    {{ admin ? '管理模块' : '申请人' }}
                </span>
            </div>
        </header>

        <WorkGate
            v-if="guest"
            :icon="icon ?? (admin ? 'locked' : 'claim')"
            kicker="ACCOUNT REQUIRED / 登录后访问"
            :title="`登录后使用「${title}」`"
            :message="gateMessage"
            primary-label="账号登录"
            :primary-to="loginTo"
            :secondary-label="gateSecondaryLabel ?? '浏览公开成果'"
            :secondary-to="gateSecondaryTo ?? '/archive/outputs'"
        />

        <WorkGate
            v-else-if="forbidden"
            tone="guide"
            icon="locked"
            kicker="PERMISSION REQUIRED / 权限不足"
            :title="`当前账号无权访问「${title}」`"
            :message="forbiddenMessage"
            primary-icon="back"
            primary-label="返回工作台"
            :primary-to="{ name: 'claim-status' }"
            secondary-label="浏览公开成果"
            secondary-to="/archive/outputs"
        />

        <template v-else>
            <div v-if="$slots.toolbar" class="wb-toolbar">
                <slot name="toolbar" />
            </div>

            <p
                v-if="message"
                class="wb-msg"
                :class="failed ? 'is-error' : 'is-ok'"
                :role="failed ? 'alert' : 'status'"
            >
                <Icon :name="failed ? 'warning' : 'success'" :size="18" aria-hidden="true" />
                <span>{{ message }}</span>
            </p>

            <p v-if="busy" class="wb-busy" role="status" aria-live="polite">
                <Icon name="refresh" :size="16" class="wb-spin" aria-hidden="true" />
                <span>正在处理…</span>
            </p>

            <fieldset class="wb-body" :disabled="busy" :aria-busy="busy">
                <slot />

                <footer v-if="page && (total ?? 0) > 0" class="work-pager wb-pager">
                    <span class="wb-pager-info">
                        <Icon name="file" :size="15" aria-hidden="true" />
                        第 <strong class="mono">{{ page }}</strong> 页 · 共
                        <strong class="mono">{{ total ?? 0 }}</strong> 条
                    </span>
                    <div class="wb-pager-actions">
                        <button type="button" class="wb-pager-btn" :disabled="busy" @click="$emit('load', page)">
                            <Icon name="refresh" :size="15" aria-hidden="true" />
                            <span>刷新</span>
                        </button>
                        <button
                            type="button"
                            class="wb-pager-btn"
                            :disabled="page === 1 || busy"
                            @click="$emit('load', page - 1)"
                        >
                            <Icon name="back" :size="15" aria-hidden="true" />
                            <span>上一页</span>
                        </button>
                        <button
                            type="button"
                            class="wb-pager-btn"
                            :disabled="page * 20 >= (total ?? 0) || busy"
                            @click="$emit('load', page + 1)"
                        >
                            <span>下一页</span>
                            <Icon name="forward" :size="15" aria-hidden="true" />
                        </button>
                    </div>
                </footer>
            </fieldset>
        </template>
    </div>
</template>