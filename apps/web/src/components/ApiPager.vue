<script setup lang="ts">
defineProps<{ previous: boolean; next: boolean; label: string }>()
defineEmits<{ previous: []; next: [] }>()
</script>
<template>
    <nav v-if="previous || next" class="archive-api-pager" aria-label="结果分页">
        <button type="button" :disabled="!previous" @click="$emit('previous')">上一页</button>
        <span class="mono">{{ label }}</span>
        <button type="button" :disabled="!next" @click="$emit('next')">下一页</button>
    </nav>
</template>
