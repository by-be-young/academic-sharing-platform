<script setup lang="ts">
/** 区块标题：超大编号 ｜ 细竖线 ｜ 中文标题 ｜ 英文小标签 ｜ 长引导线 ｜ 右侧插槽（通常放行动按钮） */
defineProps<{
    no: string
    title: string
    en?: string
}>()
</script>

<template>
    <div class="sec-head">
        <span class="sec-no num">{{ no }}</span>
        <span class="sec-divider" aria-hidden="true" />
        <span class="sec-title">{{ title }}</span>
        <span v-if="en" class="sec-en">{{ en }}</span>
        <span class="sec-rule" aria-hidden="true" />
        <slot />
    </div>
</template>
