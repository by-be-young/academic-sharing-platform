<script setup lang="ts">
import { computed } from 'vue'
import Icon from '@/components/Icon.vue'
import { portalTarget, showPortalEntry } from '@/api/permissions'
import { RouterLink } from 'vue-router'

type ShortcutAction = 'dial' | 'search' | 'help'

/** 与顶栏快捷键共用事件入口：打开分区导航、进入并聚焦检索框、打开帮助。 */
function runShortcut(action: ShortcutAction): void {
    window.dispatchEvent(new CustomEvent('scholaris:shortcut', { detail: action }))
}

/** 页脚按用途分组：浏览、账户、参考与快捷键各成一栏，入口不再平铺成一行。 */
const browseLinks = [
    { to: '/archive/outputs', label: '成果检索' },
    { to: '/archive/scholars', label: '学者门户' },
]

/** 门户维护只对绑定学者的登录账号和需登录引导的访客可见，位置固定在账号登录之前。 */
const accountLinks = computed(() => {
    const links: Array<{ to: string | ReturnType<typeof portalTarget>; label: string }> = [
        { to: '/workbench', label: '工作台' },
        { to: '/workbench/claims', label: '我的申请' },
    ]
    if (showPortalEntry()) links.push({ to: portalTarget(), label: '门户维护' })
    links.push({ to: '/login', label: '账号登录' })
    return links
})

const shortcuts: Array<{ action: ShortcutAction; key: string; label: string; title: string }> = [
    { action: 'dial', key: 'G', label: '分区导航', title: '打开分区导航 (G)' },
    { action: 'search', key: '/', label: '检索', title: '前往并聚焦检索框 (/)' },
    { action: 'help', key: '?', label: '帮助', title: '打开键盘与手势帮助 (?)' },
]
</script>
<template>
    <footer class="site-footer">
        <div class="wrap footer-main">
            <div class="footer-brand">
                <RouterLink class="footer-logo" to="/" aria-label="格物志 SCHOLARIS 首页">
                    <img src="/mark.svg" alt="" width="36" height="36" />
                    <span>
                        <strong>格物志</strong>
                        <small class="mono">SCHOLARIS</small>
                    </span>
                </RouterLink>
                <p class="footer-tagline">学术成果分享平台</p>
            </div>

            <nav class="footer-col" aria-labelledby="footer-group-browse">
                <h2 id="footer-group-browse" class="footer-heading">
                    <span class="mono" aria-hidden="true">01</span>浏览
                </h2>
                <ul class="footer-list">
                    <li v-for="link in browseLinks" :key="link.to">
                        <RouterLink :to="link.to">{{ link.label }}</RouterLink>
                    </li>
                </ul>
            </nav>

            <nav class="footer-col" aria-labelledby="footer-group-account">
                <h2 id="footer-group-account" class="footer-heading">
                    <span class="mono" aria-hidden="true">02</span>账户
                </h2>
                <ul class="footer-list">
                    <li v-for="link in accountLinks" :key="link.label">
                        <RouterLink :to="link.to">{{ link.label }}</RouterLink>
                    </li>
                </ul>
            </nav>

            <nav class="footer-col" aria-labelledby="footer-group-reference">
                <h2 id="footer-group-reference" class="footer-heading">
                    <span class="mono" aria-hidden="true">03</span>参考
                </h2>
                <ul class="footer-list">
                    <li><RouterLink to="/docs">能力目录</RouterLink></li>
                    <li><RouterLink to="/notice">图形与许可</RouterLink></li>
                </ul>
            </nav>

            <div class="footer-col">
                <h2 id="footer-group-shortcuts" class="footer-heading">
                    <span class="mono" aria-hidden="true">04</span>快捷键
                </h2>
                <div class="footer-shortcuts" role="group" aria-labelledby="footer-group-shortcuts">
                    <button
                        v-for="item in shortcuts"
                        :key="item.action"
                        type="button"
                        class="footer-shortcut"
                        :title="item.title"
                        @click="runShortcut(item.action)"
                    >
                        <kbd>{{ item.key }}</kbd><span>{{ item.label }}</span>
                    </button>
                </div>
            </div>
        </div>

        <div class="footer-bottom">
            <div class="wrap footer-bottom-inner">
                <span class="mono footer-code">ACADEMIC ARCHIVE / 2026</span>
                <a class="footer-top-link" href="#main-content">
                    <span>回到顶部</span><Icon name="arrow-up" :size="16" />
                </a>
            </div>
        </div>
    </footer>
</template>