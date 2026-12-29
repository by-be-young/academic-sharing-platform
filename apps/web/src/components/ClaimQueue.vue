<script setup lang="ts">
import { computed, onBeforeUnmount, ref, onMounted, watch } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import Segmented from '@/components/Segmented.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkEmpty from '@/components/WorkEmpty.vue'
import WorkPanel from '@/components/WorkPanel.vue'
import type { IconName } from '@/components/icons'
import type { SegmentedOption, StatusTone } from '@/components/ui-types'
import * as api from '@/api/workbench'
import { ApiError, session } from '@/api/client'
import { formatAsOf } from '@/api/format'
import { hasPermission } from '@/api/permissions'
import { download, upload, useTask } from '@/api/task'

/**
 * 申请人与审核人共用的认领队列：申请与申诉两类记录分区，
 * 列表行保留「查看详情」为首个操作按钮，详情在行内展开，审核以三项核对开关组把关。
 */
const { busy, failed, message, error, run } = useTask()
/** 访客只展示访问门禁，不发起鉴权列表请求；登录后回跳并重新挂载时读取真实队列。 */
const signedIn = Boolean(session.accessToken)

/** 申请人和审核人使用各自的列表与详情接口，申诉与原申请分别绑定版本。 */
const props = defineProps<{ review: boolean }>()
/** 审核队列要求 claim:review；缺少权限时直接提示无权限，不渲染筛选与审核表单。 */
const forbidden = ref(signedIn && props.review && !hasPermission('claim:review'))
async function act(job: () => Promise<void>) {
    await run(job)
    if (error.value instanceof ApiError && error.value.status === 403) forbidden.value = true
}
const appeals = ref(false), page = ref(1), total = ref(0)
type Entry = api.Claim | api.ClaimAppeal
const rows = ref<Entry[]>([]), selected = ref<Entry>(), detail = ref<api.ClaimDetail>()
const reason = ref(''), picked = ref<File | null>(null)
const clear = ref(false), valid = ref(false), consistent = ref(false)

interface StateVisual {
    label: string
    tone: StatusTone
    icon: IconName
}

const claimStates: Record<api.Claim['status'], StateVisual> = {
    submitted: { label: '已提交', tone: 'info', icon: 'clock' },
    verifying: { label: '验证中', tone: 'info', icon: 'refresh' },
    pending_conditions: { label: '待补件', tone: 'signal', icon: 'claim' },
    pending_review: { label: '待审核', tone: 'signal', icon: 'clock' },
    approved: { label: '已通过', tone: 'success', icon: 'check' },
    rejected: { label: '已驳回', tone: 'danger', icon: 'close' },
    expired: { label: '已过期', tone: 'neutral', icon: 'clock' },
}

const appealStates: Record<api.ClaimAppeal['status'], StateVisual> = {
    pending_review: { label: '待审核', tone: 'signal', icon: 'clock' },
    approved: { label: '已通过', tone: 'success', icon: 'check' },
    rejected: { label: '已驳回', tone: 'danger', icon: 'close' },
}

const tabOptions: SegmentedOption[] = [
    { value: 'claims', label: '认领申请', icon: 'claim' },
    { value: 'appeals', label: '申诉记录', icon: 'quote' },
]

function statusOf(row: Entry): StateVisual {
    return 'claimId' in row ? appealStates[row.status] : claimStates[row.status]
}

function isAppeal(row: Entry): row is api.ClaimAppeal {
    return 'claimId' in row
}

const evidenceIds = computed<string[]>(() => {
    const row = selected.value
    if (!row) return []
    return isAppeal(row) ? row.evidenceIds : (detail.value?.evidence.map((item) => item.id) ?? [])
})

function evidenceMeta(id: string): string {
    const item = detail.value?.evidence.find((entry) => entry.id === id)
    if (!item) return '证明文件 · 经网关鉴权下载'
    const size = item.sizeBytes >= 1024 * 1024
        ? `${(item.sizeBytes / (1024 * 1024)).toFixed(1)} MB`
        : `${Math.max(1, Math.round(item.sizeBytes / 1024))} KB`
    return `${item.mediaType} · ${size}`
}

