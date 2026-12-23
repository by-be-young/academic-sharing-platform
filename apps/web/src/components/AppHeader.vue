<script setup lang="ts">
/**
 * 全站统一顶栏与分区导航：
 * 桌面端提供「门户 / 学者 / 管理」一级分区切换与当前分区的二级页签；
 * 窄屏端提供底部分区栏与可键盘关闭的抽屉菜单；移除 C2-08/C2-09 前的全局假数据横幅。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import logoUrl from '@/assets/brand/logo.png'
import ActionButton from '@/components/ActionButton.vue'
import { useShortcutOverlay } from '@/composables/useShortcuts'
import { useTheme } from '@/composables/useTheme'
import { NAV_SECTIONS, isNavEntryActive, resolveSectionKey } from '@/data/navigation'

const route = useRoute()
const { theme, toggleTheme } = useTheme()
const { toggleHelp, setDrawerOpen } = useShortcutOverlay()

const menuOpen = ref(false)
const menuButton = ref<HTMLButtonElement | null>(null)

const activeSectionKey = computed(() => resolveSectionKey(route.path))
const activeSection = computed(
    () => NAV_SECTIONS.find((section) => section.key === activeSectionKey.value) ?? NAV_SECTIONS[0],
)

function closeMenu(): void {
    if (!menuOpen.value) return
    menuOpen.value = false
    setDrawerOpen(false)
    menuButton.value?.focus()
}

function toggleMenu(): void {
    menuOpen.value = !menuOpen.value
    setDrawerOpen(menuOpen.value)
}

watch(
    () => route.fullPath,
    () => {
        menuOpen.value = false
        setDrawerOpen(false)
    },
)
</script>

<template>
    <a class="skip-link" href="#main-content">跳转到主要内容</a>
    <header class="site-header" @keydown.esc="closeMenu">
        <div class="wrap header-inner">
            <RouterLink class="brand" to="/" aria-label="格物志 SCHOLARIS 首页">
                <img :src="logoUrl" alt="" width="36" height="36" />
                <span><strong>格物志</strong><small>SCHOLARIS</small></span>
            </RouterLink>

            <nav class="section-switcher" aria-label="一级分区导航">
                <RouterLink
                    v-for="section in NAV_SECTIONS"
                    :key="section.key"
                    :to="section.defaultTo"
                    class="section-pill"
                    :class="{ 'is-active': activeSectionKey === section.key }"
                    :aria-current="activeSectionKey === section.key ? 'true' : undefined"
                >
                    <small class="mono">{{ section.shortcut }}</small>
                    <span>{{ section.label }}</span>
                </RouterLink>
            </nav>

            <nav
                id="primary-navigation"
                class="primary-nav"
                :class="{ 'is-open': menuOpen }"
                aria-label="主导航"
            >
                <RouterLink
                    v-for="item in activeSection.items"
                    :key="item.to"
                    :to="item.to"
                    :class="{ 'is-active': isNavEntryActive(item.to, route.path) }"
                    :aria-current="isNavEntryActive(item.to, route.path) ? 'page' : undefined"
                >
                    <small>{{ item.en }}</small>
                    <span>{{ item.label }}</span>
                </RouterLink>
            </nav>

            <div class="header-tools">
                <ActionButton class="header-login" text="登录" to="/login" size="xs" :rail="false" />
                <button
                    class="icon-button help-button mono"
                    type="button"
                    aria-label="快捷键与手势说明（按 ? 键）"
                    title="快捷键说明 (?)"
                    @click="toggleHelp"
                >
                    ?
                </button>
                <button
                    class="icon-button theme-button"
                    type="button"
                    :aria-label="theme === 'light' ? '切换暗色模式' : '切换亮色模式'"
                    title="切换明暗主题 (T)"
                    @click="toggleTheme"
                >
                    {{ theme === 'light' ? '◐' : '◑' }}
                </button>
                <button
                    ref="menuButton"
                    class="icon-button menu-button"
                    type="button"
                    aria-controls="primary-navigation"
                    :aria-expanded="menuOpen"
                    :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'"
                    @click="toggleMenu"
                >
                    {{ menuOpen ? '×' : '☰' }}
                </button>
            </div>
        </div>
    </header>

    <nav class="mobile-section-bar" aria-label="移动端分区切换">
        <RouterLink
            v-for="section in NAV_SECTIONS"
            :key="section.key"
            :to="section.defaultTo"
            class="mobile-section-item"
            :class="{ 'is-active': activeSectionKey === section.key }"
        >
            <small class="mono">{{ section.en }}</small>
            <span>{{ section.label }}</span>
        </RouterLink>
    </nav>
</template>
