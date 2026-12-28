<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'

import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'
import { lockPageScroll } from '@/composables/scroll-lock'
import { useTheme } from '@/composables/useTheme'

/** 顶栏、窄屏底栏和分区盘共用四个主页面入口；分区盘按入口数等分角度。 */
const navigation: Array<{ to: string; label: string; short: string; icon: IconName; section: string }> = [
    { to: '/', label: '总览', short: '首页', icon: 'home', section: 'home' },
    { to: '/archive/outputs', label: '档案', short: '档案', icon: 'archive', section: 'archive' },
    { to: '/stats', label: '统计', short: '统计', icon: 'stats', section: 'stats' },
    { to: '/workbench', label: '工作台', short: '工作台', icon: 'grid', section: 'workbench' },
]
const step = 360 / navigation.length
const route = useRoute()
const router = useRouter()
const { theme, toggleTheme } = useTheme()
const current = computed(() => navigation.findIndex(({ section }) => route.meta.section === section))
const menuOpen = ref(false)
const menuButton = ref<HTMLButtonElement>()
const help = ref<HTMLDialogElement>()
const dial = ref<HTMLDialogElement>()
const compass = ref<HTMLButtonElement>()
const direction = ref(0)
/** 指针连续角度（可为负或超过 360），保证跨分区切换始终走最短弧而不是绕行 270°。 */
const angle = ref(0)
const header = ref<HTMLElement>()
let releaseHelp: (() => void) | null = null
let releaseDial: (() => void) | null = null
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
    releaseHelp ??= lockPageScroll()
}
function closeHelp() {
    if (help.value?.open) help.value.close()
}
/** 按最短弧更新方向：四个分区时相邻切换为 ±90°，对向切换为 180°。 */
function orient(index: number) {
    const count = navigation.length
    const next = ((index % count) + count) % count
    const forward = ((next - direction.value) % count + count) % count
    const shortest = forward > count / 2 ? forward - count : forward
    angle.value += shortest * step
    direction.value = next
}
function pointTo(index: number) {
    orient(index)
    dial.value?.querySelectorAll('a')[direction.value]?.focus()
}
function openDial() {
    closeMenu()
    // 键盘从页面空白处唤起时，确保弹窗退出后焦点有可返回的控件。
    if (document.activeElement === document.body) compass.value?.focus({ preventScroll: true })
    dial.value?.showModal()
    releaseDial ??= lockPageScroll()
    pointTo(Math.max(current.value, 0))
}
function closeDial() {
    if (dial.value?.open) dial.value.close()
}
function onDialClose() {
    releaseDial?.()
    releaseDial = null
}
function onHelpClose() {
    releaseHelp?.()
    releaseHelp = null
}
function outside(event: Event) {
    if (event.target instanceof Node && !header.value?.contains(event.target)) menuOpen.value = false
}
async function focusSearch() {
    closeMenu()
    if (!['/', '/archive/outputs'].includes(route.path)) await router.push('/archive/outputs')
    await nextTick()
    document.querySelector<HTMLInputElement>('#home-query, #archive-query')?.focus()
}
/** 页脚快捷键按钮与全局键盘快捷键复用同一动作入口。 */
function onShortcutRequest(event: Event) {
    const action = (event as CustomEvent<string>).detail
    if (action === 'dial') openDial()
    else if (action === 'help') openHelp()
    else if (action === 'search') void focusSearch()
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
        await focusSearch()
    }
}
onMounted(() => {
    window.addEventListener('keydown', shortcut)
    window.addEventListener('scholaris:shortcut', onShortcutRequest)
    document.addEventListener('pointerdown', outside)
    document.addEventListener('focusin', outside)
})
onUnmounted(() => {
    window.removeEventListener('keydown', shortcut)
    window.removeEventListener('scholaris:shortcut', onShortcutRequest)
    document.removeEventListener('pointerdown', outside)
    document.removeEventListener('focusin', outside)
    releaseHelp?.()
    releaseDial?.()
})
watch(() => route.fullPath, () => { menuOpen.value = false; closeDial(); closeHelp() })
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
                    <Icon name="dial" :size="26" />
                </button>
                <nav id="primary-navigation" class="primary-nav" :class="{ 'is-open': menuOpen }" aria-label="主导航">
                    <RouterLink v-for="(item, i) in navigation" :key="item.to" :to="item.to"
                        :class="{ 'is-active': current === i }" :aria-current="current === i ? 'page' : undefined"
                        @click="menuOpen = false">
                        <Icon :name="item.icon" /><span>{{ item.label }}</span>
                    </RouterLink>
                    <RouterLink class="mobile-login" to="/login" @click="menuOpen = false">账号登录 ↗</RouterLink>
                </nav>
            </div>
            <div class="header-tools">
                <button class="icon-button" type="button" title="键盘与手势帮助 (?)" aria-label="键盘与手势帮助" @click="openHelp">
                    <Icon name="help" />
                </button>
                <button class="icon-button theme-button" type="button" aria-keyshortcuts="T"
                    :aria-label="theme === 'light' ? '切换暗色模式' : '切换亮色模式'" title="切换主题 (T)" @click="toggleTheme">
                    <Icon name="theme" />
                </button>
                <RouterLink class="header-login" to="/login">账号 <span aria-hidden="true">↗</span></RouterLink>
                <button ref="menuButton" class="icon-button menu-button" type="button" aria-controls="primary-navigation"
                    :aria-expanded="menuOpen" :aria-label="menuOpen ? '关闭导航菜单' : '打开导航菜单'" @click="toggleMenu">
                    <Icon :name="menuOpen ? 'close' : 'menu'" />
                </button>
            </div>
        </div>
    </header>
    <nav class="quick-dock" aria-label="常用分区">
        <RouterLink v-for="(item, i) in navigation" :key="item.to" :to="item.to" :aria-current="current === i ? 'page' : undefined">
            <Icon :name="item.icon" /><span>{{ item.short }}</span>
        </RouterLink>
        <button type="button" @click="openDial"><Icon name="dial" /><span>分区</span></button>
    </nav>
    <dialog ref="dial" class="shortcut-help dial" aria-label="分区导航"
        @click.self="closeDial" @close="onDialClose"
        @keydown.left.prevent="pointTo(direction - 1)" @keydown.right.prevent="pointTo(direction + 1)">
        <div class="dial-face">
            <div class="dial-arm" :style="{ rotate: angle + 'deg' }"></div>
            <RouterLink v-for="(item, i) in navigation" :key="item.to" :to="item.to" :style="{ '--angle': i * step + 'deg' }"
                :class="{ selected: direction === i }" @focus="orient(i)" @pointermove="pointTo(i)" @click="closeDial">
                <Icon :name="item.icon" /><span>{{ item.label }}</span>
            </RouterLink>
            <button type="button" @click="closeDial" aria-label="关闭分区导航">×</button>
        </div>
        <p>← → 切换分区　Enter 进入　Esc 关闭</p>
    </dialog>
    <dialog ref="help" class="shortcut-help" aria-labelledby="help-title" @click.self="closeHelp" @close="onHelpClose">
        <h2 id="help-title">键盘与手势</h2>
        <nav class="section-links" aria-label="分区直达">
            <RouterLink v-for="item in navigation" :key="item.to" :to="item.to" @click="closeHelp">{{ item.label }} ↗</RouterLink>
            <RouterLink to="/docs" @click="closeHelp">能力目录 ↗</RouterLink>
        </nav>
        <p><kbd>G</kbd> 打开分区盘，用左右方向键选择，回车进入。</p>
        <p><kbd>/</kbd> 聚焦首页搜索框，其他页面进入成果检索。</p>
        <p><kbd>T</kbd> 切换明暗主题，<kbd>?</kbd> 打开帮助。输入文字时快捷键暂停。</p>
        <p>聚焦图框后按 <kbd>←</kbd> <kbd>→</kbd> 或在图面横滑切换。拖动地形或角度尺旋转模型，双击模型回正。</p>
        <p><kbd>Esc</kbd> 关闭弹窗或导航菜单。</p>
        <button class="atlas-link" type="button" @click="closeHelp">关闭帮助</button>
    </dialog>
    <div v-if="route.name === 'claim'" class="demo-banner">
        <div class="wrap">
            <span class="demo-label">SCHOLARIS</span><span>认领材料会上传至服务端，提交前请核对档案与材料</span>
            <span class="mono demo-banner-end">CLAIM</span>
        </div>
    </div>
</template>
