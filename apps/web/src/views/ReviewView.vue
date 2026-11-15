<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import AdminNav from '@/components/AdminNav.vue'
import ActionButton from '@/components/ActionButton.vue'
interface Review {
    id: string
    name: string
    institution: string
    status: '待审核' | '已通过' | '已驳回'
    submitted: string
    reason?: string
}
const applications = ref<Review[]>([
    {
        id: 'CLM-DEMO-01',
        name: '陈予安',
        institution: '示例研究院 · 数据科学中心',
        status: '待审核',
        submitted: '2026-11-14T07:20:00Z',
    },
    {
        id: 'CLM-DEMO-02',
        name: '沈序',
        institution: '示例大学 · 材料学院',
        status: '待审核',
        submitted: '2026-11-13T09:30:00Z',
    },
    {
        id: 'CLM-DEMO-03',
        name: '林知远',
        institution: '示例大学 · 计算机学院',
        status: '已通过',
        submitted: '2026-11-12T10:00:00Z',
        reason: '样例：三项材料核验均通过。',
    },
    {
        id: 'CLM-DEMO-04',
        name: '周以宁',
        institution: '示例大学 · 数学学院',
        status: '已驳回',
        submitted: '2026-11-11T08:00:00Z',
        reason: '样例：材料中的机构与目标档案不一致，请核实后新建申请。',
    },
])
const selectedId = ref('CLM-DEMO-01')
const selected = computed(() => applications.value.find((a) => a.id === selectedId.value))
const filter = ref('全部')
const visible = computed(() =>
    applications.value.filter((a) => filter.value === '全部' || a.status === filter.value),
)
const reviewContext = ref('authorized')
const checks = ref<string[]>([])
const reason = ref('')
const feedback = ref('')
const error = ref('')
const selection = (id: string): void => {
    selectedId.value = id
    checks.value = []
    reason.value = ''
    feedback.value = ''
    error.value = ''
}
watch(filter, () => selection(visible.value[0]?.id ?? ''))
/** 此处只预览审核反馈；不修改门户样例、不生成真实授权或审计记录。 */
function review(approved: boolean): void {
    if (!selected.value || selected.value.status !== '待审核') return
    if (reviewContext.value !== 'authorized') {
        error.value =
            reviewContext.value === 'self'
                ? '申请人不能审核自己的申请，请转交其他授权审核人。'
                : '该申请状态已发生变化，请刷新并重新核对；本次操作未执行。'
        return
    }
    if (approved && checks.value.length !== 3) {
        error.value = '通过前请逐项核对：清晰、有效、一致。'
        return
    }
    if (!reason.value.trim()) {
        error.value = '请填写审核依据；驳回时必须给出具体理由。'
        return
    }
    selected.value.status = approved ? '已通过' : '已驳回'
    selected.value.reason = reason.value.trim()
    feedback.value = approved
        ? '本地预览：审核结果为通过。没有授予实际门户权限。'
        : '本地预览：审核结果为驳回。真实流程应展示理由，并以新申请关联原申请。'
    error.value = ''
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="WORKSPACE / 07"
            en="CLAIM REVIEW"
            title="认领审核"
            description="核对材料，记录依据，让每一次身份确认有迹可循。"
        /><AdminNav />
        <div class="admin-metrics">
            <div v-for="status in ['全部', '待审核', '已通过', '已驳回']" :key="status">
                <span>{{ status === '全部' ? '全部样例申请' : status }}</span><strong class="mono">{{
                    String(
                        status === '全部'
                            ? applications.length
                            : applications.filter((a) => a.status === status).length,
                    ).padStart(2, '0')
                }}</strong>
            </div>
        </div>
        <div class="pill-tabs" aria-label="申请状态">
            <button
                v-for="status in ['全部', '待审核', '已通过', '已驳回']"
                :key="status"
                :class="{ 'is-active': filter === status }"
                type="button"
                :aria-pressed="filter === status"
                @click="filter = status"
            >
                {{ status }}
            </button>
        </div>
        <div class="queue-layout">
            <section class="queue-list" aria-label="认领申请列表">
                <button
                    v-for="application in visible"
                    :key="application.id"
                    class="queue-item"
                    :class="{ 'is-selected': selectedId === application.id }"
                    :aria-pressed="selectedId === application.id"
                    type="button"
                    @click="selection(application.id)"
                >
                    <div class="record-meta">
                        <span class="mono">{{ application.id }}</span><span>{{ application.status }}</span>
                    </div>
                    <strong>{{ application.name }} · 门户认领</strong
                    ><small>{{ application.institution }}</small
                    ><time>{{ application.submitted }}</time>
                </button>
                <div v-if="!visible.length" class="empty-state"><h3>该状态下暂无申请</h3></div>
            </section>
            <section v-if="selected" class="queue-detail">
                <div class="eyebrow">APPLICATION / {{ selected.id }}</div>
                <label for="review-context">审核边界样张</label
                ><select id="review-context" v-model="reviewContext">
                    <option value="authorized">授权审核人</option>
                    <option value="self">申请人尝试自审</option>
                    <option value="conflict">申请状态已变化</option>
                </select>
                <div class="heading-line">
                    <h2>{{ selected.name }}的认领申请</h2>
                    <span class="tag">{{ selected.status }}</span>
                </div>
                <dl class="summary-list">
                    <div>
                        <dt>目标机构</dt>
                        <dd>{{ selected.institution }}</dd>
                    </div>
                    <div>
                        <dt>申请人标识</dt>
                        <dd class="mono">SAMPLE-APPLICANT / {{ selected.id }}</dd>
                    </div>
                    <div>
                        <dt>样例提交时间</dt>
                        <dd>
                            <time>{{ selected.submitted }}</time>
                        </dd>
                    </div>
                </dl>
                <div class="evidence-preview">
                    <span class="mono">PDF / SAMPLE ONLY</span><strong>身份说明-虚构样例.pdf</strong>
                    <p>这里展示材料占位。没有真实文件或个人身份信息。</p>
                </div>
                <template v-if="selected.status === '待审核'"
                    ><fieldset class="review-checks">
                        <legend>材料核验清单</legend>
                        <label v-for="check in ['清晰', '有效', '一致']" :key="check" class="checkbox-row"
                            ><input v-model="checks" type="checkbox" :value="check" /><span
                                >{{ check
                                }}<small>{{
                                    check === '清晰'
                                        ? '材料文字与关键内容可辨识'
                                        : check === '有效'
                                          ? '材料能够支持身份核验'
                                          : '材料与目标学者档案相符'
                                }}</small></span
                            ></label
                        >
                    </fieldset>
                    <label for="review-reason">审核依据 / 驳回理由</label
                    ><textarea
                        id="review-reason"
                        v-model="reason"
                        rows="3"
                        placeholder="记录核验依据，或说明需要修正的问题" />
                    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
                    <div class="form-actions">
                        <ActionButton text="预览驳回" size="sm" @click="review(false)" /><ActionButton
                            text="预览通过"
                            size="sm"
                            variant="signal"
                            @click="review(true)"
                        /></div
                ></template>
                <div v-else class="notice">
                    <strong>审核依据 / 驳回理由</strong>
                    <p>{{ selected.reason }}</p>
                    <p v-if="selected.status === '已驳回'">
                        重新申请需新建申请，并关联原申请，不复用原记录。
                    </p>
                </div>
                <p v-if="feedback" class="notice" role="status">{{ feedback }}</p>
                <p class="fine-print">
                    真实审核需校验审核权限与自审回避、拒绝重复或并发审核，并记录审计。本页仅展示反馈样式。
                </p>
            </section>
        </div>
    </div>
</template>