async function refresh(next: number) {
    const list = appeals.value
        ? props.review ? api.listClaimAppealsForReview : api.listMyClaimAppeals
        : props.review ? api.listClaimsForReview : api.listMyClaims
    selected.value = undefined
    rows.value = []
    total.value = 0
    const result = await list({ page: next, size: 20 })
    rows.value = result.items
    page.value = result.page
    total.value = result.total
}
function load(next: number) {
    if (forbidden.value) return
    void act(() => refresh(next))
}
onMounted(() => {
    if (signedIn && !forbidden.value) load(1)
})
function switchTab(value: string) {
    const next = value === 'appeals'
    if (next === appeals.value) return
    appeals.value = next
    load(1)
}
function open(row: Entry) {
    act(async () => {
        selected.value = undefined
        detail.value = isAppeal(row) ? undefined
            : await (props.review ? api.getClaimForReview : api.getMyClaim)(row.id)
        selected.value = detail.value ?? row
        reason.value = ''
        picked.value = null
        clear.value = valid.value = consistent.value = false
    })
}
function decide(row: Entry, decision: api.ClaimReview['decision']) {
    act(async () => {
        const review = appeals.value ? api.reviewClaimAppeal : api.reviewClaim
        await review(row.id, {
            decision,
            reason: reason.value,
            version: row.version,
            checkClear: clear.value,
            checkValid: valid.value,
            checkConsistent: consistent.value,
        })
        await refresh(page.value)
        message.value = '审核结果已提交'
    })
}
/** 表单位于记录列表的 v-for 内，模板 ref 会收集为数组，改用 change 事件直接记录选中的单个文件。 */
function onPick(event: Event) {
    picked.value = (event.target as HTMLInputElement).files?.[0] ?? null
}

function supplement(row: Entry) {
    act(async () => {
        if (!picked.value) throw new Error('请选择一份证明材料')
        const evidenceIds = await upload([picked.value])
        const version = row.version
        if (row.status === 'rejected') await api.requestClaimAppeal(row.id, { version, reason: reason.value, evidenceIds })
        else await api.supplementClaimEvidence(row.id, { version, evidenceIds })
        await refresh(page.value)
        message.value = '已提交，请查看最新进度'
    })
}

interface EmptyCopy {
    title: string
    description: string
    actionLabel: string
    actionIcon: IconName
}

const emptyCopy = computed<EmptyCopy>(() => {
    if (props.review) {
        return appeals.value
            ? {
                title: '暂无待审核申诉',
                description: '被驳回的认领申请提交申诉后会进入这里，等待复核。',
                actionLabel: '刷新队列',
                actionIcon: 'refresh',
            }
            : {
                title: '暂无待审核申请',
                description: '新的认领申请与补件提交后会进入队列；审核前请核对材料清晰、有效与身份一致。',
                actionLabel: '刷新队列',
                actionIcon: 'refresh',
            }
    }
    if (appeals.value) {
        return {
            title: '暂无申诉记录',
            description: '被驳回的认领申请可提交申诉，补充材料与复核结果会列在这里。',
            actionLabel: '查看认领申请',
            actionIcon: 'claim',
        }
    }
    return {
        title: '还没有认领申请',
        description: '从学者目录找到本人档案并提交认领材料后，审核进度和结论会在这里更新。',
        actionLabel: '查找学者档案',
        actionIcon: 'search',
    }
})

function emptyAction(): void {
    if (props.review) {
        load(1)
    } else if (appeals.value) {
        switchTab('claims')
    }
}

/** 从其他页面携带 previous 进入时保留原行为；切换实例时清理待上传文件 */
watch(() => props.review, () => { picked.value = null })
onBeforeUnmount(() => { picked.value = null })
</script>

