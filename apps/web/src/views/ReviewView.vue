<script setup lang="ts">
/**
 * 页面 08 认领审核：待审核申请队列、申请详情与人工审核，以及认领申诉审核。
 * 审核通过必须勾选清晰、有效、一致三项；驳回与申诉审核记录必填理由。审核由服务端校验权限、自审回避与版本。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import AdminNav from '@/components/AdminNav.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type { Claim, ClaimAppeal, ClaimAppealStatus, ClaimDetail, ClaimReview } from '@/api/contract'
import { formatAsOf } from '@/api/format'
import { appealStatusLabel, claimStatusLabel } from '@/api/labels'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'unauthorized' | 'forbidden' | 'notFound' | 'error'

const PAGE_SIZE = 20
const tab = ref<'claims' | 'appeals'>('claims')

const queueStatus = ref<LoadStatus>('idle')
const claims = ref<Claim[]>([])
const queueTotal = ref(0)
const queuePage = ref(1)
const queueError = ref<ReturnType<typeof toApiError> | null>(null)
const selectedId = ref('')
const detailStatus = ref<LoadStatus>('idle')
const detail = ref<ClaimDetail | null>(null)
const detailError = ref<ReturnType<typeof toApiError> | null>(null)
const checks = ref<string[]>([])
const reason = ref('')
const reviewSubmitting = ref(false)
const reviewError = ref('')
const reviewMessage = ref('')

const appealFilter = ref<ClaimAppealStatus | ''>('pending_review')
const appealsStatus = ref<LoadStatus>('idle')
const appeals = ref<ClaimAppeal[]>([])
const appealTotal = ref(0)
const appealPage = ref(1)
const appealsError = ref<ReturnType<typeof toApiError> | null>(null)
const selectedAppealId = ref('')
const selectedAppeal = computed(() => appeals.value.find((item) => item.id === selectedAppealId.value) ?? null)
const appealChecks = ref<string[]>([])
const appealReason = ref('')
const appealSubmitting = ref(false)
const appealError = ref('')
const appealMessage = ref('')
let appealKey: string | null = null

const evidenceViewing = ref('')
const evidenceMessage = ref('')

watch([appealChecks, appealReason], () => (appealKey = null), { deep: true })

const queueTotalPages = computed(() => Math.max(1, Math.ceil(queueTotal.value / PAGE_SIZE)))
const appealTotalPages = computed(() => Math.max(1, Math.ceil(appealTotal.value / PAGE_SIZE)))
const checksComplete = computed(() => checks.value.length === 3)
const appealChecksComplete = computed(() => appealChecks.value.length === 3)

function errorStatus(error: ReturnType<typeof toApiError>): LoadStatus {
    if (error.isUnauthorized) return 'unauthorized'
    if (error.isForbidden) return 'forbidden'
    if (error.isNotFound) return 'notFound'
    return 'error'
}

function errorMessage(errorValue: unknown, fallback: string): string {
    const error = toApiError(errorValue, fallback)
    const trace = error.traceId ? `（traceId: ${error.traceId}）` : ''
    if (error.isUnauthorized) return `请先登录并具备审核权限${trace}`
    if (error.isForbidden) return `无权执行该审核操作：${error.message}${trace}`
    if (error.isConflict) return `审核状态或版本已变化：${error.message}。请刷新后重试${trace}`
    if (error.status === 422) return `审核字段不满足契约：${error.message}${trace}`
    return `${error.message || fallback}${trace}`
}

async function loadQueue(): Promise<void> {
    queueStatus.value = 'loading'
    queueError.value = null
    try {
        const data = await api.listClaimsForReview({ page: queuePage.value, size: PAGE_SIZE })
        claims.value = Array.isArray(data.items) ? data.items : []
        queueTotal.value = Number.isFinite(data.total) ? data.total : 0
        queueStatus.value = 'ready'
        if (claims.value.length && !claims.value.some((item) => item.id === selectedId.value)) {
            await selectClaim(claims.value[0].id)
        } else if (claims.value.length) {
            await loadDetail(selectedId.value)
        } else {
            selectedId.value = ''
            detail.value = null
            detailStatus.value = 'idle'
        }
    } catch (error) {
        queueError.value = toApiError(error, '审核队列读取失败')
        queueStatus.value = errorStatus(queueError.value)
    }
}

async function loadDetail(id: string): Promise<void> {
    if (!id) {
        detailStatus.value = 'idle'
        detail.value = null
        return
    }
    detailStatus.value = 'loading'
    detailError.value = null
    try {
        detail.value = await api.getClaimForReview(id)
        detailStatus.value = 'ready'
    } catch (error) {
        detailError.value = toApiError(error, '审核详情读取失败')
        detailStatus.value = errorStatus(detailError.value)
    }
}

async function selectClaim(id: string): Promise<void> {
    selectedId.value = id
    checks.value = []
    reason.value = ''
    reviewError.value = ''
    reviewMessage.value = ''
    await loadDetail(id)
}

function changeQueuePage(next: number): void {
    if (next < 1 || next > queueTotalPages.value) return
    queuePage.value = next
    void loadQueue()
}

async function submitReview(decision: 'approve' | 'reject'): Promise<void> {
    if (reviewSubmitting.value || !detail.value || detail.value.status !== 'pending_review') return
    reviewError.value = ''
    reviewMessage.value = ''
    if (decision === 'approve' && !checksComplete.value) {
        reviewError.value = '通过前请逐项核对：清晰、有效、一致。'
        return
    }
    const text = reason.value.trim()
    if (!text) {
        reviewError.value = '请填写审核依据；驳回时必须给出具体理由。'
        return
    }
    reviewSubmitting.value = true
    try {
        const body: ClaimReview = {
            decision,
            reason: text,
            version: detail.value.version,
            checkClear: checks.value.includes('清晰'),
            checkValid: checks.value.includes('有效'),
            checkConsistent: checks.value.includes('一致'),
        }
        const result = await api.reviewClaim(detail.value.id, body)
        detail.value = {
            ...detail.value,
            status: result.status,
            version: result.version,
            reviewReason: result.reviewReason,
            reviewedAt: result.reviewedAt,
        }
        const position = claims.value.findIndex((item) => item.id === result.id)
        if (position >= 0) {
            claims.value = claims.value.filter((item) => item.id !== result.id)
            queueTotal.value = Math.max(0, queueTotal.value - 1)
            selectedId.value = claims.value[0]?.id ?? result.id
        }
        reviewMessage.value = `审核已提交：${claimStatusLabel(result.status)}，当前版本 ${result.version}。`
    } catch (error) {
        reviewError.value = errorMessage(error, '审核提交失败')
    } finally {
        reviewSubmitting.value = false
    }
}

async function loadAppeals(): Promise<void> {
    appealsStatus.value = 'loading'
    appealsError.value = null
    try {
        const data = await api.listClaimAppealsForReview({
            ...(appealFilter.value ? { status: appealFilter.value } : {}),
            page: appealPage.value,
            size: PAGE_SIZE,
        })
        appeals.value = Array.isArray(data.items) ? data.items : []
        appealTotal.value = Number.isFinite(data.total) ? data.total : 0
        appealsStatus.value = 'ready'
        if (!selectedAppeal.value) {
            selectedAppealId.value = appeals.value[0]?.id ?? ''
            resetAppealForm()
        }
    } catch (error) {
        appealsError.value = toApiError(error, '申诉队列读取失败')
        appealsStatus.value = errorStatus(appealsError.value)
    }
}

function resetAppealForm(): void {
    appealChecks.value = []
    appealReason.value = ''
    appealError.value = ''
    appealMessage.value = ''
    appealKey = null
}

function selectAppeal(id: string): void {
    selectedAppealId.value = id
    resetAppealForm()
}

function changeAppealPage(next: number): void {
    if (next < 1 || next > appealTotalPages.value) return
    appealPage.value = next
    void loadAppeals()
}

function applyAppealFilter(): void {
    appealPage.value = 1
    selectedAppealId.value = ''
    void loadAppeals()
}

async function submitAppealReview(decision: 'approve' | 'reject'): Promise<void> {
    if (appealSubmitting.value || !selectedAppeal.value || selectedAppeal.value.status !== 'pending_review') return
    appealError.value = ''
    appealMessage.value = ''
    if (decision === 'approve' && !appealChecksComplete.value) {
        appealError.value = '通过前请逐项核对：清晰、有效、一致。'
        return
    }
    const text = appealReason.value.trim()
    if (!text) {
        appealError.value = '请填写审核依据；驳回时必须给出具体理由。'
        return
    }
    appealSubmitting.value = true
    appealKey ??= newIdempotencyKey()
    try {
        const body: ClaimReview = {
            decision,
            reason: text,
            version: selectedAppeal.value.version,
            checkClear: appealChecks.value.includes('清晰'),
            checkValid: appealChecks.value.includes('有效'),
            checkConsistent: appealChecks.value.includes('一致'),
        }
        const result = await api.reviewClaimAppeal(selectedAppeal.value.id, body, appealKey)
        appealKey = null
        const index = appeals.value.findIndex((item) => item.id === result.id)
        if (index >= 0) {
            appeals.value[index] = result
            if (appealFilter.value === 'pending_review' && result.status !== 'pending_review') {
                appeals.value = appeals.value.filter((item) => item.id !== result.id)
                appealTotal.value = Math.max(0, appealTotal.value - 1)
                selectedAppealId.value = appeals.value[0]?.id ?? result.id
            }
        }
        appealMessage.value = `申诉审核已提交：${appealStatusLabel(result.status)}，当前版本 ${result.version}。`
    } catch (error) {
        appealError.value = errorMessage(error, '申诉审核提交失败')
    } finally {
        appealSubmitting.value = false
    }
}

async function viewEvidence(id: string): Promise<void> {
    evidenceViewing.value = id
    evidenceMessage.value = ''
    try {
        const file = await api.downloadClaimEvidence(id)
        if (typeof URL !== 'undefined' && typeof URL.createObjectURL === 'function') {
            window.open(URL.createObjectURL(file.blob), '_blank', 'noopener,noreferrer')
            evidenceMessage.value = `已打开材料 #${id}（${file.contentType}）。`
        } else {
            evidenceMessage.value = `已读取材料 #${id}（${file.contentType}）；当前环境不支持直接打开预览。`
        }
    } catch (error) {
        evidenceMessage.value = errorMessage(error, '材料读取失败')
    } finally {
        evidenceViewing.value = ''
    }
}

watch(tab, (value) => {
    if (value === 'appeals' && appealsStatus.value === 'idle') void loadAppeals()
})

void loadQueue()
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="WORKSPACE / 07"
            en="CLAIM REVIEW"
            title="认领审核"
            description="核对材料，记录依据，让每一次身份确认有迹可循。"
        />
        <AdminNav />
        <p v-if="tab === 'claims' && reviewError" class="form-error" role="alert">{{ reviewError }}</p>
        <p v-if="tab === 'claims' && reviewMessage" class="notice" role="status">{{ reviewMessage }}</p>
        <p v-if="tab === 'appeals' && appealError" class="form-error" role="alert">{{ appealError }}</p>
        <p v-if="tab === 'appeals' && appealMessage" class="notice" role="status">{{ appealMessage }}</p>
        <div class="pill-tabs" aria-label="审核类型">
            <button type="button" :class="{ 'is-active': tab === 'claims' }" :aria-pressed="tab === 'claims'"
                @click="tab = 'claims'">待审核申请</button>
            <button type="button" :class="{ 'is-active': tab === 'appeals' }" :aria-pressed="tab === 'appeals'"
                @click="tab = 'appeals'">申诉审核</button>
        </div>

        <template v-if="tab === 'claims'">
            <p v-if="queueStatus === 'ready' && claims.length" class="fine-print">
                当前队列共 {{ queueTotal }} 条待审核申请（第 {{ queuePage }} / {{ queueTotalPages }} 页）。
            </p>
            <StatePanel v-if="queueStatus === 'loading'" kind="loading" title="正在读取审核队列" message="正在从网关读取待审核申请。" />
            <StatePanel v-else-if="queueStatus === 'unauthorized'" kind="forbidden" title="需要登录后审核"
                message="审核队列只向具有认领审核权限的账号开放。" />
            <StatePanel v-else-if="queueStatus === 'forbidden'" kind="forbidden" title="无权访问审核队列"
                message="当前账号没有认领审核权限。" />
            <StatePanel v-else-if="queueStatus === 'error'" kind="error" title="审核队列暂时不可用"
                :message="`${queueError?.message ?? '请求失败'}（traceId: ${queueError?.traceId ?? '—'}）`">
                <ActionButton text="重试" size="sm" @click="loadQueue" />
            </StatePanel>
            <StatePanel v-else-if="queueStatus === 'ready' && claims.length === 0" kind="empty" title="待审核队列为空"
                message="当前没有等待人工审核的认领申请；待补件申请不占用审核队列。" />
            <div v-else-if="queueStatus === 'ready'" class="queue-layout">
                <section class="queue-list" aria-label="认领申请列表">
                    <button
                        v-for="application in claims"
                        :key="application.id"
                        class="queue-item"
                        :class="{ 'is-selected': selectedId === application.id }"
                        :aria-pressed="selectedId === application.id"
                        type="button"
                        @click="selectClaim(application.id)"
                    >
                        <div class="record-meta">
                            <span class="mono">{{ application.id }}</span><span>{{ claimStatusLabel(application.status) }}</span>
                        </div>
                        <strong>门户认领 · 学者 {{ application.scholarId }}</strong>
                        <small>{{ application.queueState === 'held' ? '竞争申请挂起' : '正常队列' }} · 版本 {{ application.version }}</small>
                        <time>{{ formatAsOf(application.submittedAt) }}</time>
                    </button>
                    <div v-if="queueTotal > PAGE_SIZE" class="pagination">
                        <span>第 {{ queuePage }} / {{ queueTotalPages }} 页</span>
                        <nav aria-label="审核队列分页">
                            <button type="button" :disabled="queuePage <= 1" aria-label="上一页"
                                @click="changeQueuePage(queuePage - 1)">‹</button>
                            <button type="button" :disabled="queuePage >= queueTotalPages" aria-label="下一页"
                                @click="changeQueuePage(queuePage + 1)">›</button>
                        </nav>
                    </div>
                </section>
                <section class="queue-detail">
                    <StatePanel v-if="detailStatus === 'loading'" kind="loading" title="正在读取审核详情" message="正在读取申请快照与材料引用。" />
                    <StatePanel v-else-if="detailStatus === 'forbidden'" kind="forbidden" title="无权查看该申请"
                        message="当前账号没有审核该申请的权限。" />
                    <StatePanel v-else-if="detailStatus === 'notFound'" kind="empty" title="未找到该申请"
                        message="申请可能已被处理或链接有误。">
                        <ActionButton text="刷新队列" size="sm" @click="loadQueue" />
                    </StatePanel>
                    <StatePanel v-else-if="detailStatus === 'error'" kind="error" title="审核详情暂时不可用"
                        :message="`${detailError?.message ?? '请求失败'}（traceId: ${detailError?.traceId ?? '—'}）`">
                        <ActionButton text="重试" size="sm" @click="loadDetail(selectedId)" />
                    </StatePanel>
                    <template v-else-if="detail">
                        <div class="eyebrow">APPLICATION / {{ detail.id }}</div>
                        <div class="heading-line">
                            <h2>{{ detail.applicantName }}的认领申请</h2>
                            <span class="tag">{{ claimStatusLabel(detail.status) }}</span>
                        </div>
                        <dl class="summary-list">
                            <div>
                                <dt>目标学者</dt>
                                <dd><RouterLink class="text-link" :to="`/scholars/${detail.scholarId}`">{{ detail.scholarId }}</RouterLink></dd>
                            </div>
                            <div>
                                <dt>申请人</dt>
                                <dd>{{ detail.applicantName }}（账号 {{ detail.applicantId }}）</dd>
                            </div>
                            <div>
                                <dt>机构</dt>
                                <dd>{{ detail.institution ?? '未填写' }}</dd>
                            </div>
                            <div>
                                <dt>联系邮箱</dt>
                                <dd class="mono">{{ detail.contactEmail }}</dd>
                            </div>
                            <div>
                                <dt>提交时间</dt>
                                <dd>{{ formatAsOf(detail.submittedAt) }}</dd>
                            </div>
                            <div>
                                <dt>当前版本</dt>
                                <dd class="mono">{{ detail.version }}</dd>
                            </div>
                            <div v-if="detail.previousApplicationId">
                                <dt>前次申请</dt>
                                <dd><RouterLink class="text-link" :to="`/claim/status?id=${detail.previousApplicationId}`">{{ detail.previousApplicationId }}</RouterLink></dd>
                            </div>
                        </dl>
                        <p v-if="detail.statement" class="muted">申请说明：{{ detail.statement }}</p>
                        <p v-if="detail.selectedOutputIds.length" class="muted">
                            佐证成果：{{ detail.selectedOutputIds.join('、') }}
                        </p>
                        <div class="evidence-list">
                            <p v-if="detail.evidence.length === 0" class="muted">该申请没有绑定材料（待补件）。</p>
                            <div v-for="item in detail.evidence" :key="item.id" class="evidence-preview">
                                <span class="mono">{{ item.mediaType }} · {{ item.sizeBytes }} 字节</span>
                                <strong>材料 #{{ item.id }}</strong>
                                <ActionButton :text="evidenceViewing === item.id ? '读取中…' : '查看材料'" size="xs"
                                    :disabled="evidenceViewing === item.id" @click="viewEvidence(item.id)" />
                            </div>
                        </div>
                        <p v-if="evidenceMessage" class="notice" role="status">{{ evidenceMessage }}</p>
                        <p v-if="detail.queueState === 'held'" class="notice" role="status">
                            该申请为竞争申请挂起状态，需等待前序申请处理后再审核。
                        </p>
                        <p v-if="detail.reviewReason" class="notice" role="status">
                            审核依据 / 驳回理由：{{ detail.reviewReason }}
                        </p>
                        <template v-if="detail.status === 'pending_review'">
                            <fieldset class="review-checks">
                                <legend>材料核验清单</legend>
                                <label v-for="check in ['清晰', '有效', '一致']" :key="check" class="checkbox-row">
                                    <input v-model="checks" type="checkbox" :value="check" />
                                    <span>{{ check }}<small>{{
                                        check === '清晰'
                                            ? '材料文字与关键内容可辨识'
                                            : check === '有效'
                                              ? '材料能够支持身份核验'
                                              : '材料与目标学者档案相符'
                                    }}</small></span>
                                </label>
                            </fieldset>
                            <label for="review-reason">审核依据 / 驳回理由</label>
                            <textarea id="review-reason" v-model="reason" rows="3"
                                placeholder="记录核验依据，或说明需要修正的问题" />
                            <div class="form-actions">
                                <ActionButton text="驳回申请" size="sm" :disabled="reviewSubmitting"
                                    @click="submitReview('reject')" />
                                <ActionButton text="通过申请" size="sm" variant="signal" :disabled="reviewSubmitting"
                                    @click="submitReview('approve')" />
                            </div>
                        </template>
                        <p v-else class="muted">该申请已完成审核，审核记录不可修改。</p>
                    </template>
                    <p v-else class="muted">从左侧选择一条申请查看详情。</p>
                </section>
            </div>
        </template>

        <template v-else>
            <div class="filter-bar">
                <div>
                    <label for="appeal-status">申诉状态</label>
                    <select id="appeal-status" v-model="appealFilter" @change="applyAppealFilter">
                        <option value="pending_review">待审核</option>
                        <option value="approved">审核通过</option>
                        <option value="rejected">已驳回</option>
                        <option value="">全部状态</option>
                    </select>
                </div>
                <div class="filter-actions">
                    <ActionButton text="刷新申诉队列" size="sm" @click="loadAppeals" />
                </div>
            </div>
            <StatePanel v-if="appealsStatus === 'idle'" kind="loading" title="正在准备申诉队列" message="读取申诉列表。" />
            <StatePanel v-else-if="appealsStatus === 'loading'" kind="loading" title="正在读取申诉队列" message="正在从网关读取认领申诉。" />
            <StatePanel v-else-if="appealsStatus === 'unauthorized'" kind="forbidden" title="需要登录后审核"
                message="申诉审核只向具有认领审核权限的账号开放。" />
            <StatePanel v-else-if="appealsStatus === 'forbidden'" kind="forbidden" title="无权访问申诉队列"
                message="当前账号没有认领审核权限。" />
            <StatePanel v-else-if="appealsStatus === 'error'" kind="error" title="申诉队列暂时不可用"
                :message="`${appealsError?.message ?? '请求失败'}（traceId: ${appealsError?.traceId ?? '—'}）`">
                <ActionButton text="重试" size="sm" @click="loadAppeals" />
            </StatePanel>
            <StatePanel v-else-if="appealsStatus === 'ready' && appeals.length === 0" kind="empty" title="该状态下暂无申诉"
                message="切换其他状态或稍后刷新。" />
            <div v-else-if="appealsStatus === 'ready'" class="queue-layout">
                <section class="queue-list" aria-label="申诉列表">
                    <button
                        v-for="appeal in appeals"
                        :key="appeal.id"
                        type="button"
                        class="queue-item"
                        :class="{ 'is-selected': selectedAppealId === appeal.id }"
                        :aria-pressed="selectedAppealId === appeal.id"
                        @click="selectAppeal(appeal.id)"
                    >
                        <div class="record-meta">
                            <span class="mono">{{ appeal.id }}</span><span>{{ appealStatusLabel(appeal.status) }}</span>
                        </div>
                        <strong>原申请 {{ appeal.claimId }}</strong>
                        <small>版本 {{ appeal.version }} · {{ formatAsOf(appeal.submittedAt) }}</small>
                    </button>
                    <div v-if="appealTotal > PAGE_SIZE" class="pagination">
                        <span>第 {{ appealPage }} / {{ appealTotalPages }} 页，共 {{ appealTotal }} 条</span>
                        <nav aria-label="申诉队列分页">
                            <button type="button" :disabled="appealPage <= 1" aria-label="上一页"
                                @click="changeAppealPage(appealPage - 1)">‹</button>
                            <button type="button" :disabled="appealPage >= appealTotalPages" aria-label="下一页"
                                @click="changeAppealPage(appealPage + 1)">›</button>
                        </nav>
                    </div>
                </section>
                <section class="queue-detail">
                    <template v-if="selectedAppeal">
                        <div class="eyebrow">APPEAL / {{ selectedAppeal.id }}</div>
                        <div class="heading-line">
                            <h2>原申请 {{ selectedAppeal.claimId }} 的申诉</h2>
                            <span class="tag">{{ appealStatusLabel(selectedAppeal.status) }}</span>
                        </div>
                        <dl class="summary-list">
                            <div>
                                <dt>申诉理由</dt>
                                <dd>{{ selectedAppeal.reason }}</dd>
                            </div>
                            <div>
                                <dt>提交时间</dt>
                                <dd>{{ formatAsOf(selectedAppeal.submittedAt) }}</dd>
                            </div>
                            <div>
                                <dt>当前版本</dt>
                                <dd class="mono">{{ selectedAppeal.version }}</dd>
                            </div>
                            <div v-if="selectedAppeal.reviewReason">
                                <dt>审核反馈</dt>
                                <dd>{{ selectedAppeal.reviewReason }}</dd>
                            </div>
                        </dl>
                        <h3>申诉材料</h3>
                        <ul class="evidence-list">
                            <li v-for="id in selectedAppeal.evidenceIds" :key="id">
                                <span><strong class="mono">#{{ id }}</strong></span>
                                <ActionButton :text="evidenceViewing === id ? '读取中…' : '查看材料'" size="xs"
                                    :disabled="evidenceViewing === id" @click="viewEvidence(id)" />
                            </li>
                        </ul>
                        <p v-if="evidenceMessage" class="notice" role="status">{{ evidenceMessage }}</p>
                        <template v-if="selectedAppeal.status === 'pending_review'">
                            <fieldset class="review-checks">
                                <legend>申诉材料核验清单</legend>
                                <label v-for="check in ['清晰', '有效', '一致']" :key="check" class="checkbox-row">
                                    <input v-model="appealChecks" type="checkbox" :value="check" />
                                    <span>{{ check }}</span>
                                </label>
                            </fieldset>
                            <label for="appeal-review-reason">审核依据 / 驳回理由</label>
                            <textarea id="appeal-review-reason" v-model="appealReason" rows="3" />
                            <div class="form-actions">
                                <ActionButton text="驳回申诉" size="sm" :disabled="appealSubmitting"
                                    @click="submitAppealReview('reject')" />
                                <ActionButton text="通过申诉" size="sm" variant="signal" :disabled="appealSubmitting"
                                    @click="submitAppealReview('approve')" />
                            </div>
                        </template>
                        <p v-else class="muted">该申诉已完成审核，审核记录不可修改。</p>
                    </template>
                    <p v-else class="muted">从左侧选择一条申诉查看详情。</p>
                </section>
            </div>
        </template>
    </div>
</template>
