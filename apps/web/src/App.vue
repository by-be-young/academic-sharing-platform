<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'
import PreviewBoundary from '@/components/PreviewBoundary.vue'
</script>

<template>
    <!-- 载入信号条：进入页面时强调色自左向右扫过 -->
    <div class="boot" aria-hidden="true" />

    <ScrollProgress />

    <AppHeader v-if="!immersive" />

    <main id="main-content" tabindex="-1">
        <PreviewBoundary><RouterView /></PreviewBoundary>
    </main>

    <AppFooter v-if="!immersive" />
</template>
