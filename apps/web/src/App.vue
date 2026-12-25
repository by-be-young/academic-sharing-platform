<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'
import PreviewBoundary from '@/components/PreviewBoundary.vue'
import { releaseScroll, router } from '@/router'

// 仅跨页面移动焦点，筛选和分页更新保留控件焦点。
const route = useRoute()
watch(() => route.path, () => document.getElementById('main-content')?.focus({ preventScroll: true }), { flush: 'post' })

// 首屏异步路由未挂载前先不渲染页脚，避免页脚先落在视口内再被正文推走造成布局偏移。
const ready = ref(false)
router.isReady().then(async () => {
    // 等 RouterView 完成首屏页面渲染后再挂载页脚，保证页脚首次出现就在最终位置。
    await nextTick()
    ready.value = true
})
</script>

<template>
    <ScrollProgress />

    <AppHeader />

    <main id="main-content" tabindex="-1">
        <!-- 首屏路由就绪后再挂过渡容器：避免未匹配路由先渲染空页再走一次 out-in 出场 -->
        <RouterView v-if="ready" v-slot="{ Component, route: current }">
            <!-- 键包含路由名与路径参数：跨页面与详情换记录都会出场入场，同页筛选分页不重挂载 -->
            <Transition name="page" mode="out-in" @after-leave="releaseScroll">
                <div :key="`${String(current.name)}:${String(current.params.id ?? '')}`" class="page-body">
                    <PreviewBoundary><component :is="Component" /></PreviewBoundary>
                </div>
            </Transition>
        </RouterView>
    </main>

    <AppFooter v-if="ready" />
</template>
