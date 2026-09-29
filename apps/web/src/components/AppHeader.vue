<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import logoUrl from '@/assets/brand/logo.png'
import ActionButton from '@/components/ActionButton.vue'
import SwitchToggle from '@/components/SwitchToggle.vue'
import { useTheme } from '@/composables/useTheme'
import { navItems } from '@/data/home'
import { useScrollProgress } from '@/composables/useScrollProgress'

const route = useRoute()
const { theme, setTheme } = useTheme()
const { scrolled } = useScrollProgress()

const isLight = computed({
    get: () => theme.value === 'light',
    set: (value: boolean) => setTheme(value ? 'light' : 'dark'),
})

const isActive = (to: string): boolean => route.path === to
</script>

<template>
    <header class="topbar" :class="{ 'is-scrolled': scrolled }">
        <div class="wrap">
            <RouterLink class="brand" to="/" title="返回首页">
                <img class="brand-logo" :src="logoUrl" alt="" width="40" height="40">
                <span class="brand-text">
                    <span class="brand-cn">格物志</span>
                    <span class="brand-en">Scholaris</span>
                </span>
            </RouterLink>

            <nav class="nav" aria-label="主导航">
                <RouterLink v-for="item in navItems" :key="item.to" class="nav-item"
                    :class="{ 'is-active': isActive(item.to) }" :to="item.to">
                    <span class="nav-en">{{ item.en }}</span>
                    <span class="nav-cn">{{ item.cn }}</span>
                </RouterLink>
            </nav>

            <div class="topbar-tools">
                <!-- 亮 / 暗切换：选中（滑块居左）= 亮色主题 -->
                <SwitchToggle v-model="isLight" label-checked="亮" label-unchecked="暗" aria-label="切换亮 / 暗模式">
                    <template #icon-checked>
                        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"
                            stroke-linecap="round">
                            <circle cx="12" cy="12" r="4" />
                            <path
                                d="M12 2v2M12 20v2M2 12h2M20 12h2M4.9 4.9l1.4 1.4M17.7 17.7l1.4 1.4M19.1 4.9l-1.4 1.4M6.3 17.7l-1.4 1.4" />
                        </svg>
                    </template>
                    <template #icon-unchecked>
                        <svg viewBox="0 0 24 24" fill="currentColor">
                            <path d="M21 12.8A9 9 0 1111.2 3a7 7 0 009.8 9.8z" />
                        </svg>
                    </template>
                </SwitchToggle>

                <!-- 单个按钮、无强调 → 浅灰态 -->
                <ActionButton to="/login" size="sm" text="登录" />
            </div>
        </div>
    </header>
</template>
