<script setup lang="ts">
import { watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'
import PreviewBoundary from '@/components/PreviewBoundary.vue'
import { releaseScroll } from '@/router'

// 仅跨页面移动焦点，筛选和分页更新保留控件焦点。
const route = useRoute()
watch(() => route.path, () => document.getElementById('main-content')?.focus({ preventScroll: true }), { flush: 'post' })
</script>

<template>
    <ScrollProgress />

    <AppHeader />

    <main id="main-content" tabindex="-1">
        <RouterView v-slot="{ Component, route: current }">
            <!-- 键包含路由名与路径参数：跨页面与详情换记录都会出场入场，同页筛选分页不重挂载 -->
            <Transition name="page" mode="out-in" @after-leave="releaseScroll">
                <div :key="`${String(current.name)}:${String(current.params.id ?? '')}`" class="page-body">
                    <PreviewBoundary><component :is="Component" /></PreviewBoundary>
                </div>
            </Transition>
        </RouterView>
    </main>

    <AppFooter />
</template>
