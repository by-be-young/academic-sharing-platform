<script setup lang="ts">
import { ref } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import AdminNav from '@/components/AdminNav.vue'
const selected = ref('collection')
const roles = [
    {
        id: 'collection',
        name: '采集管理',
        scope: '数据源准入、任务提交、停止与失败重开',
        boundary: '采集完成与后续 ETL、检索可见分别反馈',
    },
    {
        id: 'claims',
        name: '认领审核',
        scope: '授权范围内的材料核验、通过与驳回',
        boundary: '申请人不得自审；审核依据不可缺失',
    },
    {
        id: 'governance',
        name: '数据治理',
        scope: '重复记录、学者关联与分类问题的人工处理',
        boundary: '变更前预览影响；执行留审计及可纠正记录',
    },
    {
        id: 'access',
        name: '权限配置',
        scope: '按已批准岗位规则维护逻辑权限',
        boundary: '前端隐藏入口不能代替服务端鉴权',
    },
]
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="ACCESS / 14"
            en="ROLE BOUNDARIES"
            title="清楚的职责，明确的边界"
            description="四类管理权限的只读设计样张，不在此页变更任何实际账号权限。"
        /><AdminNav />
        <div class="queue-layout">
            <aside class="queue-list" aria-label="管理权限类别">
                <button
                    v-for="r in roles"
                    :key="r.id"
                    type="button"
                    class="queue-item"
                    :class="{ 'is-selected': r.id === selected }"
                    :aria-pressed="r.id === selected"
                    @click="selected = r.id"
                >
                    <strong>{{ r.name }}</strong><small>独立授权范围</small>
                </button>
            </aside>
            <section class="queue-detail">
                <span class="eyebrow">ROLE / READ ONLY</span>
                <h2>{{ roles.find((r) => r.id === selected)?.name }}</h2>
                <dl class="summary-list">
                    <div>
                        <dt>允许范围</dt>
                        <dd>{{ roles.find((r) => r.id === selected)?.scope }}</dd>
                    </div>
                    <div>
                        <dt>关键限制</dt>
                        <dd>{{ roles.find((r) => r.id === selected)?.boundary }}</dd>
                    </div>
                    <div>
                        <dt>变更结果</dt>
                        <dd>正式权限变更需要校验、理由和审计，不由样张切换产生。</dd>
                    </div>
                </dl>
            </section>
        </div>
    </div>
</template>
