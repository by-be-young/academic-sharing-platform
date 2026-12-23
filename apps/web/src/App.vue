<script setup lang="ts">
/**
 * 应用根壳层：挂载进度条、统一分区顶栏、页面裁剪过渡、快捷键说明面板与页脚。
 */
import { onMounted, onUnmounted } from 'vue'
import { RouterView, useRouter } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import PreviewBoundary from '@/components/PreviewBoundary.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'
import ShortcutsModal from '@/components/ShortcutsModal.vue'
import { mountGlobalShortcuts } from '@/composables/useShortcuts'

const router = useRouter()
let teardownShortcuts: (() => void) | null = null

onMounted(() => {
    teardownShortcuts = mountGlobalShortcuts(router)
})

onUnmounted(() => {
    teardownShortcuts?.()
})
</script>

<template>
    <!-- 载入信号条：进入页面时强调色自左向右扫过 -->
    <div class="boot" aria-hidden="true" />

    <ScrollProgress />

    <AppHeader />

    <main id="main-content" tabindex="-1">
        <PreviewBoundary>
            <RouterView v-slot="{ Component, route: currentRoute }">
                <Transition name="page-fade" mode="out-in">
                    <component :is="Component" :key="currentRoute.path" />
                </Transition>
            </RouterView>
        </PreviewBoundary>
    </main>

    <AppFooter />

    <ShortcutsModal />
</template>
