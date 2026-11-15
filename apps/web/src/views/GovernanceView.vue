<script setup lang="ts">
import { computed, ref } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import AdminNav from '@/components/AdminNav.vue'
import ActionButton from '@/components/ActionButton.vue'
/** 治理候选与影响数字均为固定设计样例；预览不会修改任何成果或关联。 */
const candidates = [
    {
        id: 'G-001',
        type: '重复成果',
        title: '同一研究的两条归档记录',
        reason: '标题近似，作者与年份一致，需人工核对来源。',
        left: '多源学术数据的实体关联与可解释消歧',
        right: '多源学术数据实体关联与可解释消歧研究',
        impact: 2,
        scholars: 2,
    },
    {
        id: 'G-002',
        type: '学者关联',
        title: '同名作者的机构信息存在差异',
        reason: '姓名相同不足以判定同一人，需要核对署名单位与来源。',
        left: '陈予安 · 示例研究院',
        right: '陈予安 · 示例大学',
        impact: 3,
        scholars: 2,
    },
    {
        id: 'G-003',
        type: '分类问题',
        title: '成果主学科与关键词存在差异',
        reason: '多学科成果允许多标签；调整前需核对主标签依据。',
        left: '现有主标签：数学',
        right: '建议核对：计算机科学与技术',
        impact: 1,
        scholars: 1,
    },
]
const selectedId = ref('G-001')
const selected = computed(() => candidates.find((c) => c.id === selectedId.value)!)
const previewOpen = ref(false)
const reason = ref('')
const message = ref('')
function select(id: string): void {
    selectedId.value = id
    previewOpen.value = false
    reason.value = ''
    message.value = ''
}
function preview(): void {
    previewOpen.value = true
    message.value = ''
}
function record(): void {
    message.value = reason.value.trim()
        ? '处理意见已在当前页面预览。未执行合并、解除关联或分类变更，也未生成真实审计记录。'
        : '请填写可追溯的处理依据。'
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="GOVERNANCE / 09"
            en="DATA STEWARDSHIP"
            title="让档案，保持清晰"
            description="逐项核对重复记录、学者关联与分类问题，在变更前理解影响。"
        /><AdminNav />
        <div class="queue-layout">
            <aside class="queue-list" aria-label="治理候选">
                <button
                    v-for="c in candidates"
                    :key="c.id"
                    class="queue-item"
                    :class="{ 'is-selected': selectedId === c.id }"
                    :aria-pressed="selectedId === c.id"
                    type="button"
                    @click="select(c.id)"
                >
                    <span class="record-meta"
                        ><span class="mono">{{ c.id }}</span
                        ><span>{{ c.type }}</span></span
                    ><strong>{{ c.title }}</strong
                    ><small>待人工判定 · 虚构样例</small>
                </button>
            </aside>
            <section class="queue-detail">
                <span class="eyebrow">{{ selected.id }} / NEEDS REVIEW</span>
                <h2>{{ selected.title }}</h2>
                <p>{{ selected.reason }}</p>
                <div class="comparison-grid">
                    <div class="content-panel">
                        <span class="eyebrow">RECORD A</span>
                        <h3>{{ selected.left }}</h3>
                        <p class="muted">来源 A · 虚构样例</p>
                    </div>
                    <div class="content-panel">
                        <span class="eyebrow">RECORD B</span>
                        <h3>{{ selected.right }}</h3>
                        <p class="muted">来源 B · 虚构样例</p>
                    </div>
                </div>
                <div class="notice">
                    <strong>先核对依据，再查看影响</strong>
                    <p>预览本身不会改变记录。真实治理需要数据治理权限、版本校验、审计与可纠正记录。</p>
                </div>
                <ActionButton text="查看影响预览" size="sm" variant="signal" @click="preview" />
                <section v-if="previewOpen" class="impact-panel" aria-label="治理影响预览">
                    <span class="eyebrow">IMPACT PREVIEW / SAMPLE ONLY</span>
                    <h3>本次操作可能影响</h3>
                    <dl class="summary-list">
                        <div>
                            <dt>成果记录</dt>
                            <dd>{{ selected.impact }} 项</dd>
                        </div>
                        <div>
                            <dt>学者档案</dt>
                            <dd>{{ selected.scholars }} 位</dd>
                        </div>
                        <div>
                            <dt>检索视图</dt>
                            <dd>需异步更新；事实记录与索引状态分别反馈</dd>
                        </div>
                        <div>
                            <dt>数据版本</dt>
                            <dd>样例版本 V1，真实执行前须重新校验</dd>
                        </div>
                    </dl>
                    <label for="governance-reason">处理依据（只填写样例内容）</label
                    ><textarea
                        id="governance-reason"
                        v-model="reason"
                        rows="3"
                        placeholder="说明核对结果、来源与建议处理方式"
                    /><ActionButton text="预览处理意见" size="sm" @click="record" />
                </section>
                <p v-if="message" class="notice" role="status">{{ message }}</p>
            </section>
        </div>
    </div>
</template>
