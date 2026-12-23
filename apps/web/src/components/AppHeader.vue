<script setup lang="ts">
import { ref, watch, onMounted, onUnmounted, nextTick } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { useTheme } from '@/composables/useTheme'
import ActionButton from '@/components/ActionButton.vue'
const router = useRouter()
const help = ref<HTMLDialogElement>()
function openHelp() {
    closeMenu()
    help.value?.showModal()
}
async function shortcut(event: KeyboardEvent) {
    if (event.defaultPrevented || event.isComposing || event.repeat || event.ctrlKey || event.metaKey ||
        event.altKey || help.value?.open || !(event.target instanceof HTMLElement) ||
        event.target.isContentEditable || event.target.closest('input, textarea, select, [role="textbox"], dialog')) return
    if (event.key === '?') {
        event.preventDefault()
        openHelp()
    } else if (event.key === '/') {
        event.preventDefault()
        closeMenu()
        if (!['/', '/search'].includes(route.path)) await router.push('/search')
        await nextTick()
        document.querySelector<HTMLInputElement>('#home-query, #archive-query')?.focus()
    } else if (event.key === 'Escape') closeMenu()
}
onMounted(() => window.addEventListener('keydown', shortcut))
onUnmounted(() => window.removeEventListener('keydown', shortcut))
const route = useRoute()
const { theme, toggleTheme } = useTheme()
const menuOpen = ref(false)
const menuButton = ref<HTMLButtonElement | null>(null)
async function toggleMenu() {
    menuOpen.value = !menuOpen.value
    if (menuOpen.value) {
        await nextTick()
        document.querySelector<HTMLElement>('#primary-navigation a')?.focus()
    }
}
function closeMenu(): void {
    if (!menuOpen.value) return
    menuOpen.value = false
    menuButton.value?.focus()
}
const navigation = [
    { to: '/', label: '总览' },
    { to: '/search', label: '成果档案' },
    { to: '/scholars', label: '学者门户' },
    { to: '/stats', label: '统计分析' },
    { to: '/claim', label: '门户认领' },
    { to: '/admin/collection', label: '管理工作台' },
]
function active(to: string): boolean {
    if (route.path.startsWith('/outputs/')) return to === '/search'
    if (route.path === '/profile/manage') return to === '/scholars'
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
                ><img src="/mark.svg" alt="" width="36" height="36" /><span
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
                    @click="menuOpen = false"
                >{{ item.label }}</RouterLink>
                <RouterLink class="mobile-login" to="/login" @click="menuOpen = false">账号登录</RouterLink>
            </nav>
            <div class="header-tools">
                <ActionButton class="header-login" text="账号" to="/login" size="xs" :rail="false" />
                <button class="icon-button" type="button" aria-label="键盘与手势帮助" @click="openHelp">?</button>
                <button
                    class="icon-button theme-button"
                    type="button"
                    :aria-label="theme === 'light' ? '切换暗色模式' : '切换亮色模式'"
                    @click="toggleTheme"
                >
                    {{ theme === 'light' ? '◐' : '◑' }}</button>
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
    <dialog ref="help" class="shortcut-help" aria-labelledby="help-title">
        <h2 id="help-title">键盘与手势</h2>
        <nav class="section-links" aria-label="分区直达">
            <RouterLink v-for="item in navigation" :key="item.to" :to="item.to" @click="help?.close()">
                {{ item.label }} ↗
            </RouterLink>
        </nav>
        <p><kbd>/</kbd> 聚焦首页搜索框，其他页面进入成果检索。</p>
        <p><kbd>?</kbd> 打开帮助。输入文字时快捷键暂停。</p>
        <p><kbd>Tab</kbd> 移动焦点，按回车打开链接。</p>
        <p>聚焦地形、趋势或合作网络后，按 <kbd>←</kbd> <kbd>→</kbd> 切换。触屏可在图内左右滑动，也可点选图中标记或下方箭头。</p>
        <p><kbd>Esc</kbd> 关闭帮助或导航菜单。</p>
        <button class="atlas-link" type="button" @click="help?.close()">关闭帮助</button>
    </dialog>
    <div v-if="route.path.startsWith('/claim')" class="demo-banner">
        <div class="wrap">
            <span class="demo-label">SCHOLARIS</span
            ><span>认领材料会上传至服务端，提交前请核对档案与材料</span
            ><span class="mono demo-banner-end">CLAIM</span>
        </div>
    </div>
</template>
