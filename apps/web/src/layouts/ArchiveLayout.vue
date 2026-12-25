<script setup lang="ts">
import { RouterView } from 'vue-router'

import Breadcrumb from '@/components/Breadcrumb.vue'
import SubNav from '@/components/SubNav.vue'
import type { SubNavItem } from '@/components/ui-types'

/**
 * 档案域外壳：面包屑 + 成果/学者分区切换，子页面内容由路由渲染。
 * 外壳只提供层级与回退，不改变子页面内部排版。
 */
const sections: SubNavItem[] = [
    { label: '成果', to: { name: 'search' }, icon: 'paper', match: ['search', 'output-detail'] },
    { label: '学者', to: { name: 'scholars' }, icon: 'user', match: ['scholars', 'scholar-detail', 'claim'] },
]
</script>

<template>
    <div class="shell">
        <div class="wrap shell-head">
            <Breadcrumb />
            <SubNav :items="sections" label="档案分区" />
        </div>
        <RouterView />
    </div>
</template>
