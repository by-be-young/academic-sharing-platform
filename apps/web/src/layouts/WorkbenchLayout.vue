<script setup lang="ts">
import { RouterView } from 'vue-router'

import Breadcrumb from '@/components/Breadcrumb.vue'
import SubNav from '@/components/SubNav.vue'
import type { SubNavItem } from '@/components/ui-types'

/**
 * 工作台外壳：面包屑 + 模块导航（我的申请、门户维护与管理五模块）。
 * 权限由网关与业务服务核验，导航只表达入口，不推断授权结果。
 */
const modules: SubNavItem[] = [
    { label: '我的申请', to: { name: 'claim-status' }, icon: 'claim' },
    { label: '门户维护', to: { name: 'profile-manage' }, icon: 'id-card' },
    { label: '采集任务', to: { name: 'admin-collection' }, icon: 'database' },
    { label: '认领审核', to: { name: 'admin-claims' }, icon: 'check' },
    { label: '数据治理', to: { name: 'admin-governance' }, icon: 'network' },
    { label: '审计记录', to: { name: 'admin-audit' }, icon: 'file' },
    { label: '权限范围', to: { name: 'admin-access' }, icon: 'locked' },
]
</script>

<template>
    <div class="shell">
        <div class="wrap shell-head">
            <Breadcrumb />
            <SubNav :items="modules" label="工作台模块" variant="tabs" />
            <p class="shell-note">操作权限以当前账号为准</p>
        </div>
        <RouterView />
    </div>
</template>
