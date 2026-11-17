<script setup lang="ts">
import { RouterLink } from 'vue-router'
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
                    <RouterLink to="/search">成果检索 ↗</RouterLink
                    ><RouterLink to="/scholars">学者门户 ↗</RouterLink
                    ><RouterLink to="/admin/collection">管理工作台 ↗</RouterLink
                    ><RouterLink to="/claim/status">申请反馈 ↗</RouterLink
                    ><RouterLink to="/login">登录样张 ↗</RouterLink
                    ><RouterLink to="/docs">能力目录 ↗</RouterLink>
                </div>
            </div>
            <div class="footer-bottom">
                <span class="mono">ACADEMIC ARCHIVE / 2026</span><span>本地 UI 样例 · 未连接业务服务</span
                ><span class="mono">DESIGNED FOR DISCOVERY</span>
            </div>
        </div>
    </footer>
</template>
