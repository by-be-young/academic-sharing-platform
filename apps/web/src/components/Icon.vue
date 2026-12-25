<script setup lang="ts">
import { computed } from 'vue'

import { ICONS, type IconName } from './icons'

/**
 * 自绘线性图标（AST-07）。
 * 装饰性图标默认 aria-hidden；传入 label 时作为有名字的图形暴露给辅助技术。
 * 颜色取 currentColor，描边粗细默认跟随 --asp-icon-stroke。
 */
const props = withDefaults(
    defineProps<{
        name: IconName
        /** 尺寸阶梯 16 / 20 / 24 / 32，也可直接传像素值 */
        size?: 16 | 20 | 24 | 32 | number
        /** 无障碍名称；不传则视为装饰图形 */
        label?: string
        /** 覆盖描边粗细 */
        stroke?: number
    }>(),
    { size: 20, label: undefined, stroke: undefined },
)

const paths = computed<readonly string[]>(() => ICONS[props.name])
const strokeStyle = computed(() => (props.stroke === undefined ? undefined : { strokeWidth: props.stroke }))
</script>

<template>
    <svg
        class="icon"
        :width="size"
        :height="size"
        viewBox="0 0 24 24"
        fill="none"
        stroke="currentColor"
        stroke-linecap="round"
        stroke-linejoin="round"
        :style="strokeStyle"
        :role="label ? 'img' : undefined"
        :aria-label="label"
        :aria-hidden="label ? undefined : true"
        focusable="false"
    >
        <path v-for="(d, index) in paths" :key="index" :d="d" />
    </svg>
</template>

<style scoped>
.icon {
    display: block;
    flex-shrink: 0;
    /* 默认描边走令牌；scoped 样式里无法用属性写 var()，改在样式中声明 */
    stroke-width: var(--asp-icon-stroke);
}
</style>