<template>
    <WorkPanel
        :admin="review"
        :title="review ? '认领审核' : '申请反馈'"
        :icon="review ? 'check' : 'claim'"
        :code="review ? 'ADMIN / CLAIMS' : 'CLAIM / MINE'"
        :busy="busy"
        :failed="failed"
        :message="message"
        :page="page"
        :total="total"
        :guest="!signedIn"
        :forbidden="forbidden"
        :forbidden-text="review ? '当前账号没有「认领审核」权限。如需查看待审申请与申诉，请联系管理员授予 claim:review 权限。' : ''"
        :gate-text="review ? '登录并具备认领审核权限后，可查看待审申请与申诉并作出审核。' : '登录后可查看认领申请、补交材料与申诉进度。'"
        :gate-secondary-label="review ? '浏览公开成果' : '学者目录'"
        :gate-secondary-to="review ? '/archive/outputs' : '/archive/scholars'"
        @load="load"
    >
        <template #toolbar>
            <div class="wb-queue-tabs">
                <Segmented
                    :model-value="appeals ? 'appeals' : 'claims'"
                    :options="tabOptions"
                    label="记录类型"
                    size="sm"
                    @update:model-value="switchTab"
                />
                <span class="wb-queue-count">
                    <Icon name="rows" :size="15" aria-hidden="true" />
                    共 <strong class="mono">{{ total }}</strong> 条
                </span>
            </div>
        </template>

        <WorkEmpty
            v-if="!busy && !failed && !rows.length"
            :icon="appeals ? 'quote' : 'claim'"
            :title="emptyCopy.title"
            :description="emptyCopy.description"
            :action-label="emptyCopy.actionLabel"
            :action-icon="emptyCopy.actionIcon"
            :action-to="!review && !appeals ? '/archive/scholars' : undefined"
            @action="emptyAction"
        />

        <div class="wb-queue">
            <article
                v-for="row in rows"
                :key="row.id"
                class="wb-claim-card"
                :class="{ 'is-open': selected?.id === row.id }"
            >
                <button
                    type="button"
                    class="wb-claim-row"
                    :aria-expanded="selected?.id === row.id"
                    @click="open(row)"
                >
                    <span class="wb-claim-row-main">
                        <StatusBadge
                            :label="statusOf(row).label"
                            :tone="statusOf(row).tone"
                            :icon="statusOf(row).icon"
                        />
                        <strong class="wb-claim-id">{{ row.id }}</strong>
                        <span v-if="isAppeal(row)" class="wb-tag">
                            <Icon name="link" :size="13" aria-hidden="true" />原申请 {{ row.claimId }}
                        </span>
                        <span v-if="!isAppeal(row) && row.queueState === 'held'" class="wb-tag is-signal">
                            <Icon name="locked" :size="13" aria-hidden="true" />挂起
                        </span>
                        <span class="wb-claim-time">
                            <Icon name="calendar" :size="13" aria-hidden="true" />{{ formatAsOf(row.submittedAt) }}
                        </span>
                    </span>
                    <span class="wb-claim-go">
                        <span>查看详情</span>
                        <Icon name="forward" :size="15" aria-hidden="true" />
                    </span>
                </button>

                <div v-if="selected?.id === row.id" class="wb-claim-detail">
                    <template v-if="detail">
                        <div class="wb-detail-grid">
                            <div class="wb-kv">
                                <span class="wb-kv-cap"><Icon name="user" :size="13" aria-hidden="true" />学者</span>
                                <span class="wb-kv-val is-mono">{{ detail.scholarId }}</span>
                            </div>
                            <div class="wb-kv">
                                <span class="wb-kv-cap"><Icon name="id-card" :size="13" aria-hidden="true" />申请人</span>
                                <span class="wb-kv-val">{{ detail.applicantName }}</span>
                            </div>
                            <div class="wb-kv">
                                <span class="wb-kv-cap"><Icon name="building" :size="13" aria-hidden="true" />机构</span>
                                <span class="wb-kv-val">{{ detail.institution || '未填写' }}</span>
                            </div>
                            <div class="wb-kv">
                                <span class="wb-kv-cap"><Icon name="mail" :size="13" aria-hidden="true" />联系邮箱</span>
                                <span class="wb-kv-val">{{ detail.contactEmail }}</span>
                            </div>
                            </div>

                        <p v-if="detail.previousApplicationId" class="wb-inline-note">
                            <Icon name="link" :size="14" aria-hidden="true" />
                            <span>上次申请 <strong class="mono">{{ detail.previousApplicationId }}</strong></span>
                        </p>

                        <p class="wb-quote">{{ detail.statement || '未填写申请陈述' }}</p>

                        <template v-if="detail.missingConditions.length">
                            <p class="wb-subhead">
                                <Icon name="warning" :size="14" aria-hidden="true" />待补条件
                            </p>
                            <ul class="wb-tag-row">
                                <li v-for="item in detail.missingConditions" :key="item" class="wb-tag is-signal">{{ item }}</li>
                            </ul>
                        </template>

                        <template v-if="detail.selectedOutputIds.length">
                            <p class="wb-subhead">
                                <Icon name="paper" :size="14" aria-hidden="true" />关联成果
                            </p>
                            <ul class="wb-tag-row">
                                <li v-for="id in detail.selectedOutputIds" :key="id" class="wb-tag">
                                    <span class="mono">{{ id }}</span>
                                </li>
                            </ul>
                        </template>
                    </template>

                    <p v-if="isAppeal(selected)" class="wb-quote">
                        原申请 <span class="mono">{{ selected.claimId }}</span> · {{ selected.reason }}
                    </p>
                    <p v-if="selected.reviewReason" class="wb-kv">
                        <span class="wb-kv-cap"><Icon name="quote" :size="13" aria-hidden="true" />审核意见</span>
                        <span class="wb-kv-val">{{ selected.reviewReason }}</span>
                    </p>

                    <ActionButton
                        v-if="!review && detail?.status === 'rejected'"
                        text="重新申请"
                        :to="`/claim?scholar=${encodeURIComponent(detail.scholarId)}&previous=${encodeURIComponent(detail.id)}`"
                    />

                    <template v-if="evidenceIds.length">
                        <p class="wb-subhead">
                            <Icon name="file" :size="14" aria-hidden="true" />证明材料 · {{ evidenceIds.length }} 件
                        </p>
                        <div class="wb-evidence-grid">
                            <div v-for="id in evidenceIds" :key="id" class="wb-evidence-card">
                                <span class="wb-evidence-glyph" aria-hidden="true"><Icon name="file" :size="18" /></span>
                                <span class="wb-evidence-text">
                                    <strong>{{ id }}</strong>
                                    <span>{{ evidenceMeta(id) }}</span>
                                </span>
                                <ActionButton
                                    :text="'下载材料 ' + id"
                                    size="xs"
                                    icon="↓"
                                    @click="run(() => download(id))"
                                />
                            </div>
                        </div>
                    </template>

                    <section
                        v-if="review && selected.status === 'pending_review' && detail?.queueState !== 'held'"
                        class="wb-panel-block is-review"
                    >
                        <h3>
                            <Icon name="check" :size="16" aria-hidden="true" />
                            核对与结论
                        </h3>
                        <div class="wb-check-list" role="group" aria-label="审核核对项">
                            <label class="checkbox-row wb-check">
                                <input v-model="clear" type="checkbox" />材料清晰
                            </label>
                            <label class="checkbox-row wb-check">
                                <input v-model="valid" type="checkbox" />证明有效
                            </label>
                            <label class="checkbox-row wb-check">
                                <input v-model="consistent" type="checkbox" />身份一致
                            </label>
                        </div>
                        <div class="wb-field">
                            <span class="wb-field-cap"><Icon name="quote" :size="13" aria-hidden="true" />审核依据</span>
                            <input v-model.trim="reason" aria-label="审核依据" placeholder="填写审核依据" />
                        </div>
                        <div class="wb-action-row">
                            <ActionButton
                                text="通过"
                                variant="signal"
                                icon="✓"
                                :disabled="!reason || !clear || !valid || !consistent"
                                @click="decide(selected, 'approve')"
                            />
                            <ActionButton
                                text="驳回"
                                icon="×"
                                :disabled="!reason"
                                @click="decide(selected, 'reject')"
                            />
                        </div>
                    </section>

                    <form
                        v-if="!review && !appeals && ['pending_conditions', 'rejected'].includes(selected.status)"
                        class="wb-panel-block"
                        @submit.prevent="supplement(selected)"
                    >
                        <h3>
                            <Icon :name="selected.status === 'rejected' ? 'quote' : 'upload'" :size="16" aria-hidden="true" />
                            {{ selected.status === 'rejected' ? '提交申诉' : '补充材料' }}
                        </h3>
                        <div v-if="selected.status === 'rejected'" class="wb-field">
                            <span class="wb-field-cap"><Icon name="quote" :size="13" aria-hidden="true" />申诉理由</span>
                            <input v-model.trim="reason" required aria-label="申诉理由" placeholder="说明驳回后的补充依据" />
                        </div>
                        <div class="wb-field">
                            <span class="wb-field-cap"><Icon name="upload" :size="13" aria-hidden="true" />新增证明材料（仅 1 份）</span>
                            <input
                                type="file"
                                required
                                accept=".pdf,.png,.jpg,.jpeg"
                                aria-label="新增证明材料"
                                @change="onPick"
                            />
                        </div>
                        <div class="wb-action-row">
                            <ActionButton
                                type="submit"
                                variant="signal"
                                :text="selected.status === 'rejected' ? '提交申诉' : '补交材料'"
                            />
                        </div>
                    </form>
                </div>
            </article>
        </div>
    </WorkPanel>
</template>