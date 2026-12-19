<script setup lang="ts">
/**
 * 页面 11 申请反馈：读取本人认领申请与申诉，支持原单补件与驳回/超期后的申诉。
 * 只看本人申请；审核人员使用独立的 /admin/claims 接口。补件与申诉均携带当前版本和幂等键。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import EvidenceUploader from '@/components/EvidenceUploader.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type { Claim, ClaimAppeal, ClaimDetail, Evidence } from '@/api/contract'
import { formatAsOf } from '@/api/format'
import { appealStatusLabel, claimStatusLabel } from '@/api/labels'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'unauthorized' | 'forbidden' | 'notFound' | 'error'

const route = useRoute()
const router = useRouter()

const PAGE_SIZE = 20
const claimId = computed(() => (typeof route.query.id === 'string' ? route.query.id : ''))

const listStatus = ref<LoadStatus>('idle')
const claims = ref<Claim[]>([])
const claimsTotal = ref(0)
const claimsPage = ref(1)
const listError = ref<ReturnType<typeof toApiError> | null>(null)

const detailStatus = ref<LoadStatus>('idle')
const detail = ref<ClaimDetail | null>(null)
const detailError = ref<ReturnType<typeof toApiError> | null>(null)

const appealsStatus = ref<LoadStatus>('idle')
const appeals = ref<ClaimAppeal[]>([])
const appealsError = ref<ReturnType<typeof toApiError> | null>(null)

const supplementEvidence = ref<Evidence[]>([])
const supplementBusy = ref(false)
const supplementSubmitting = ref(false)
const supplementError = ref('')
const supplementMessage = ref('')
let supplementKey: string | null = null

const appealEvidence = ref<Evidence[]>([])
const appealReason = ref('')
const appealBusy = ref(false)
const appealSubmitting = ref(false)
const appealError = ref('')
const appealMessage = ref('')
let appealKey: string | null = null

const evidenceViewing = ref('')
const evidenceMessage = ref('')

watch(supplementEvidence, () => (supplementKey = null), { deep: true })
watch([appealEvidence, appealReason], () => (appealKey = null), { deep: true })

const claimsTotalPages = computed(() => Math.max(1, Math.ceil(claimsTotal.value / PAGE_SIZE)))
const claimsForDetail = computed(() => appeals.value.filter((item) => detail.value && item.claimId === detail.value.id))
const hasAppeal = computed(() => claimsForDetail.value.length > 0)
const canAppeal = computed(
    () =>
        detail.value !== null &&
        (detail.value.status === 'rejected' || detail.value.status === 'expired') &&
        !hasAppeal.value,
)
const canSupplement = computed(() => detail.value?.status === 'pending_conditions')

function errorStatus(error: ReturnType<typeof toApiError>): LoadStatus {
    if (error.isUnauthorized) return 'unauthorized'
    if (error.isForbidden) return 'forbidden'
    if (error.isNotFound) return 'notFound'
    return 'error'
}

function authMessage(errorValue: ReturnType<typeof toApiError>, fallback: string): string {
    const trace = errorValue.traceId ? `（traceId: ${errorValue.traceId}）` : ''
    if (errorValue.isUnauthorized) return `请先登录后再查看或操作本人申请${trace}`
    if (errorValue.isConflict) return `申请状态或版本已变化：${errorValue.message}。请刷新后重试${trace}`
    if (errorValue.status === 413) return `材料总量或单件超限：${errorValue.message}${trace}`
    if (errorValue.status === 422) return `字段不满足契约：${errorValue.message}${trace}`
    return `${errorValue.message || fallback}${trace}`
}

async function loadMyClaims(): Promise<void> {
    listStatus.value = 'loading'
    listError.value = null
    try {
        const data = await api.listMyClaims({ page: claimsPage.value, size: PAGE_SIZE })
        claims.value = Array.isArray(data.items) ? data.items : []
        claimsTotal.value = Number.isFinite(data.total) ? data.total : 0
        listStatus.value = 'ready'
    } catch (error) {
        listError.value = toApiError(error, '申请列表读取失败')
        listStatus.value = errorStatus(listError.value)
    }
}

async function loadAppeals(): Promise<void> {
    appealsStatus.value = 'loading'
    appealsError.value = null
    try {
        const data = await api.listMyClaimAppeals({ page: 1, size: 100 })
        appeals.value = Array.isArray(data.items) ? data.items : []
        appealsStatus.value = 'ready'
    } catch (error) {
        appealsError.value = toApiError(error, '申诉列表读取失败')
        appealsStatus.value = errorStatus(appealsError.value)
    }
}

async function loadDetail(): Promise<void> {
    if (!claimId.value) {
        detailStatus.value = 'idle'
        detail.value = null
        return
    }
    detailStatus.value = 'loading'
    detailError.value = null
    try {
        const data = await api.getMyClaim(claimId.value)
        detail.value = data
        supplementEvidence.value = Array.isArray(data.evidence) ? [...data.evidence] : []
        detailStatus.value = 'ready'
    } catch (error) {
        detailError.value = toApiError(error, '申请详情读取失败')
        detailStatus.value = errorStatus(detailError.value)
    }
}

function selectClaim(id: string): void {
    void router.push({ path: '/claim/status', query: { id } })
}

function changePage(next: number): void {
    if (next < 1 || next > claimsTotalPages.value) return
    claimsPage.value = next
    void loadMyClaims()
}

async function submitSupplement(): Promise<void> {
    if (supplementSubmitting.value || !detail.value) return
    supplementError.value = ''
    supplementMessage.value = ''
    if (supplementEvidence.value.length === 0) {
        supplementEvidence.value = []
        supplementError.value = '补件至少需要保留或上传一份材料。'
        return
    }
    supplementSubmitting.value = true
    supplementKey ??= newIdempotencyKey()
    try {
        await api.supplementClaimEvidence(
            detail.value.id,
            { version: detail.value.version, evidenceIds: supplementEvidence.value.map((item) => item.id) },
            supplementKey,
        )
        supplementKey = null
        supplementMessage.value = '补件已提交；满足材料条件后申请将回到验证与人工审核队列。'
        await loadDetail()
    } catch (error) {
        supplementError.value = authMessage(toApiError(error, '补件提交失败'), '补件提交失败')
    } finally {
        supplementSubmitting.value = false
    }
}

async function submitAppeal(): Promise<void> {
    if (appealSubmitting.value || !detail.value) return
    appealError.value = ''
    appealMessage.value = ''
    const reason = appealReason.value.trim()
    if (!reason) {
        appealError.value = '申诉必须填写理由。'
        return
    }
    if (appealEvidence.value.length === 0) {
        appealError.value = '申诉至少需要上传一份新的证明材料。'
        return
    }
    appealSubmitting.value = true
    appealKey ??= newIdempotencyKey()
    try {
        await api.requestClaimAppeal(
            detail.value.id,
            { version: detail.value.version, reason, evidenceIds: appealEvidence.value.map((item) => item.id) },
            appealKey,
        )
        appealKey = null
        appealMessage.value = '申诉已提交，等待授权审核人处理。'
        appealReason.value = ''
        appealEvidence.value = []
        await Promise.all([loadDetail(), loadAppeals()])
    } catch (error) {
        appealError.value = authMessage(toApiError(error, '申诉提交失败'), '申诉提交失败')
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
            const url = URL.createObjectURL(file.blob)
            window.open(url, '_blank', 'noopener,noreferrer')
            evidenceMessage.value = `已打开材料 #${id}（${file.contentType}）。`
        } else {
            evidenceMessage.value = `已读取材料 #${id}（${file.contentType}）；当前环境不支持直接打开预览。`
        }
    } catch (error) {
        evidenceMessage.value = authMessage(toApiError(error, '材料读取失败'), '材料读取失败')
    } finally {
        evidenceViewing.value = ''
    }
}

watch(
    () => route.query.id,
    () => {
        detail.value = null
        supplementEvidence.value = []
        supplementError.value = ''
        supplementMessage.value = ''
        appealEvidence.value = []
        appealReason.value = ''
        appealError.value = ''
        appealMessage.value = ''
        supplementKey = null
        appealKey = null
        void loadDetail()
        void loadAppeals()
    },
    { immediate: true },
)

watch(
    () => route.query.id,
    (id) => {
        if (!id) void loadMyClaims()
    },
    { immediate: true },
)
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="CLAIM FEEDBACK / 11"
            en="YOUR APPLICATION"
            title="跟进认领申请"
            description="申请接收、材料补件、人工审核与申诉结果分别反馈，清楚了解下一步。"
        >
            <RouterLink v-if="claimId" class="text-link" to="/claim/status">← 我的申请列表</RouterLink>
        </PageHeading>

        <template v-if="!claimId">
            <div class="pill-tabs" aria-label="我的认领申请">
                <button type="button" class="is-active" @click="void loadMyClaims()">刷新我的申请</button>
            </div>
            <StatePanel v-if="listStatus === 'loading'" kind="loading" title="正在读取我的申请" message="正在从网关读取本人认领申请。" />
            <StatePanel v-else-if="listStatus === 'unauthorized'" kind="forbidden" title="需要登录后查看申请"
                message="认领申请与材料只对本人开放，请先完成登录。" />
            <StatePanel v-else-if="listStatus === 'forbidden'" kind="forbidden" title="无权查看申请列表"
                message="当前身份没有访问该申请列表的权限。" />
            <StatePanel v-else-if="listStatus === 'error'" kind="error" title="申请列表暂时不可用"
                :message="`${listError?.message ?? '请求失败'}（traceId: ${listError?.traceId ?? '—'}）`">
                <ActionButton text="重试" size="sm" @click="loadMyClaims" />
            </StatePanel>
            <StatePanel v-else-if="listStatus === 'ready' && claims.length === 0" kind="empty" title="暂无认领申请"
                message="提交认领申请后，可在此查看审核进度与补件要求。">
                <ActionButton to="/claim" text="去提交申请" size="sm" />
            </StatePanel>
            <div v-else-if="listStatus === 'ready'" class="queue-layout">
                <section class="queue-list" aria-label="我的申请列表">
                    <button
                        v-for="claim in claims"
                        :key="claim.id"
                        type="button"
                        class="queue-item"
                        @click="selectClaim(claim.id)"
                    >
                        <div class="record-meta">
                            <span class="mono">{{ claim.id }}</span><span>{{ claimStatusLabel(claim.status) }}</span>
                        </div>
                        <strong>目标学者 {{ claim.scholarId }}</strong>
                        <small>{{ claim.queueState === 'held' ? '竞争申请挂起' : '正常队列' }}</small>
                        <time>{{ formatAsOf(claim.submittedAt) }}</time>
                    </button>
                </section>
                <section class="queue-detail">
                    <p class="muted">从左侧选择一条申请查看材料、补件与申诉入口。</p>
                    <div v-if="claimsTotal > PAGE_SIZE" class="pagination">
                        <span>第 {{ claimsPage }} / {{ claimsTotalPages }} 页，共 {{ claimsTotal }} 条</span>
                        <nav aria-label="我的申请分页">
                            <button type="button" :disabled="claimsPage <= 1" aria-label="上一页" @click="changePage(claimsPage - 1)">‹</button>
                            <button type="button" :disabled="claimsPage >= claimsTotalPages" aria-label="下一页" @click="changePage(claimsPage + 1)">›</button>
                        </nav>
                    </div>
                </section>
            </div>
        </template>

        <template v-else>
            <StatePanel v-if="detailStatus === 'loading'" kind="loading" title="正在读取申请详情" message="正在从网关读取本人申请与材料引用。" />
            <StatePanel v-else-if="detailStatus === 'unauthorized'" kind="forbidden" title="需要登录后查看申请"
                message="认领申请与材料只对本人开放，请先完成登录。" />
            <StatePanel v-else-if="detailStatus === 'forbidden'" kind="forbidden" title="无权查看该申请"
                message="只能查看本人提交的认领申请，不能通过修改标识读取他人申请。" />
            <StatePanel v-else-if="detailStatus === 'notFound'" kind="empty" title="未找到该申请"
                message="申请可能不存在或链接有误。">
                <ActionButton to="/claim/status" text="返回我的申请" size="sm" />
            </StatePanel>
            <StatePanel v-else-if="detailStatus === 'error'" kind="error" title="申请详情暂时不可用"
                :message="`${detailError?.message ?? '请求失败'}（traceId: ${detailError?.traceId ?? '—'}）`">
                <ActionButton text="重试" size="sm" @click="loadDetail" />
            </StatePanel>
            <div v-else-if="detail" class="detail-layout">
                <aside class="profile-panel dark-panel">
                    <span class="eyebrow">APPLICATION / {{ detail.id }}</span>
                    <h2>{{ claimStatusLabel(detail.status) }}</h2>
                    <span class="tag">{{ detail.queueState === 'held' ? '竞争申请挂起' : '正常队列' }}</span>
                    <dl class="summary-list">
                        <div>
                            <dt>申请标识</dt>
                            <dd class="mono">{{ detail.id }}</dd>
                        </div>
                        <div>
                            <dt>目标档案</dt>
                            <dd><RouterLink class="text-link" :to="`/scholars/${detail.scholarId}`">{{ detail.scholarId }}</RouterLink></dd>
                        </div>
                        <div>
                            <dt>申请时间</dt>
                            <dd>{{ formatAsOf(detail.submittedAt) }}</dd>
                        </div>
                        <div>
                            <dt>审核时间</dt>
                            <dd>{{ detail.reviewedAt ? formatAsOf(detail.reviewedAt) : '尚未审核' }}</dd>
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
                    <div class="profile-rule" />
                    <p>申请人：{{ detail.applicantName }}<template v-if="detail.institution"> · {{ detail.institution }}</template></p>
                    <p class="mono">{{ detail.contactEmail }}</p>
                </aside>
                <section class="content-panel">
                    <span class="eyebrow">REVIEW FEEDBACK</span>
                    <h2>{{ claimStatusLabel(detail.status) }}</h2>
                    <p v-if="detail.queueState === 'held'" class="notice" role="status">
                        同一门户存在先到的申请，当前竞争申请挂起，等待前序处理。
                    </p>
                    <p v-if="detail.reviewReason" class="notice" role="status">
                        审核依据 / 驳回理由：{{ detail.reviewReason }}
                    </p>
                    <div v-if="detail.missingConditions.length" class="notice" role="alert">
                        <strong>尚待满足的条件</strong>
                        <ul>
                            <li v-for="condition in detail.missingConditions" :key="condition">{{ condition }}</li>
                        </ul>
                    </div>
                    <p v-if="detail.statement" class="muted">申请说明：{{ detail.statement }}</p>

                    <h3>材料清单</h3>
                    <p class="fine-print">材料由服务端私有存储并逐次对象鉴权；本页只展示引用与元信息。</p>
                    <p v-if="detail.evidence.length === 0" class="muted">当前没有已绑定材料。</p>
                    <ul v-else class="evidence-list">
                        <li v-for="item in detail.evidence" :key="item.id">
                            <span>
                                <strong class="mono">#{{ item.id }}</strong>
                                <small>{{ item.mediaType }} · {{ item.sizeBytes }} 字节</small>
                            </span>
                            <button type="button" class="secondary-button" :disabled="evidenceViewing === item.id"
                                @click="viewEvidence(item.id)">
                                {{ evidenceViewing === item.id ? '读取中…' : '查看材料' }}
                            </button>
                        </li>
                    </ul>
                    <p v-if="evidenceMessage" class="notice" role="status">{{ evidenceMessage }}</p>
                    <p v-if="supplementError" class="form-error" role="alert">{{ supplementError }}</p>
                    <p v-if="supplementMessage" class="notice" role="status">{{ supplementMessage }}</p>

                    <form v-if="canSupplement" class="supplement-form" @submit.prevent="submitSupplement">
                        <h3>原单补件</h3>
                        <p class="muted">提交最终材料列表；满足条件后申请回到验证流程，沿用原申请与补件期限。</p>
                        <EvidenceUploader v-model:evidence="supplementEvidence" @busy="supplementBusy = $event"
                            @error="supplementError = $event" />
                        <ActionButton text="提交补件" size="sm" variant="signal" type="submit"
                            :disabled="supplementSubmitting || supplementBusy" />
                    </form>

                    <div class="appeal-section">
                        <h3>申诉记录</h3>
                        <StatePanel v-if="appealsStatus === 'loading'" kind="loading" title="正在读取申诉" message="正在读取本人申诉记录。" />
                        <StatePanel v-else-if="appealsStatus === 'error' || appealsStatus === 'unauthorized' || appealsStatus === 'forbidden'"
                            kind="error" title="申诉记录暂时不可用"
                            :message="`${appealsError?.message ?? '请求失败'}（traceId: ${appealsError?.traceId ?? '—'}）`">
                            <ActionButton text="重试" size="sm" @click="loadAppeals" />
                        </StatePanel>
                        <p v-else-if="claimsForDetail.length === 0" class="muted">该申请暂无申诉记录。</p>
                        <ul v-else class="evidence-list">
                            <li v-for="appeal in claimsForDetail" :key="appeal.id">
                                <span>
                                    <strong class="mono">#{{ appeal.id }}</strong>
                                    <small>{{ appealStatusLabel(appeal.status) }} · 版本 {{ appeal.version }}</small>
                                    <small>理由：{{ appeal.reason }}</small>
                                    <small v-if="appeal.reviewReason">审核反馈：{{ appeal.reviewReason }}</small>
                                </span>
                            </li>
                        </ul>
                    </div>

                    <p v-if="appealError" class="form-error" role="alert">{{ appealError }}</p>
                    <p v-if="appealMessage" class="notice" role="status">{{ appealMessage }}</p>
                    <form v-if="canAppeal" class="appeal-form" @submit.prevent="submitAppeal">
                        <h3>提交申诉</h3>
                        <p class="muted">只有已驳回或已过期的申请可提交一次申诉；需上传新的未绑定材料，原申请与审核历史保留。</p>
                        <label for="appeal-reason">申诉理由</label>
                        <textarea id="appeal-reason" v-model="appealReason" rows="3" />
                        <EvidenceUploader v-model:evidence="appealEvidence" @busy="appealBusy = $event"
                            @error="appealError = $event" />
                        <ActionButton text="提交申诉" size="sm" variant="signal" type="submit"
                            :disabled="appealSubmitting || appealBusy" />
                    </form>

                    <div class="button-row">
                        <ActionButton v-if="detail.status === 'rejected' || detail.status === 'expired'"
                            :to="`/claim?scholarId=${detail.scholarId}&previousApplicationId=${detail.id}`"
                            text="提交新申请并关联前次申请" size="sm" />
                        <ActionButton :to="`/scholars/${detail.scholarId}`" text="查看目标门户" size="sm" />
                    </div>
                </section>
            </div>
        </template>
    </div>
</template>
