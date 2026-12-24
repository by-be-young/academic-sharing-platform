<script setup lang="ts">
import { watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'
import PreviewBoundary from '@/components/PreviewBoundary.vue'

// 仅跨页面移动焦点，筛选和分页更新保留控件焦点。
const route = useRoute()
watch(() => route.path, () => document.getElementById('main-content')?.focus({ preventScroll: true }), { flush: 'post' })
</script>

<template>
    <ScrollProgress />

    <AppHeader />

    <main id="main-content" tabindex="-1">
        <div :key="route.name" class="page-body">
            <PreviewBoundary><RouterView /></PreviewBoundary>
        </div>
    </main>

    <AppFooter />
</template>
