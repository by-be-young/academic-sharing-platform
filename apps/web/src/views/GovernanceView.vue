<script setup lang="ts">
import MethodHelp from '@/components/MethodHelp.vue'
import { computed, onMounted, ref, watch } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import Segmented from '@/components/Segmented.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkEmpty from '@/components/WorkEmpty.vue'
import WorkPanel from '@/components/WorkPanel.vue'
import type { SegmentedOption } from '@/components/ui-types'
import * as api from '@/api/workbench'
import { ApiError, session } from '@/api/client'
import { hasPermission } from '@/api/permissions'
import { useTask } from '@/api/task'

/**
 * 数据治理：左侧治理队列，右侧核对候选对比、影响三环与审计回执。
 * 预览固定对象版本，执行只提交 previewId 与 version，不重放旧预览。
 */
const { busy, failed, message, error, run } = useTask()
/** 访客只展示访问门禁，不读取治理队列；无 data:govern 权限时直接提示无权限，不渲染治理表单。 */
const signedIn = Boolean(session.accessToken)
const forbidden = ref(signedIn && !hasPermission('data:govern'))
async function act(job: () => Promise<void>) {
    await run(job)
    if (error.value instanceof ApiError && error.value.status === 403) forbidden.value = true
}

const page = ref(1), total = ref(0), rows = ref<api.GovernanceItem[]>([])
const item = ref<api.GovernanceItem>()
const action = ref<api.GovernanceChange['action']>('merge')
const target = ref(''), reason = ref('')
const preview = ref<api.GovernancePreview>()
const execution = ref<api.GovernanceExecution>()

const statusVisual = {
    pending: { label: '待处理', tone: 'signal' as const, icon: 'clock' as const },
    applied: { label: '已执行', tone: 'success' as const, icon: 'check' as const },
    rejected: { label: '已驳回', tone: 'danger' as const, icon: 'close' as const },
}

const actionLabel: Record<api.GovernanceChange['action'], string> = {
    merge: '合并',
    correct: '更正',
    restore: '恢复',
}

const actionOptions: SegmentedOption[] = [
    { value: 'merge', label: '合并' },
    { value: 'correct', label: '更正' },
    { value: 'restore', label: '恢复' },
]

/** 预览固定绑定当时的动作、目标与理由；任一字段改动后需要重新预览才能执行。 */
watch([action, target, reason], () => {
    if (!preview.value && !execution.value) return
    preview.value = undefined
    execution.value = undefined
})

const RING_CIRCUMFERENCE = 2 * Math.PI * 26
const ringMax = computed(() => {
    const value = preview.value
    if (!value) return 1
    return Math.max(1, value.affectedOutputs, value.affectedScholars, value.affectedSearch)
})

function ringDash(value: number): number {
    return Math.max(0, Math.min(1, value / ringMax.value)) * RING_CIRCUMFERENCE
}

const hasDiff = computed(() => {
    const before = preview.value, after = execution.value
    if (!before || !after) return false
    return before.affectedIds.join('|') !== after.affectedIds.join('|')
})

async function refresh(next: number) {
    rows.value = []
    const data = await api.listGovernanceItems({ page: next, size: 20 })
    rows.value = data.items
    total.value = data.total
    page.value = data.page
}
function load(next: number) {
    if (forbidden.value) return
    void act(() => refresh(next))
}
onMounted(() => {
    if (signedIn && !forbidden.value) load(1)
})

function pick(row: api.GovernanceItem) {
    item.value = row
    action.value = 'merge'
    target.value = ''
    reason.value = ''
    preview.value = undefined
    execution.value = undefined
}
function check() {
    act(async () => {
        if (!item.value) return
        preview.value = await api.previewGovernance(item.value.id, {
            version: item.value.version,
            action: action.value,
            reason: reason.value,
            targetId: action.value === 'merge' ? target.value || null : null,
        })
        execution.value = undefined
    })
}
function execute() {
    act(async () => {
        if (!item.value || !preview.value) return
        execution.value = await api.executeGovernance(item.value.id, {
            previewId: preview.value.previewId,
            version: preview.value.version,
        })
        const before = preview.value.affectedIds.join('|')
        const after = execution.value.affectedIds.join('|')
        message.value = before === after
            ? `执行完成，审计号 ${execution.value.auditId}`
            : `执行完成 · 影响对象有差异，审计号 ${execution.value.auditId}`
    })
}
</script>

