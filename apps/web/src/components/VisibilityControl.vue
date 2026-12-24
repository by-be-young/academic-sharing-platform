<script setup lang="ts">
/**
 * 门户可见性控制：只按契约设置门户展示信息（public/restricted）与认领材料（固定 authorized_only）两类对象整体状态。
 * 不提供字段级开关；提交由父页带 Idempotency-Key 与当前版本调用服务。
 */
import { ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'

defineProps<{
    version: number | null
    busy?: boolean
    error?: string | null
    message?: string | null
}>()

const emit = defineEmits<{ submit: [portalInformation: 'public' | 'restricted'] }>()

const portalInformation = ref<'public' | 'restricted'>('public')
</script>
<template>
    <form class="visibility-control" @submit.prevent="emit('submit', portalInformation)">
        <h3>门户可见性</h3>
        <label for="portal-visibility">门户展示信息（整体）</label>
        <select id="portal-visibility" v-model="portalInformation">
            <option value="public">public · 公开可见</option>
            <option value="restricted">restricted · 仅授权范围可见</option>
        </select>
        <p class="fine-print">
            认领材料固定为 authorized_only，仅申请人及获得对象授权的审核人可访问；变更按门户版本整体生效并写入审计。
            当前版本：<span class="mono">{{ version ?? '—' }}</span>。
        </p>
        <p v-if="error" class="notice" role="alert">{{ error }}</p>
        <p v-if="message" class="notice" role="status">{{ message }}</p>
        <ActionButton text="提交可见性" size="sm" variant="signal" type="submit" :disabled="busy || version === null" />
    </form>
</template>
