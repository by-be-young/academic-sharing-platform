<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
/** 申请反馈的固定状态样张；不会查询真实申请或将审核结果传播到门户。 */
const route = useRoute()
const router = useRouter()
const states = [
    { id: 'submitted', name: '已提交' },
    { id: 'verifying', name: '验证中' },
    { id: 'pending_conditions', name: '待补条件' },
    { id: 'expired', name: '条件已过期' },
    { id: 'suspended', name: '竞争申请挂起' },
    { id: 'pending', name: '待审核' },
    { id: 'approved', name: '审核通过' },
    { id: 'rejected', name: '已驳回' },
    { id: 'revoked', name: '资格已撤销' },
]
const special = computed(
    () =>
        ({
            submitted: '已接收申请，等待启动身份验证。',
            verifying: '正在核对身份材料；仍不具备管理资格。',
            pending_conditions: '尚未满足前置条件，不等于驳回，也不进入审核队列；条件满足后回到验证中。',
            expired: '前置条件超过 7 天仍未满足，申请已过期；按通知要求补齐信息后重新申请。',
            suspended: '同一门户存在先到的申请，当前竞争申请挂起，等待前序处理。',
        })[state.value.id as 'submitted' | 'verifying' | 'pending_conditions' | 'expired' | 'suspended'],
)
const state = computed(
    () => states.find((s) => s.id === route.query.status) ?? states.find((s) => s.id === 'pending')!,
)
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="CLAIM FEEDBACK / 11"
            en="YOUR APPLICATION"
            title="跟进认领申请"
            description="申请、材料验证与管理资格分别反馈，清楚了解下一步。"
        />
        <div class="pill-tabs" aria-label="申请反馈状态样张">
            <button
                v-for="s in states"
                :key="s.id"
                type="button"
                :class="{ 'is-active': s.id === state.id }"
                :aria-pressed="s.id === state.id"
                @click="router.replace({ query: { status: s.id } })"
            >
                {{ s.name }}
            </button>
        </div>
        <div class="detail-layout">
            <aside class="profile-panel dark-panel">
                <span class="eyebrow">APPLICATION / SAMPLE</span>
                <h2>陈予安的门户认领</h2>
                <span class="tag">{{ state.name }} · 固定样例</span>
                <dl class="summary-list">
                    <div>
                        <dt>申请标识</dt>
                        <dd class="mono">DEMO-C002</dd>
                    </div>
                    <div>
                        <dt>目标档案</dt>
                        <dd>陈予安 / S002</dd>
                    </div>
                    <div>
                        <dt>申请时间</dt>
                        <dd>2026-11-01T00:00:00Z</dd>
                    </div>
                </dl>
                <p>本页只展示申请反馈设计，不代表你的实际身份、申请或权限。</p>
            </aside>
            <section class="content-panel">
                <span class="eyebrow">REVIEW PROGRESS</span>
                <h2>{{ state.name }}</h2>
                <div v-if="special" class="notice" role="status">{{ special }}</div>
                <ol v-else class="timeline">
                    <li class="is-done"><strong>申请接收</strong><span>固定样例，非实际提交</span></li>
                    <li :class="{ 'is-done': state.id !== 'pending' }">
                        <strong>身份材料核验</strong
                        ><span>{{
                            state.id === 'pending'
                                ? '等待人工核对材料清晰度、有效性与一致性'
                                : '核验结果与审核依据留存于申请记录'
                        }}</span>
                    </li>
                    <li :class="{ 'is-done': state.id !== 'pending' }">
                        <strong>人工审核</strong
                        ><span>{{
                            state.id === 'pending'
                                ? '尚未作出决定，不具备管理资格'
                                : state.id === 'rejected'
                                  ? '驳回：样例材料的机构信息与目标档案不一致'
                                  : '通过样例：材料信息与目标档案一致'
                        }}</span>
                    </li>
                    <li v-if="state.id === 'revoked'" class="is-done">
                        <strong>资格撤销</strong
                        ><span>撤销依据：固定样例中的身份信息发生冲突。原授权失效，需重新核验。</span>
                    </li>
                </ol>
                <div class="notice">
                    <strong>{{
                        state.id === 'approved'
                            ? '审核通过后仅管理授权范围'
                            : state.id === 'rejected'
                              ? '补齐材料后提交新申请'
                              : state.id === 'revoked'
                                ? '资格撤销后停止所有维护操作'
                                : '等待审核期间可以浏览公开档案'
                    }}</strong>
                    <p>
                        {{
                            state.id === 'rejected'
                                ? '原申请与驳回依据保留，不覆盖历史记录。'
                                : '此处切换样例状态不会改变门户认领状态或授予任何权限。'
                        }}
                    </p>
                </div>
                <div class="button-row">
                    <ActionButton
                        v-if="state.id === 'rejected' || state.id === 'revoked'"
                        text="查看新申请表单"
                        to="/claim?scholar=S002"
                        size="sm"
                    /><ActionButton text="查看目标门户" to="/scholars/S002" size="sm" />
                </div>
            </section>
        </div>
    </div>
</template>
