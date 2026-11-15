<script setup lang="ts">
/** 业务页共用标题：面包屑、档案编号和页面说明。 */
defineProps<{ code: string; en: string; title: string; description?: string }>()
</script>
<template>
    <div class="page-heading">
        <div class="eyebrow">
            <span>// {{ en }}</span
            ><span class="mono">{{ code }}</span>
        </div>
        <div class="heading-line">
            <h1>{{ title }}</h1>
            <slot />
        </div>
        <p v-if="description">{{ description }}</p>
    </div>
</template>
