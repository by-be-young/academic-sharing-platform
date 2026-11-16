<script setup lang="ts">
import { computed } from 'vue'
import { RouterView, useRoute } from 'vue-router'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import ScrollProgress from '@/components/ScrollProgress.vue'

const route = useRoute()

/**
 * 是否使用页面自带顶栏（v2.0 §7.6）。
 *
 * 背景：`AppHeader` 仍是 v1.0 横向导航，而检索页等新页面需要 v2.0 的 64px 工具栏
 * （`//` 面包屑 + 胶囊搜索 + 状态数字）。路由 meta.immersive 为真时隐藏全局顶栏，
 * 由页面内部渲染 `TopBarV2`，避免同一屏出现两条顶栏。
 *
 * TODO(顶栏统一)：`AppHeader` 按 v2.0 改造完成后，删除 meta.immersive 与本分支逻辑。
 */
const immersive = computed(() => route.meta.immersive === true)
</script>

<template>
    <!-- 载入信号条：进入页面时强调色自左向右扫过 -->
    <div class="boot" aria-hidden="true" />

    <ScrollProgress />

    <AppHeader v-if="!immersive" />

    <main>
        <RouterView />
    </main>

    <AppFooter v-if="!immersive" />
</template>
