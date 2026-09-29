<script setup lang="ts">
import { useScrollProgress } from '@/composables/useScrollProgress'

const { progress } = useScrollProgress()
</script>

<template>
    <div class="progress" aria-hidden="true">
        <i :style="{ width: `${progress.toFixed(2)}%` }" />
    </div>
</template>
