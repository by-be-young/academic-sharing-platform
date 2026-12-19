<script setup lang="ts">
import { ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { useTheme } from '@/composables/useTheme'
import ActionButton from '@/components/ActionButton.vue'
import logoUrl from '@/assets/brand/logo.png'
const route = useRoute()
const { theme, toggleTheme } = useTheme()
const menuOpen = ref(false)
const menuButton = ref<HTMLButtonElement | null>(null)
function closeMenu(): void {
    if (!menuOpen.value) return
    menuOpen.value = false
    menuButton.value?.focus()
}
const navigation = [
    { to: '/', label: '总览', en: 'INDEX' },
    { to: '/search', label: '成果档案', en: 'ARCHIVE' },
    { to: '/scholars', label: '学者门户', en: 'SCHOLARS' },
    { to: '/stats', label: '统计分析', en: 'BRIEFING' },
    { to: '/claim', label: '门户认领', en: 'CLAIM' },
    { to: '/admin/collection', label: '管理工作台', en: 'WORKSPACE' },
]
function active(to: string): boolean {
    return to === '/'
        ? route.path === '/'
        : to.startsWith('/admin')
          ? route.path.startsWith('/admin')
          : route.path.startsWith(to)
}
watch(
    () => route.fullPath,
    () => {
        menuOpen.value = false
    },
)
</script>
<template>
    <a class="skip-link" href="#main-content">跳转到主要内容</a>
    <header class="site-header" @keydown.esc="closeMenu">
        <div class="wrap header-inner">
            <RouterLink class="brand" to="/" aria-label="格物志 SCHOLARIS 首页"
                ><img :src="logoUrl" alt="" width="36" height="36" /><span
                    ><strong>格物志</strong
                    ><small>SCHOLARIS</small></span
                ></RouterLink
            >
            <nav
                id="primary-navigation"
                class="primary-nav"
                :class="{ 'is-open': menuOpen }"
                aria-label="主导航"
            >
                <RouterLink
                    v-for="item in navigation"
                    :key="item.to"
                    :to="item.to"
                    :class="{ 'is-active': active(item.to) }"
                    :aria-current="active(item.to) ? 'page' : undefined"
                    ><small>{{ item.en }}</small><span>{{ item.label }}</span></RouterLink
                >
            </nav>
            <div class="header-tools"><ActionButton class="header-login" text="账号" to="/login" size="xs" :rail="false" />
                <button
                    class="icon-button theme-button"
                    type="button"
                    :aria-label="theme === 'light' ? '切换暗色模式' : '切换亮色模式'"
                    @click="toggleTheme"
                >
                    {{ theme === 'light' ? '◐' : '◑' }}</button><button
                    ref="menuButton"
                    class="icon-button menu-button"
                    type="button"
                    aria-controls="primary-navigation"
                    :aria-expanded="menuOpen"
                    :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'"
                    @click="menuOpen = !menuOpen"
                >
                    {{ menuOpen ? '×' : '☰' }}
                </button>
            </div>
        </div>
    </header>
    <div v-if="route.path.startsWith('/claim')" class="demo-banner">
        <div class="wrap">
            <span class="demo-label">SCHOLARIS</span
            ><span>认领材料会上传至服务端，提交前请核对档案与材料</span
            ><span class="mono demo-banner-end">CLAIM</span>
        </div>
    </div>
</template>
