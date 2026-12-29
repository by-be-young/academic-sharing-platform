<script setup lang="ts">
/**
 * 页面 05 认领申请：三步向导（核对档案 → 证明材料 → 确认提交）。
 * 学者编号由路径参数预填，旧链接的查询参数继续兼容；提交前按步校验，提交成功显示申请编号与状态时间轴。
 * 文件仍经 upload() 完成同一套类型、容量与去重上传规则，每次仅上传 1 份；界面只做展示（类型图标、容量刻度、材料列表）。
 */
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute } from 'vue-router'

import { ApiError, api, session } from '@/api/client'
import type { OutputSummary, ScholarPortal } from '@/api/contract'
import { useTask, upload } from '@/api/task'
import * as workbench from '@/api/workbench'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import WorkGate from '@/components/WorkGate.vue'
import MeterBar from '@/components/MeterBar.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import StepRail from '@/components/StepRail.vue'
import TimelineRail from '@/components/TimelineRail.vue'
import type { IconName } from '@/components/icons'
import type { StatusTone, StepItem, TimelineEntry } from '@/components/ui-types'

const STEPS: StepItem[] = [
    { key: 'verify', label: '核对档案', icon: 'id-card' },
    { key: 'evidence', label: '证明材料', icon: 'upload' },
    { key: 'confirm', label: '确认提交', icon: 'check' },
]
const EVIDENCE_TYPES = 'application/pdf,image/jpeg,image/png'
const ALLOWED_TYPES = new Set(EVIDENCE_TYPES.split(','))
const FILE_LIMIT_MB = 5
const TOTAL_LIMIT_MB = 20
const FILE_LIMIT_BYTES = FILE_LIMIT_MB * 1_000_000
const TOTAL_LIMIT_BYTES = TOTAL_LIMIT_MB * 1_000_000

interface Receipt {
    id: string
    status: string
}

const STATUS_LABELS: Record<string, string> = {
    submitted: '已提交',
    verifying: '材料校验中',
    pending_conditions: '待补充材料',
    pending_review: '待审核',
    approved: '已通过',
    rejected: '已驳回',
    expired: '已过期',
}

const route = useRoute()
const { busy, failed, message, run } = useTask()

const step = ref(0)
const scholar = ref(String(route.params.id ?? route.query.scholar ?? ''))
const name = ref('')
const institution = ref('')
const email = ref('')
const selectedOutputs = ref<string[]>([])
const outputCandidates = ref<OutputSummary[]>([])
const outputState = ref<'idle' | 'loading' | 'ready' | 'error'>('idle')
const outputMessage = ref('')
let outputSequence = 0
let outputScholar = ''
const statement = ref('')
const files = ref<HTMLInputElement>()
const pickedFiles = ref<File[]>([])
const fileError = ref('')
const submitted = ref(false)
const receipt = ref<Receipt | null>(null)
const previous = computed(() => (typeof route.query.previous === 'string' && route.query.previous ? route.query.previous : ''))

const portal = ref<ScholarPortal | null>(null)
const signedIn = computed(() => Boolean(session.accessToken))
const loginTo = computed(() => ({
    name: 'login',
    query: { redirect: route.fullPath },
}))
const portalState = ref<'idle' | 'loading' | 'ready' | 'notFound' | 'forbidden' | 'error'>('idle')
const portalMessage = ref('')
let portalSequence = 0
let portalTimer: ReturnType<typeof setTimeout> | undefined

const totalBytes = computed(() => pickedFiles.value.reduce((sum, file) => sum + file.size, 0))
const totalMb = computed(() => Math.round((totalBytes.value / 1_000_000) * 10) / 10)
const outputIds = computed(() => [...new Set(selectedOutputs.value)])

const receiptTone = computed<StatusTone>(() => {
    const status = receipt.value?.status ?? ''
    if (status === 'approved') return 'success'
    if (status === 'rejected' || status === 'expired') return 'danger'
    if (status === 'pending_conditions') return 'info'
    return 'signal'
})

const receiptSteps = computed<TimelineEntry[]>(() => {
    const status = receipt.value?.status ?? 'submitted'
    const stage = status === 'submitted' ? 1 : status === 'verifying' ? 2 : 3
    return [
        {
            key: 'submitted',
            title: '申请已提交',
            meta: '服务端已接收认领申请',
            icon: 'upload',
            tone: stage > 1 ? 'success' : 'signal',
        },
        {
            key: 'verifying',
            title: '材料校验',
            meta: '核对证明材料与关联成果',
            icon: 'file',
            tone: stage > 2 ? 'success' : stage === 2 ? 'signal' : 'muted',
        },
        {
            key: 'review',
            title: '人工审核',
            meta: '审核通过后可维护学者门户',
            icon: 'claim',
            tone: status === 'pending_review' || status === 'pending_conditions' ? 'signal' : status === 'approved' ? 'success' : status === 'rejected' || status === 'expired' ? 'danger' : 'muted',
        },
        {
            key: 'result',
            title: '结论',
            meta: '在申请反馈页查看结论与原因',
            icon: 'check',
            tone: status === 'approved' ? 'success' : stage >= 3 ? 'ink' : 'muted',
        },
    ]
})

