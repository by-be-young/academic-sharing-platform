<script setup lang="ts">
import { RouterLink } from 'vue-router'
/** 管理端导航，权限由网关与业务服务核验。 */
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
        ><span class="admin-nav-note">操作权限以当前账号为准</span>
    </nav>
</template>
