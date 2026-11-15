<script setup lang="ts">
import { useRoute } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
const route = useRoute()
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="PLANNED" en="FUTURE MODULE" :title="String(route.meta.title ?? '页面不存在')" />
        <div class="empty-state">
            <span class="empty-symbol" aria-hidden="true">＋</span>
            <h2>{{ route.name === 'not-found' ? '未找到这个页面' : '此模块尚未接入' }}</h2>
            <p>你可以先浏览成果档案、学者门户，或体验认领与管理页面的本地 UI 原型。</p>
            <ActionButton to="/search?type=paper" text="探索成果档案" size="sm" />
        </div>
    </div>
</template>
