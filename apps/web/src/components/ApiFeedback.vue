<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import type { GatewayError } from '@/api/gateway'

const props = defineProps<{
    loading?: boolean; error?: GatewayError; missingTitle?: string; compact?: boolean; retryLabel?: string
}>()
defineEmits<{ retry: [] }>()
const route = useRoute()
const title = computed(() => {
    const error = props.error
    if (!error) return '正在加载'
    if (error.status === 401) return '请登录后继续'
    if (error.status === 403) return '当前账号没有访问权限'
    if (error.status === 404) return props.missingTitle ?? '这项服务暂时不可用'
    if (error.code === 40906) return '相同请求仍在处理'
    if (error.status === 409) return '记录已变更，请重新读取'
    if (error.status === 400) return '请求条件无效，请检查后重试'
    if (error.status === 429) return '请求较多，请稍后重试'
    return '暂时无法加载'
})
const loginTarget = computed(() => '/login?returnTo=' + encodeURIComponent(route.fullPath))
const canRetry = computed(() => props.error && ![401, 403].includes(props.error.status))
const actionTitle = computed(() => props.retryLabel ?? (props.error?.status === 409 ? '重新读取' : '重试'))
</script>

<template>
    <div v-if="loading || error" :class="compact ? 'notice' : 'empty-state'"
        :role="error ? 'alert' : 'status'" :aria-busy="loading || undefined">
        <span v-if="loading" class="loading-track" aria-hidden="true"><i /></span>
        <strong v-if="compact">{{ title }}</strong><h2 v-else>{{ title }}</h2>
        <ul v-if="error?.status === 400 && error.details.length">
            <li v-for="detail in error.details" :key="detail.field + detail.reason">{{ detail.field }} · {{ detail.reason }}</li>
        </ul>
        <p v-if="error?.traceId" class="fine-print">追踪 ID <code>{{ error.traceId }}</code></p>
        <ActionButton v-if="error?.status === 401 && route.path !== '/login'" text="登录" :to="loginTarget" size="sm" />
        <ActionButton v-else-if="canRetry" :text="actionTitle" size="sm" @click="$emit('retry')" />
    </div>
</template>
