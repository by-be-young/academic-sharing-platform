<script setup lang="ts">
import PageHeading from '@/components/PageHeading.vue'
import { RouterLink } from 'vue-router'
const entries = [
    { name: '成果检索', scope: '关键词、类型、学科、年份、排序、分页与分面', to: '/search?type=paper' },
    { name: '学者门户与成果', scope: '公开档案、成果关系、来源与可见范围', to: '/scholars' },
    { name: '认领申请与审核', scope: '申请追踪、证明材料与人工决定', to: '/claim' },
    { name: '异步采集任务', scope: '提交、进度查询、停止与失败重开', to: '/admin/collection' },
    { name: '统计快照', scope: '范围、口径版本、更新时间与刷新状态', to: '/stats' },
]
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="INTERFACE / 15"
            en="CAPABILITY CATALOG"
            title="连接平台能力"
            description="面向集成的能力目录，帮助定位对应页面与交互范围。"
        />
        <div class="notice">
            <strong>业务接口尚未发布</strong>
            <p>当前没有可调用的业务 API。路径、字段、权限、错误码与异步任务契约以正式发布的接口文档为准。</p>
        </div>
        <div class="analytics-grid">
            <article v-for="(e, i) in entries" :key="e.name" class="content-panel">
                <span class="eyebrow">0{{ i + 1 }} / CAPABILITY</span>
                <h2>{{ e.name }}</h2>
                <p>{{ e.scope }}</p>
                <RouterLink class="text-link" :to="e.to">查看页面样例 →</RouterLink>
            </article>
        </div>
    </div>
</template>