function loadOutputCandidates(id: string): void {
    const current = ++outputSequence
    if (id !== outputScholar) {
        outputScholar = id
        selectedOutputs.value = []
    }
    if (!id || !signedIn.value) {
        outputCandidates.value = []
        outputState.value = 'idle'
        return
    }
    outputState.value = 'loading'
    outputMessage.value = ''
    api.getScholarOutputs(id)
        .then((result) => {
            if (current !== outputSequence) return
            outputCandidates.value = Array.isArray(result.items) ? result.items : []
            outputState.value = 'ready'
        })
        .catch((error: unknown) => {
            if (current !== outputSequence) return
            outputCandidates.value = []
            outputState.value = 'error'
            outputMessage.value = error instanceof ApiError ? `${error.message}（traceId: ${error.traceId ?? '—'}）` : '成果列表暂时无法读取。'
        })
}

function loadPortal(): void {
    if (!signedIn.value) {
        portal.value = null
        portalState.value = 'idle'
        outputCandidates.value = []
        outputState.value = 'idle'
        outputScholar = ''
        selectedOutputs.value = []
        return
    }
    const id = scholar.value.trim()
    if (!id) {
        portal.value = null
        portalState.value = 'idle'
        outputCandidates.value = []
        outputState.value = 'idle'
        return
    }
    const current = ++portalSequence
    portalState.value = 'loading'
    portalMessage.value = ''
    void loadOutputCandidates(id)
    api.getScholarPortal(id)
        .then((result) => {
            if (current !== portalSequence) return
            portal.value = result
            portalState.value = 'ready'
        })
        .catch((error: unknown) => {
            if (current !== portalSequence) return
            portal.value = null
            if (error instanceof ApiError) {
                portalState.value = error.isForbidden ? 'forbidden' : error.isNotFound ? 'notFound' : 'error'
                portalMessage.value = error.isNotFound ? '未找到该学者档案，请核对学者编号。' : error.isForbidden ? '当前身份无权查看该学者档案。' : `${error.message}（traceId: ${error.traceId ?? '—'}）`
            } else {
                portalState.value = 'error'
                portalMessage.value = '档案暂时无法读取。'
            }
        })
}

/** 学者编号变化后延迟核对，避免逐字符请求。 */
watch(
    scholar,
    () => {
        clearTimeout(portalTimer)
        portalTimer = setTimeout(loadPortal, 350)
    },
    { immediate: true },
)

onBeforeUnmount(() => clearTimeout(portalTimer))

function fileIcon(file: File): IconName {
    if (file.type === 'application/pdf') return 'paper'
    if (file.type.startsWith('image/')) return 'image'
    return 'file'
}

function formatBytes(bytes: number): string {
    if (bytes < 1000) return `${bytes} B`
    if (bytes < 1_000_000) return `${Math.round(bytes / 1000)} KB`
    return `${(bytes / 1_000_000).toFixed(1)} MB`
}

/** 追加选择/拖入的文件：立即校验格式、单件 5 MB 与合计 20 MB，非法项不进入待上传列表。 */
function addFiles(incoming: File[]): void {
    const errors: string[] = []
    let total = totalBytes.value
    const next = [...pickedFiles.value]
    for (const file of incoming) {
        if (!ALLOWED_TYPES.has(file.type) || !file.size) {
            errors.push(`「${file.name}」仅支持非空 PDF、JPG 或 PNG`)
            continue
        }
        if (file.size > FILE_LIMIT_BYTES) {
            errors.push(`「${file.name}」超过单件 ${FILE_LIMIT_MB} MB 上限`)
            continue
        }
        if (total + file.size > TOTAL_LIMIT_BYTES) {
            errors.push(`「${file.name}」加入后超过合计 ${TOTAL_LIMIT_MB} MB 上限`)
            continue
        }
        if (next.some((known) => known.name === file.name && known.size === file.size && known.lastModified === file.lastModified)) {
            continue
        }
        next.push(file)
        total += file.size
    }
    pickedFiles.value = next
    fileError.value = errors.length ? errors.join('；') : ''
}

