<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
/** 本地原型状态预览：uiState 仅影响显示，不代表真实服务或权限响应。 */
const route = useRoute()
const router = useRouter()
const state = computed(() =>
    !route.meta.api && typeof route.query.uiState === 'string' &&
    ['loading', 'error', 'forbidden', 'empty'].includes(route.query.uiState)
        ? route.query.uiState
        : '',
)
function retry(): void {
    const query = { ...route.query }
    delete query.uiState
    router.replace({ query })
}
</script>
<template>
    <div v-if="state" class="workspace wrap">
        <PageHeading code="STATE PREVIEW" en="ARCHIVE STATE" :title="String(route.meta.title ?? '档案')" />
        <div
            class="empty-state"
            :role="state === 'error' ? 'alert' : 'status'"
            :aria-busy="state === 'loading'"
        >
            <span v-if="state === 'loading'" class="loading-track" aria-hidden="true"><i /></span>
            <span v-else class="empty-symbol" aria-hidden="true">{{
                state === 'error' ? '!' : state === 'forbidden' ? '⊘' : '∅'
            }}</span>
            <h2>
                {{
                    state === 'loading'
                        ? '正在加载档案'
                        : state === 'error'
                          ? '暂时无法加载'
                          : state === 'forbidden'
                            ? '当前账号没有访问权限'
                            : '这里还没有内容'
                }}
            </h2>
            <p>
                {{
                    state === 'loading'
                        ? '请稍候，正在整理所需信息。'
                        : state === 'error'
                          ? '暂时无法获取信息，请稍后重试。你的检索条件会保留。'
                          : state === 'forbidden'
                            ? '请使用具有对应权限的账号，或联系管理员。'
                            : '你可以调整条件，或稍后再来。'
                }}
            </p>
            <ActionButton
                v-if="state !== 'forbidden'"
                :text="state === 'error' ? '重试' : '返回正常预览'"
                size="sm"
                @click="retry"
            />
            <ActionButton v-else text="返回首页" to="/" size="sm" />
        </div>
    </div>
    <slot v-else />
</template>
