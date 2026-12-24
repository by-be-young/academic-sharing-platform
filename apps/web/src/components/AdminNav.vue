<script setup lang="ts">
import { RouterLink } from 'vue-router'
/** 管理端原型入口，不替代认证或权限校验。 */
const entries = [
    { to: '/admin/collection', name: '采集任务' },
    { to: '/admin/claims', name: '认领审核' },
    { to: '/admin/governance', name: '数据治理' },
    { to: '/admin/audit', name: '审计记录' },
    { to: '/admin/access', name: '权限范围' },
]
</script>
<template>
    <nav class="admin-nav" aria-label="管理工作台导航">
        <RouterLink v-for="(e, i) in entries" :key="e.to" :to="e.to" active-class="is-active"
            ><span class="mono">0{{ i + 1 }}</span> {{ e.name }}</RouterLink
        ><span class="admin-nav-note">管理工作台 · 写操作受服务端权限与审计约束</span>
    </nav>
</template>