function onFilesChange(): void {
    const incoming = Array.from(files.value?.files ?? [])
    addFiles(incoming)
    // 允许再次选择同名文件并追加到列表
    if (files.value) files.value.value = ''
}

function onDrop(event: DragEvent): void {
    const incoming = Array.from(event.dataTransfer?.files ?? [])
    if (!incoming.length) return
    addFiles(incoming)
}

function onDragOver(event: DragEvent): void {
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'copy'
}

function removeFile(index: number): void {
    pickedFiles.value = pickedFiles.value.filter((_, position) => position !== index)
    // 清空原生输入框，使再次选择同一文件也能触发变更事件
    if (files.value) files.value.value = ''
    fileError.value = ''
}

function clearFiles(): void {
    pickedFiles.value = []
    fileError.value = ''
    if (files.value) files.value.value = ''
}

function goTo(index: number): void {
    if (index <= step.value) step.value = index
}

function next(): void {
    if (step.value < STEPS.length - 1) step.value += 1
}

function back(): void {
    if (step.value > 0) step.value -= 1
}

function submit(): void {
    if (submitted.value) return
    run(async () => {
        const result = await workbench.submitClaim({
            scholarId: scholar.value,
            applicantName: name.value,
            contactEmail: email.value,
            institution: institution.value || null,
            statement: statement.value,
            previousApplicationId: previous.value || null,
            selectedOutputIds: outputIds.value,
            evidenceIds: await upload(pickedFiles.value),
        })
        receipt.value = { id: result.id, status: result.status }
        submitted.value = true
        message.value = '申请已提交 · ' + result.id + ' · ' + result.status
    })
}
</script>

