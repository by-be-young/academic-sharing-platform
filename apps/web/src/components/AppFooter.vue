<script setup lang="ts">
/**
 * 全站统一页脚：覆盖三大分区快捷入口与快捷键说明触发器。
 */
import { RouterLink } from 'vue-router'
import { useShortcutOverlay } from '@/composables/useShortcuts'

const { openHelp } = useShortcutOverlay()
</script>

<template>
    <footer class="site-footer">
        <div class="wrap">
            <div class="footer-main">
                <div>
                    <strong>格物志 <span class="mono">SCHOLARIS</span></strong>
                    <p>让知识有迹可循，让研究彼此连接。</p>
                </div>
                <div class="footer-links">
                    <RouterLink to="/search">成果检索 ↗</RouterLink>
                    <RouterLink to="/stats">统计分析 ↗</RouterLink>
                    <RouterLink to="/scholars">学者门户 ↗</RouterLink>
                    <RouterLink to="/claim/status">申请反馈 ↗</RouterLink>
                    <RouterLink to="/admin/collection">管理工作台 ↗</RouterLink>
                    <RouterLink to="/login">登录 ↗</RouterLink>
                    <RouterLink to="/docs">能力目录 ↗</RouterLink>
                    <button type="button" class="footer-shortcut-btn" @click="openHelp">
                        快捷键 (?)
                    </button>
                </div>
            </div>
            <div class="footer-bottom">
                <span class="mono">ACADEMIC ARCHIVE / 2026</span>
                <span>格物志学术成果分享平台 · 统一终端壳层 v3.0</span>
                <span class="mono">KEYS: ? / T / 1-3 / [ ]</span>
            </div>
        </div>
    </footer>
</template>
