<script setup lang="ts">
import { RouterLink } from 'vue-router'

type ShortcutAction = 'dial' | 'search' | 'help'

/** 与顶栏快捷键共用事件入口：打开分区导航、进入并聚焦检索框、打开帮助。 */
function runShortcut(action: ShortcutAction): void {
    window.dispatchEvent(new CustomEvent('scholaris:shortcut', { detail: action }))
}
</script>
<template>
    <footer class="site-footer">
        <div class="wrap">
            <div class="footer-main">
                <div>
                    <strong>格物志 <span class="mono">SCHOLARIS</span></strong>
                    <p>学术成果分享平台</p>
                    <a class="text-link" href="#main-content">回到顶部 ↑</a>
                </div>
                <div class="footer-links">
                    <RouterLink to="/archive/outputs">成果检索 ↗</RouterLink
                    ><RouterLink to="/archive/scholars">学者门户 ↗</RouterLink
                    ><RouterLink to="/workbench">工作台 ↗</RouterLink
                    ><RouterLink to="/workbench/claims">我的申请 ↗</RouterLink
                    ><RouterLink to="/workbench/profile">门户维护 ↗</RouterLink
                    ><RouterLink to="/login">账号登录 ↗</RouterLink
                    ><RouterLink to="/docs">能力目录 ↗</RouterLink>
                </div>
            </div>
            <div class="footer-bottom">
                <span class="mono">ACADEMIC ARCHIVE / 2026</span>
                <span class="footer-shortcuts">
                    <button type="button" class="footer-shortcut" title="打开分区导航 (G)" @click="runShortcut('dial')">
                        <kbd>G</kbd><span>分区导航</span>
                    </button>
                    <button type="button" class="footer-shortcut" title="前往并聚焦检索框 (/)" @click="runShortcut('search')">
                        <kbd>/</kbd><span>检索</span>
                    </button>
                    <button type="button" class="footer-shortcut" title="打开键盘与手势帮助 (?)" @click="runShortcut('help')">
                        <kbd>?</kbd><span>帮助</span>
                    </button>
                </span>
                <a href="/NOTICE.txt">图形与许可 ↗</a>
            </div>
        </div>
    </footer>
</template>
