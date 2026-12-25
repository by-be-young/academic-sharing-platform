<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, type RouteLocationRaw } from 'vue-router'

const props = withDefaults(
    defineProps<{
        /** 按钮文字 */
        text: string
        /** 右侧圆形徽章内的符号 */
        icon?: string
        /** quiet = 浅灰（默认，无强调）｜plate = 深灰（对比项）｜signal = 暖橙（强调 / 推荐项） */
        variant?: 'quiet' | 'plate' | 'signal'
        /** md 常规｜sm 紧凑（顶栏）｜xs 小尺寸（卡片内 / 列表行内） */
        size?: 'md' | 'sm' | 'xs'
        /** 是否显示左侧「点 · 线 · 点」轨道 */
        rail?: boolean
        /** 传入则为路由跳转（渲染为 RouterLink），可传路径字符串或命名路由对象 */
        to?: RouteLocationRaw
        type?: 'button' | 'submit' | 'reset'
        disabled?: boolean
    }>(),
    {
        icon: '→',
        variant: 'quiet',
        size: 'md',
        rail: true,
        to: undefined,
        type: 'button',
        disabled: false,
    },
)

const tag = computed(() => (props.to !== undefined ? RouterLink : 'button'))

const classes = computed(() => [
    'btn',
    'btn--action',
    `btn--action--${props.variant}`,
    props.size === 'md' ? '' : `is-${props.size}`,
])
</script>

<template>
    <component :is="tag" :to="to" :type="to ? undefined : type" :disabled="to ? undefined : disabled" :class="classes">
        <span v-if="rail" class="action-rail" aria-hidden="true" />
        <span class="action-text">{{ text }}</span>
        <span class="action-icon" aria-hidden="true">{{ icon }}</span>
    </component>
</template>