<template>
    <div class="wrap arc-page">
        <template v-if="!signedIn">
            <header class="arc-masthead">
                <div class="arc-masthead-main">
                    <span class="eyebrow">ARCHIVE / 05 · CLAIM APPLICATION</span>
                    <h1>认领申请</h1>
                </div>
            </header>
            <WorkGate
                icon="claim"
                kicker="ACCOUNT REQUIRED / 登录后认领"
                title="登录后申请认领门户"
                message="认领需要核对申请人身份并保留申请记录，登录后将直接回到当前学者的认领申请。"
                primary-label="账号登录"
                :primary-to="loginTo"
                secondary-label="浏览学者目录"
                :secondary-to="{ name: 'scholars' }"
            />
        </template>
        <template v-else>
        <header class="arc-masthead">
            <div class="arc-masthead-main">
                <span class="eyebrow">ARCHIVE / 05 · CLAIM APPLICATION</span>
                <h1>认领申请</h1>
            </div>
            <div class="arc-masthead-actions">
                <StatusBadge
                    v-if="previous"
                    tone="info"
                    icon="refresh"
                    :label="`重新申请 · 上一次 ${previous}`"
                    size="md"
                />
                <ActionButton
                    v-if="scholar"
                    :to="{ name: 'scholar-detail', params: { id: scholar.trim() } }"
                    text="返回学者门户"
                    size="sm"
                />
            </div>
        </header>

        <section class="arc-claim-shell" aria-label="认领申请">
            <StepRail :steps="STEPS" :current="submitted ? STEPS.length : step" label="认领申请步骤" @go="goTo" />

            <p v-if="message && !submitted" role="alert" class="arc-alert" :class="{ 'is-info': !failed }">
                <Icon name="warning" :size="16" />
                <span>{{ message }}</span>
            </p>

            <div v-if="submitted && receipt" class="arc-claim-done">
                <div class="arc-claim-receipt">
                    <span class="arc-receipt-mark" aria-hidden="true"><Icon name="check" :size="28" /></span>
                    <div class="arc-receipt-main">
                        <span class="eyebrow">RECEIVED</span>
                        <h2>申请已提交</h2>
                        <p class="arc-receipt-id">
                            <span>申请编号</span>
                            <strong class="mono">{{ receipt.id }}</strong>
                        </p>
                    </div>
                    <StatusBadge
                        :tone="receiptTone"
                        icon="clock"
                        :label="STATUS_LABELS[receipt.status] ?? receipt.status"
                        size="md"
                    />
                </div>
                <TimelineRail :items="receiptSteps" label="申请进度" />
                <div class="arc-claim-actions">
                    <ActionButton :to="{ name: 'claim-status' }" variant="signal" text="查看申请反馈" size="sm" />
                    <ActionButton
                        :to="{ name: 'scholar-detail', params: { id: scholar.trim() } }"
                        text="返回学者门户"
                        size="sm"
                    />
                </div>
            </div>

            <fieldset v-else class="arc-claim-fieldset" :disabled="busy" :aria-busy="busy">
                <Transition name="arc-step" mode="out-in">
                    <!-- 第一步：核对档案与申请人信息 -->
                    <form v-if="step === 0" key="verify" class="arc-step-panel" @submit.prevent="next">
                        <div class="arc-portal-preview" aria-live="polite">
                            <SkeletonBlock
                                v-if="portalState === 'loading' || portalState === 'idle'"
                                variant="row"
                                :count="1"
                                label="正在核对学者档案"
                            />
                            <div v-else-if="portalState === 'ready' && portal" class="arc-portal-mini">
                                <ScholarAvatar :name="portal.scholar.name" size="md" />
                                <div class="arc-portal-mini-main">
                                    <strong>{{ portal.scholar.name }}</strong>
                                    <span>
                                        <Icon name="building" :size="16" />
                                        {{ portal.scholar.institutionNames.join('、') || '机构未详' }}
                                    </span>
                                </div>
                                <StatusBadge
                                    :tone="portal.scholar.claimState === 'claimed' ? 'success' : 'neutral'"
                                    :icon="portal.scholar.claimState === 'claimed' ? 'claim' : 'unclaimed'"
                                    :label="portal.scholar.claimState === 'claimed' ? '已认领' : '未认领'"
                                />
                            </div>
                            <p v-else-if="portalState === 'notFound' || portalState === 'forbidden' || portalState === 'error'" class="arc-quiet">
                                <Icon name="warning" :size="16" />
                                {{ portalMessage }}
                            </p>
                        </div>

                        <div class="arc-field-grid">
                            <label class="arc-field">
                                <span>学者编号</span>
                                <input required v-model.trim="scholar" inputmode="numeric" autocomplete="off" />
                            </label>
                            <label class="arc-field">
                                <span>姓名</span>
                                <input required maxlength="255" v-model.trim="name" autocomplete="name" />
                            </label>
                            <label class="arc-field">
                                <span>机构</span>
                                <input maxlength="255" v-model.trim="institution" autocomplete="organization" />
                            </label>
                            <label class="arc-field">
                                <span>联系邮箱</span>
                                <input required type="email" maxlength="320" v-model.trim="email" autocomplete="email" />
                            </label>
                        </div>
                        <p class="arc-quiet arc-field-note">
                            <Icon name="info" :size="16" />
                            学者编号可在学者门户地址中查看；姓名与机构用于审核时核对身份。
                        </p>
                        <div class="arc-claim-actions">
                            <ActionButton variant="signal" type="submit" text="下一步" size="sm" />
                        </div>
                    </form>

                    <!-- 第二步：关联成果与证明材料 -->
                    <form v-else-if="step === 1" key="evidence" class="arc-step-panel" @submit.prevent="next">
                        <div class="arc-field-grid">
                            <div class="arc-field arc-field-wide">
                                <span>关联成果（仅可选择该学者的成果）</span>
                                <p v-if="outputState === 'loading'" class="arc-quiet">正在读取目标学者成果…</p>
                                <p v-else-if="outputState === 'error'" class="arc-quiet" role="alert">
                                    {{ outputMessage }}
                                    <button type="button" class="arc-clear" @click="loadOutputCandidates(scholar.trim())">重试</button>
                                </p>
                                <p v-else-if="outputState === 'ready' && !outputCandidates.length" class="arc-quiet">
                                    该学者暂无可关联成果，可不选择成果直接提交。
                                </p>
                                <div v-else class="arc-output-picker" role="group" aria-label="可关联成果">
                                    <label v-for="item in outputCandidates" :key="item.id" class="arc-output-option">
                                        <input type="checkbox" :value="item.id" v-model="selectedOutputs" />
                                        <span class="arc-output-main">
                                            <strong>{{ item.title }}</strong>
                                            <small class="mono">#{{ item.id }} · {{ item.type }}</small>
                                        </span>
                                    </label>
                                </div>
                                <small>{{ outputIds.length }} 项成果将随申请提交</small>
                            </div>
                            <label class="arc-field arc-field-wide">
                                <span>申请说明</span>
                                <textarea maxlength="1024" rows="3" v-model="statement" />
                            </label>
                        </div>

                        <div class="arc-evidence">
                            <div class="arc-evidence-head">
                                <span class="arc-evidence-title"><Icon name="file" :size="16" />证明材料</span>
                                <span class="arc-evidence-types">
                                    <Icon name="paper" :size="16" />PDF
                                    <Icon name="image" :size="16" />JPG / PNG
                                </span>
                            </div>
                            <label
                                class="arc-dropzone"
                                @dragover.prevent="onDragOver"
                                @drop.prevent="onDrop"
                            >
                                <input
                                    ref="files"
                                    class="sr-only"
                                    type="file"
                                    multiple
                                    :accept="EVIDENCE_TYPES"
                                    @change="onFilesChange"
                                />
                                <span class="arc-dropzone-icon" aria-hidden="true"><Icon name="upload" :size="20" /></span>
                                <span class="arc-dropzone-text">
                                    <strong>拖放证明材料到此处</strong>
                                    <small>或点击选择文件，可继续追加多份</small>
                                </span>
                            </label>

                            <p v-if="fileError" class="arc-alert is-error" role="alert">{{ fileError }}</p>

                            <div v-if="pickedFiles.length" class="arc-file-list-head">
                                <span>已选 {{ pickedFiles.length }} 份材料</span>
                                <button type="button" class="arc-clear" @click="clearFiles">一键清空</button>
                            </div>
                            <ul v-if="pickedFiles.length" class="arc-file-list">
                                <li v-for="(file, index) in pickedFiles" :key="`${file.name}-${index}`" class="arc-file">
                                    <span class="arc-file-icon" aria-hidden="true"><Icon :name="fileIcon(file)" :size="16" /></span>
                                    <span class="arc-file-name" :title="file.name">{{ file.name }}</span>
                                    <span class="arc-file-size mono">{{ formatBytes(file.size) }}</span>
                                    <button
                                        type="button"
                                        class="arc-file-remove"
                                        :aria-label="`移除 ${file.name}`"
                                        @click="removeFile(index)"
                                    >
                                        <Icon name="close" :size="16" />
                                    </button>
                                </li>
                            </ul>

                            <div class="arc-capacity">
                                <div class="arc-capacity-head">
                                    <span>文件大小</span>
                                    <span class="mono">{{ formatBytes(totalBytes) }} / {{ TOTAL_LIMIT_MB }} MB</span>
                                </div>
                                <MeterBar
                                    :label="`证明材料大小：${formatBytes(totalBytes)} / ${TOTAL_LIMIT_MB} MB`"
                                    :value="totalMb"
                                    :max="TOTAL_LIMIT_MB"
                                    unit=" MB"
                                    size="lg"
                                    tone="signal"
                                />
                                <p class="arc-capacity-note">
                                    单个文件上限 {{ FILE_LIMIT_MB }} MB，合计上限 {{ TOTAL_LIMIT_MB }} MB；可多次选择或拖放追加，选择时即时校验
                                </p>
                            </div>
                        </div>

                        <div class="arc-claim-actions">
                            <ActionButton type="button" text="上一步" size="sm" @click="back" />
                            <ActionButton variant="signal" type="submit" text="下一步" size="sm" />
                        </div>
                    </form>

                    <!-- 第三步：确认提交 -->
                    <div v-else key="confirm" class="arc-step-panel" role="group" aria-label="确认提交">
                        <dl class="arc-confirm-grid">
                            <div>
                                <dt><Icon name="id-card" :size="16" />学者编号</dt>
                                <dd class="mono">{{ scholar || '—' }}</dd>
                            </div>
                            <div>
                                <dt><Icon name="user" :size="16" />申请人</dt>
                                <dd>{{ name || '—' }}</dd>
                            </div>
                            <div>
                                <dt><Icon name="mail" :size="16" />联系邮箱</dt>
                                <dd class="mono">{{ email || '—' }}</dd>
                            </div>
                            <div>
                                <dt><Icon name="building" :size="16" />机构</dt>
                                <dd>{{ institution || '未填写' }}</dd>
                            </div>
                            <div>
                                <dt><Icon name="link" :size="16" />关联成果</dt>
                                <dd class="mono">{{ outputIds.length }} 项</dd>
                            </div>
                            <div>
                                <dt><Icon name="file" :size="16" />证明材料</dt>
                                <dd class="mono">{{ pickedFiles.length }} 份 · {{ formatBytes(totalBytes) }}</dd>
                            </div>
                        </dl>
                        <p v-if="statement.trim()" class="arc-quiet arc-confirm-statement">
                            <Icon name="edit" :size="16" />
                            <span>{{ statement.trim() }}</span>
                        </p>
                        <div class="arc-claim-actions">
                            <ActionButton type="button" text="上一步" size="sm" :disabled="busy" @click="back" />
                            <ActionButton
                                variant="signal"
                                type="button"
                                :text="busy ? '正在提交…' : '提交认领'"
                                size="sm"
                                @click="submit"
                            />
                        </div>
                    </div>
                </Transition>
            </fieldset>
        </section>
        </template>
    </div>
</template>