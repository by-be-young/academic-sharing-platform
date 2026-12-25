<script setup lang="ts">
import { RouterLink } from 'vue-router'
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
                <span class="mono">ACADEMIC ARCHIVE / 2026</span><span>G 分区导航　 / 检索　 ? 帮助</span
                ><a href="/NOTICE.txt">图形与许可 ↗</a>
            </div>
        </div>
    </footer>
</template>
