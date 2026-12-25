<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { useTheme } from '@/composables/useTheme'

/** 顶栏、窄屏常用入口和分区盘共用路由表。编号只对应站内导航。 */
const navigation = [
    { to: '/', label: '总览', short: '首页', icon: 'M3 10 12 3l9 7v11h-6v-7H9v7H3Z' },
    { to: '/search', label: '成果档案', short: '成果', icon: 'M3 4h18v5H3zM5 9v11h14V9m-10 4h6' },
    { to: '/scholars', label: '学者门户', short: '学者', icon: 'M2 9 12 4l10 5-10 5ZM6 11v6q6 5 12 0v-6m3 0v7' },
    { to: '/stats', label: '统计分析', short: '统计', icon: 'M3 3v18h18M8 16v-5m5 5V5m5 11V8' },
    { to: '/claim', label: '门户认领', short: '认领', icon: 'M15 12a4 4 0 1 0-6 0 4 4 0 0 0 6 0ZM3 21q1-6 9-6m2 3 3 3 5-7' },
    { to: '/admin/collection', label: '管理工作台', short: '管理', icon: 'M3 3h7v7H3zM14 3h7v7h-7zM3 14h7v7H3zM14 14h7v7h-7z' },
]
const route = useRoute()
const router = useRouter()
const { theme, toggleTheme } = useTheme()
const current = computed(() => {
    if (route.path.startsWith('/outputs/')) return 1
    if (route.path === '/profile/manage') return 2
    if (route.path.startsWith('/admin/')) return 5
    return navigation.findIndex(({ to }) => route.path === to || route.path.startsWith(to + '/'))
})
const menuOpen = ref(false)
const menuButton = ref<HTMLButtonElement>()
const help = ref<HTMLDialogElement>()
const dial = ref<HTMLDialogElement>()
const compass = ref<HTMLButtonElement>()
const direction = ref(0)
const header = ref<HTMLElement>()
function closeMenu() {
    if (!menuOpen.value) return
    menuOpen.value = false
    menuButton.value?.focus()
}
async function toggleMenu() {
    if (menuOpen.value) return closeMenu()
    menuOpen.value = true
    await nextTick()
    header.value?.querySelector<HTMLElement>('#primary-navigation a')?.focus()
}
function openHelp() {
    closeMenu()
    help.value?.showModal()
}
function pointTo(index: number) {
    direction.value = (index + navigation.length) % navigation.length
    dial.value?.querySelectorAll('a')[direction.value]?.focus()
}
function openDial() {
    closeMenu()
    // 键盘从页面空白处唤起时，确保弹窗退出后焦点有可返回的控件。
    if (document.activeElement === document.body) compass.value?.focus({ preventScroll: true })
    dial.value?.showModal()
    pointTo(Math.max(current.value, 0))
}
function outside(event: Event) {
    if (event.target instanceof Node && !header.value?.contains(event.target)) menuOpen.value = false
}
async function shortcut(event: KeyboardEvent) {
    if (event.defaultPrevented || event.isComposing || event.repeat || event.ctrlKey || event.metaKey ||
        event.altKey || help.value?.open || dial.value?.open || !(event.target instanceof HTMLElement) ||
        event.target.isContentEditable || event.target.closest('input, textarea, select, [role="textbox"], dialog')) return
    const key = event.key.toLowerCase()
    if (key === '?') openHelp()
    else if (key === 'g') openDial()
    else if (key === 't') toggleTheme()
    else if (key === 'escape') closeMenu()
    else if (key === '/') {
        event.preventDefault()
        closeMenu()
        if (!['/', '/search'].includes(route.path)) await router.push('/search')
        await nextTick()
        document.querySelector<HTMLInputElement>('#home-query, #archive-query')?.focus()
    }
}
onMounted(() => {
    window.addEventListener('keydown', shortcut)
    document.addEventListener('pointerdown', outside)
    document.addEventListener('focusin', outside)
})
onUnmounted(() => {
    window.removeEventListener('keydown', shortcut)
    document.removeEventListener('pointerdown', outside)
    document.removeEventListener('focusin', outside)
})
watch(() => route.fullPath, () => { menuOpen.value = false; dial.value?.close(); help.value?.close() })
</script>
<template>
    <a class="skip-link" href="#main-content">跳转到主要内容</a>
    <header ref="header" class="site-header" @keydown.esc="closeMenu">
        <div class="wrap header-inner">
            <RouterLink class="brand" to="/" aria-label="格物志 SCHOLARIS 首页">
                <img src="/mark.svg" alt="" width="36" height="36" /><span><strong>格物志</strong><small>SCHOLARIS</small></span>
            </RouterLink>
            <div class="nav-rail">
                <button ref="compass" type="button" class="icon-button compass-trigger" title="分区导航 (G)" aria-label="分区导航" aria-keyshortcuts="G" @click="openDial">
                    <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="10"/><path d="M16 7 13 14 8 17 11 10Z" fill="currentColor"/></svg>
                </button>
                <nav id="primary-navigation" class="primary-nav" :class="{ 'is-open': menuOpen }" aria-label="主导航">
                    <RouterLink v-for="(item, i) in navigation" :key="item.to" :to="item.to"
                        :class="{ 'is-active': current === i }" :aria-current="current === i ? 'page' : undefined"
                        @click="menuOpen = false">
                        <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="item.icon"/></svg>{{ item.label }}
                    </RouterLink>
                    <RouterLink class="mobile-login" to="/login" @click="menuOpen = false">账号登录 ↗</RouterLink>
                </nav>
            </div>
            <div class="header-tools">
                <button class="icon-button" type="button" title="键盘与手势帮助 (?)" aria-label="键盘与手势帮助" @click="openHelp">
                    <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M9 9a3 3 0 1 1 4 3q-1 .5-1 2m0 3v.1"/></svg>
                </button>
                <button class="icon-button theme-button" type="button" aria-keyshortcuts="T"
                    :aria-label="theme === 'light' ? '切换暗色模式' : '切换亮色模式'" title="切换主题 (T)" @click="toggleTheme">
                    <svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M12 3a9 9 0 0 1 0 18Z" fill="currentColor"/></svg>
                </button>
                <RouterLink class="header-login" to="/login">账号 <span aria-hidden="true">↗</span></RouterLink>
                <button ref="menuButton" class="icon-button menu-button" type="button" aria-controls="primary-navigation"
                    :aria-expanded="menuOpen" :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'" @click="toggleMenu">
                    <svg viewBox="0 0 24 24"><path :d="menuOpen ? 'M5 5l14 14M5 19 19 5' : 'M3 6h18M3 12h18M3 18h18'"/></svg>
                </button>
            </div>
        </div>
    </header>
    <nav class="quick-dock" aria-label="常用分区">
        <RouterLink v-for="(item, i) in navigation.slice(0,4)" :key="item.to" :to="item.to" :aria-current="current === i ? 'page' : undefined">
            <svg viewBox="0 0 24 24" aria-hidden="true"><path :d="item.icon"/></svg>{{ item.short }}
        </RouterLink>
        <button type="button" @click="openDial"><svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="9"/><path d="M7 12h10m-5-5v10"/></svg>分区</button>
    </nav>
    <dialog ref="dial" class="shortcut-help dial" aria-label="分区导航"
        @click.self="dial?.close()" @keydown.left.prevent="pointTo(direction-1)" @keydown.right.prevent="pointTo(direction+1)">
        <div class="dial-face">
            <div class="dial-arm" :style="{ rotate: direction * 60 + 'deg' }"></div>
            <RouterLink v-for="(item,i) in navigation" :key="item.to" :to="item.to" :style="{ '--angle': i * 60 + 'deg' }"
                :class="{ selected: direction === i }" @focus="direction = i" @pointermove="pointTo(i)" @click="dial?.close()">
                <svg viewBox="0 0 24 24"><path :d="item.icon"/></svg>{{ item.label }}
            </RouterLink>
            <button type="button" @click="dial?.close()" aria-label="关闭分区导航">×</button>
        </div>
        <p>← → 切换分区　Enter 进入　Esc 关闭</p>
    </dialog>
    <dialog ref="help" class="shortcut-help" aria-labelledby="help-title" @click.self="help?.close()">
        <h2 id="help-title">键盘与手势</h2>
        <nav class="section-links" aria-label="分区直达">
            <RouterLink v-for="item in navigation" :key="item.to" :to="item.to" @click="help?.close()">{{ item.label }} ↗</RouterLink>
        </nav>
        <p><kbd>G</kbd> 打开分区盘，用左右方向键选择，回车进入。</p>
        <p><kbd>/</kbd> 聚焦首页搜索框，其他页面进入成果检索。</p>
        <p><kbd>T</kbd> 切换明暗主题，<kbd>?</kbd> 打开帮助。输入文字时快捷键暂停。</p>
        <p>聚焦图框后按 <kbd>←</kbd> <kbd>→</kbd> 或在图面横滑切换。拖动地形或角度尺旋转模型，双击模型回正。</p>
        <p><kbd>Esc</kbd> 关闭弹窗或导航菜单。</p>
        <button class="atlas-link" type="button" @click="help?.close()">关闭帮助</button>
    </dialog>
    <div v-if="route.path.startsWith('/claim')" class="demo-banner">
        <div class="wrap">
            <span class="demo-label">SCHOLARIS</span><span>认领材料会上传至服务端，提交前请核对档案与材料</span>
            <span class="mono demo-banner-end">CLAIM</span>
        </div>
    </div>
</template>