<template>
    <WorkPanel
        admin
        title="数据治理"
        icon="network"
        code="ADMIN / GOVERNANCE"
        :busy="busy"
        :failed="failed"
        :message="message"
        :page="page"
        :total="total"
        :guest="!signedIn"
        :forbidden="forbidden"
        forbidden-text="当前账号没有「数据治理」权限。如需查看治理队列并执行变更，请联系管理员授予 data:govern 权限。"
        gate-text="登录并具备数据治理权限后，可查看治理队列、核对影响范围并执行变更。"
        @load="load"
    >
        <template #method><MethodHelp topic="governance" /></template>
        <WorkEmpty
            v-if="!busy && !failed && !rows.length"
            icon="network"
            title="治理队列为空"
            description="重复、争议或待更正的档案会进入这里；选择治理项后可核对差异、预览影响范围并执行变更。"
            action-label="刷新队列"
            action-icon="refresh"
            @action="load(1)"
        />

        <div v-else-if="rows.length || busy" class="wb-govern-layout">
            <section class="wb-govern-queue" aria-label="治理队列">
                <article
                    v-for="row in rows"
                    :key="row.id"
                    class="wb-govern-row"
                    :class="{ 'is-open': item?.id === row.id }"
                >
                    <div class="wb-govern-row-head">
                        <StatusBadge
                            :label="statusVisual[row.status].label"
                            :tone="statusVisual[row.status].tone"
                            :icon="statusVisual[row.status].icon"
                        />
                        <span class="wb-tag is-muted">{{ row.kind }}</span>
                        <span class="wb-govern-ver">v{{ row.version }}</span>
                    </div>
                    <div class="wb-govern-row-head">
                        <span class="wb-subhead"><Icon name="link" :size="13" aria-hidden="true" />对象</span>
                        <span class="wb-govern-obj">{{ row.objectId }}</span>
                    </div>
                    <p v-if="row.evidence" class="wb-govern-evidence">
                        {{ row.evidence.kind }} · {{ row.evidence.referenceId }} — {{ row.evidence.summary }}
                    </p>
                    <div class="wb-action-row">
                        <ActionButton text="核对治理项" @click="pick(row)" />
                    </div>
                </article>
            </section>

            <section v-if="!item" class="wb-govern-detail">
                <WorkEmpty
                    icon="grid"
                    title="选择一项治理任务"
                    description="从左侧队列选择治理项，查看当前档案与拟执行变更的对比。"
                />
            </section>

            <section v-else class="wb-govern-detail" aria-label="治理核对与执行">
                <h2>核对与执行</h2>
                <div class="wb-action-row">
                    <StatusBadge
                        :label="statusVisual[item.status].label"
                        :tone="statusVisual[item.status].tone"
                        :icon="statusVisual[item.status].icon"
                    />
                    <span class="wb-tag">{{ item.kind }}</span>
                    <span class="wb-tag is-muted mono">v{{ item.version }}</span>
                </div>

                <div class="wb-compare">
                    <div class="wb-compare-card">
                        <span class="wb-compare-cap"><Icon name="archive" :size="13" aria-hidden="true" />当前档案</span>
                        <p class="wb-compare-val mono">{{ item.objectId }}</p>
                        <p class="wb-compare-sub">
                            版本 v{{ item.version }}
                            <template v-if="item.evidence"> · {{ item.evidence.summary }}</template>
                        </p>
                    </div>
                    <span class="wb-compare-arrow" aria-hidden="true"><Icon name="forward" :size="16" /></span>
                    <div class="wb-compare-card is-after">
                        <span class="wb-compare-cap"><Icon name="edit" :size="13" aria-hidden="true" />拟执行变更</span>
                        <p class="wb-compare-val">{{ actionLabel[action] }}{{ action === 'merge' && target ? ` → ${target}` : '' }}</p>
                        <p class="wb-compare-sub">{{ reason || '等待填写执行理由' }}</p>
                    </div>
                </div>

                <form class="wb-form-card wb-govern-form" @submit.prevent="check">
                    <div class="wb-govern-form-grid">
                        <div class="wb-field">
                            <span class="wb-field-cap">治理动作</span>
                            <Segmented
                                :model-value="action"
                                :options="actionOptions"
                                label="治理动作"
                                block
                                @update:model-value="(value) => (action = value as api.GovernanceChange['action'])"
                            />
                        </div>
                        <div v-if="action === 'merge'" class="wb-field">
                            <span class="wb-field-cap">目标对象编号</span>
                            <input v-model.trim="target" required aria-label="目标对象编号" placeholder="并入的目标对象编号" />
                        </div>
                        <div class="wb-field">
                            <span class="wb-field-cap">执行理由</span>
                            <input v-model.trim="reason" required aria-label="执行理由" placeholder="填写治理依据" />
                        </div>
                    </div>
                    <div class="wb-form-actions">
                        <ActionButton type="submit" variant="signal" text="预览影响" />
                    </div>
                </form>

                <div v-if="preview" class="wb-preview-box">
                    <div class="wb-preview-head">
                        <span class="wb-subhead"><Icon name="eye" :size="14" aria-hidden="true" />影响预览</span>
                        <span class="wb-tag is-muted mono">预览号 {{ preview.previewId }}</span>
                        <span class="wb-tag mono">v{{ preview.version }}</span>
                    </div>
                    <div class="wb-effect-rings">
                        <div class="wb-ring-stat">
                            <div class="wb-ring-visual">
                                <svg class="wb-ring-svg" viewBox="0 0 64 64" aria-hidden="true">
                                    <circle class="wb-ring-track" cx="32" cy="32" r="26" />
                                    <circle
                                        class="wb-ring-fill"
                                        cx="32"
                                        cy="32"
                                        r="26"
                                        :stroke-dasharray="`${ringDash(preview.affectedOutputs)} ${RING_CIRCUMFERENCE}`"
                                    />
                                </svg>
                                <strong class="wb-ring-num">{{ preview.affectedOutputs }}</strong>
                            </div>
                            <span class="wb-ring-label">影响成果</span>
                        </div>
                        <div class="wb-ring-stat">
                            <div class="wb-ring-visual">
                                <svg class="wb-ring-svg" viewBox="0 0 64 64" aria-hidden="true">
                                    <circle class="wb-ring-track" cx="32" cy="32" r="26" />
                                    <circle
                                        class="wb-ring-fill"
                                        cx="32"
                                        cy="32"
                                        r="26"
                                        :stroke-dasharray="`${ringDash(preview.affectedScholars)} ${RING_CIRCUMFERENCE}`"
                                    />
                                </svg>
                                <strong class="wb-ring-num">{{ preview.affectedScholars }}</strong>
                            </div>
                            <span class="wb-ring-label">影响学者</span>
                        </div>
                        <div class="wb-ring-stat">
                            <div class="wb-ring-visual">
                                <svg class="wb-ring-svg" viewBox="0 0 64 64" aria-hidden="true">
                                    <circle class="wb-ring-track" cx="32" cy="32" r="26" />
                                    <circle
                                        class="wb-ring-fill"
                                        cx="32"
                                        cy="32"
                                        r="26"
                                        :stroke-dasharray="`${ringDash(preview.affectedSearch)} ${RING_CIRCUMFERENCE}`"
                                    />
                                </svg>
                                <strong class="wb-ring-num">{{ preview.affectedSearch }}</strong>
                            </div>
                            <span class="wb-ring-label">影响检索</span>
                        </div>
                    </div>
                    <ul v-if="preview.affectedIds.length" class="wb-tag-row">
                        <li v-for="id in preview.affectedIds" :key="id" class="wb-tag mono">{{ id }}</li>
                    </ul>
                    <div class="wb-action-row">
                        <ActionButton text="确认执行" variant="signal" icon="✓" @click="execute" />
                    </div>
                </div>

                <div
                    v-if="execution"
                    class="wb-receipt-card"
                    :class="{ 'is-diff': hasDiff }"
                    role="status"
                >
                    <span class="wb-receipt-card-glyph" aria-hidden="true">
                        <Icon :name="hasDiff ? 'warning' : 'success'" :size="18" />
                    </span>
                    <div class="wb-receipt-card-text">
                        <strong>审计号 {{ execution.auditId }} · v{{ execution.version }}</strong>
                        <span>
                            {{ hasDiff ? '影响对象有差异，请按审计号核查。' : '已按预览版本执行。' }}
                            实际影响 {{ execution.affectedIds.join('、') || '无' }}
                        </span>
                    </div>
                </div>
            </section>
        </div>
    </WorkPanel>
</template>