<script setup lang="ts">
import Icon from './Icon.vue'
import type { IconName } from './icons'

/**
 * 工作台公共面板：图标页头、身份徽标、消息条、忙碌提示与底部分页。
 * 写入期间继续用 fieldset disabled 锁定表单；消息区同时承担成功与失败反馈，
 * 所有既有文案与分页事件保持不变。
 */
withDefaults(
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
    }>(),
    {
        admin: false,
        page: undefined,
        total: undefined,
        icon: undefined,
        code: undefined,
    },
)

defineEmits<{ load: [page: number] }>()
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
                <h1 class="wb-head-title">{{ title }}</h1>
            </div>
            <div class="wb-head-chips">
                <span class="wb-chip" :class="admin ? 'is-admin' : 'is-applicant'">
                    <Icon :name="admin ? 'locked' : 'claim'" :size="15" aria-hidden="true" />
                    {{ admin ? '管理模块' : '申请人' }}
                </span>
            </div>
        </header>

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

            <footer v-if="page" class="work-pager wb-pager">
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
    </div>
</template>