<script setup lang="ts">
/**
 * 页面 05 认领申请：真实上传材料、填写申请快照并提交 /api/v1/claims。
 * 申请成功只代表申请已记录，不授予管理资格；空材料进入待补件，驳回重提通过 previousApplicationId 关联历史申请。
 */
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import EvidenceUploader from '@/components/EvidenceUploader.vue'
import PageHeading from '@/components/PageHeading.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type { Claim, Evidence } from '@/api/contract'

const route = useRoute()
const steps = ['选择学者档案', '核对验证材料', '确认申请信息']

function queryString(key: string): string {
    const value = route.query[key]
    return typeof value === 'string' ? value : ''
}

const scholarId = ref(queryString('scholarId') || queryString('scholar'))
const previousApplicationId = ref(queryString('previousApplicationId') || queryString('previous'))
const step = ref(0)
const evidence = ref<Evidence[]>([])
const uploadBusy = ref(false)
const applicantName = ref('')
const institution = ref('')
const contactEmail = ref('')
const statement = ref('')
const selectedOutputIdsText = ref('')
const error = ref('')
const submitting = ref(false)
const submitted = ref<Claim | null>(null)
let submitIdempotencyKey: string | null = null

function resetKey(): void {
    submitIdempotencyKey = null
}

watch(
    [scholarId, evidence, previousApplicationId, applicantName, institution, contactEmail, statement, selectedOutputIdsText],
    resetKey,
    { deep: true },
)

function validEmail(value: string): boolean {
    return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(value)
}

function next(): void {
    error.value = ''
    if (step.value === 0 && !scholarId.value.trim()) {
        error.value = '请填写要认领的学者档案标识。'
        return
    }
    if (step.value === 1 && uploadBusy.value) {
        error.value = '请等待材料上传完成。'
        return
    }
    step.value++
}

function previous(): void {
    step.value--
    error.value = ''
}

function parseOutputIds(value: string): string[] {
    return [...new Set(value.split(/[,，\s]+/).map((item) => item.trim()).filter(Boolean))]
}

function submitError(errorValue: unknown): string {
    const apiError = toApiError(errorValue, '认领申请提交失败')
    const trace = apiError.traceId ? `（traceId: ${apiError.traceId}）` : ''
    if (apiError.isUnauthorized) return `请先登录后再提交认领申请${trace}`
    if (apiError.isConflict) {
        return `申请提交冲突：${apiError.message}。同一账号至多一个有效门户资格，或相同幂等键载荷不一致${trace}`
    }
    if (apiError.status === 422) return `申请字段不满足契约：${apiError.message}${trace}`
    if (apiError.status === 400) return `请求参数不合法：${apiError.message}${trace}`
    return `${apiError.message || '认领申请提交失败'}${trace}`
}

async function submit(): Promise<void> {
    if (submitting.value) return
    error.value = ''
    const name = applicantName.value.trim()
    const email = contactEmail.value.trim()
    if (!name) {
        error.value = '请填写申请人姓名。'
        return
    }
    if (!validEmail(email)) {
        error.value = '请填写有效的联系邮箱。'
        return
    }
    if (statement.value.length > 1024) {
        error.value = '申请说明不得超过 1024 个字符。'
        return
    }
    submitting.value = true
    submitIdempotencyKey ??= newIdempotencyKey()
    try {
        const result = await api.submitClaim(
            {
                scholarId: scholarId.value.trim(),
                evidenceIds: evidence.value.map((item) => item.id),
                previousApplicationId: previousApplicationId.value.trim() || null,
                applicantName: name,
                institution: institution.value.trim() || null,
                contactEmail: email,
                statement: statement.value.trim(),
                selectedOutputIds: parseOutputIds(selectedOutputIdsText.value),
            },
            submitIdempotencyKey,
        )
        submitted.value = result
        submitIdempotencyKey = null
    } catch (errorValue) {
        error.value = submitError(errorValue)
    } finally {
        submitting.value = false
    }
}

function restart(): void {
    step.value = 0
    submitted.value = null
    evidence.value = []
    previousApplicationId.value = ''
    applicantName.value = ''
    institution.value = ''
    contactEmail.value = ''
    statement.value = ''
    selectedOutputIdsText.value = ''
    error.value = ''
    submitIdempotencyKey = null
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="CLAIM / 05"
            en="CLAIM YOUR PROFILE"
            title="建立你的学术身份"
            description="找到属于你的档案，上传真实材料并了解人工审核流程。"
        />
        <div class="claim-layout">
            <section class="form-panel">
                <ol class="stepper">
                    <li
                        v-for="(label, i) in steps"
                        :key="label"
                        :class="{ 'is-current': i === step, 'is-complete': i < step }"
                        :aria-current="i === step ? 'step' : undefined"
                    >
                        <span class="mono">{{ i < step ? '✓' : '0' + (i + 1) }}</span><strong>{{
                            label
                        }}</strong>
                    </li>
                </ol>
                <template v-if="!submitted">
                    <form @submit.prevent="step < 2 ? next() : submit()">
                        <div v-if="step === 0" class="form-section">
                            <span class="eyebrow">01 / FIND YOUR PROFILE</span>
                            <h2>选择要认领的学者档案</h2>
                            <p class="muted">账号与学者是两个对象；提交申请需要登录，一个账号至多持有一个已认领学者身份。</p>
                            <label for="claim-scholar">目标学者档案标识</label>
                            <input id="claim-scholar" v-model="scholarId" type="text" placeholder="如 scholar-1" autocomplete="off" />
                            <label for="claim-previous">前次申请标识（驳回后重提时填写，可选）</label>
                            <input id="claim-previous" v-model="previousApplicationId" type="text" placeholder="历史申请 ID" autocomplete="off" />
                            <div class="notice">
                                <strong>申请成功不等于获得管理资格</strong>
                                <p>申请接收、材料核验与人工审核结果分别反馈；审核通过后才授予门户管理资格。</p>
                            </div>
                        </div>
                        <div v-else-if="step === 1" class="form-section">
                            <span class="eyebrow">02 / IDENTITY EVIDENCE</span>
                            <h2>上传身份验证材料</h2>
                            <p class="muted">
                                材料上传到服务端私有存储，服务端按实际文件内容校验 PDF / JPG / PNG 与字节上限。
                            </p>
                            <EvidenceUploader v-model:evidence="evidence" @busy="uploadBusy = $event" @error="error = $event" />
                            <p v-if="!evidence.length" class="notice" role="status">
                                未上传材料仍可继续提交，但申请会进入待补件（pending_conditions），不会直接进入人工审核。
                            </p>
                        </div>
                        <div v-else class="form-section">
                            <span class="eyebrow">03 / REVIEW YOUR REQUEST</span>
                            <h2>确认申请信息</h2>
                            <label for="claim-name">申请人姓名</label>
                            <input id="claim-name" v-model="applicantName" type="text" autocomplete="off" />
                            <label for="claim-institution">所属机构（可选）</label>
                            <input id="claim-institution" v-model="institution" type="text" autocomplete="off" />
                            <label for="claim-email">联系邮箱</label>
                            <input id="claim-email" v-model="contactEmail" type="email" autocomplete="off" />
                            <label for="claim-statement">申请说明（可选）</label>
                            <textarea id="claim-statement" v-model="statement" rows="4" />
                            <label for="claim-outputs">身份佐证成果 ID（逗号分隔，可选）</label>
                            <input id="claim-outputs" v-model="selectedOutputIdsText" type="text" placeholder="如 3101, 3102" />
                            <dl class="summary-list">
                                <div>
                                    <dt>目标档案</dt>
                                    <dd class="mono">{{ scholarId || '—' }}</dd>
                                </div>
                                <div>
                                    <dt>验证材料</dt>
                                    <dd>{{ evidence.length }} 份</dd>
                                </div>
                                <div>
                                    <dt>资格授予</dt>
                                    <dd>真实申请审核通过后授予</dd>
                                </div>
                            </dl>
                        </div>
                        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
                        <div class="form-actions">
                            <button v-if="step > 0" type="button" class="secondary-button" :disabled="submitting" @click="previous">
                                ← 上一步
                            </button>
                            <ActionButton
                                :text="step < 2 ? '下一步' : '提交认领申请'"
                                variant="signal"
                                type="submit"
                                :disabled="submitting || uploadBusy"
                            />
                        </div>
                    </form>
                </template>
                <div v-else class="preview-success">
                    <span class="success-symbol" aria-hidden="true">✓</span>
                    <span class="eyebrow">APPLICATION SUBMITTED</span>
                    <h2>认领申请已提交</h2>
                    <p>
                        申请状态：<strong>{{ submitted.status }}</strong><template v-if="submitted.queueState === 'held'">（竞争申请挂起）</template>。
                        提交成功只代表申请已记录，不代表获得管理资格。
                    </p>
                    <div class="request-id">
                        <span>申请编号</span><strong class="mono">{{ submitted.id }}</strong>
                    </div>
                    <p v-if="submitted.missingConditions.length" class="notice" role="status">
                        待补件条件：{{ submitted.missingConditions.join('；') }}
                    </p>
                    <p v-if="submitted.reviewReason" class="notice" role="status">
                        审核反馈：{{ submitted.reviewReason }}
                    </p>
                    <ol class="timeline">
                        <li class="is-done"><strong>申请已接收</strong><span>版本 {{ submitted.version }} · 提交时间 {{ submitted.submittedAt }}</span></li>
                        <li><strong>身份材料核验</strong><span>{{ submitted.status === 'pending_conditions' ? '待补件' : '等待人工核对' }}</span></li>
                        <li><strong>人工审核</strong><span>通过后才能维护门户</span></li>
                    </ol>
                    <div class="button-row">
                        <ActionButton text="重新填写" size="sm" @click="restart" />
                        <ActionButton :to="`/claim/status?id=${submitted.id}`" text="查看申请进度" size="sm" variant="signal" />
                    </div>
                </div>
            </section>
            <aside class="claim-guide dark-panel">
                <span class="eyebrow">A PROFILE OF YOUR OWN</span>
                <h2>让研究足迹，<br />成为你的名片。</h2>
                <p>将散落在不同来源的学术成果，整理到一个清晰的门户中。</p>
                <div class="profile-rule" />
                <h3>认领流程说明</h3>
                <ol>
                    <li>
                        <strong>材料核验</strong>
                        <p>材料上传由服务端校验实际文件内容；单件不超过 5,000,000 字节，同一申请合计不超过 20,000,000 字节。</p>
                    </li>
                    <li>
                        <strong>人工审核</strong>
                        <p>不自动通过；申请人不得审核本人申请，审核需逐项核对清晰、有效与一致。</p>
                    </li>
                    <li>
                        <strong>结果反馈</strong>
                        <p>可查看审核结果；驳回或超期后可提交一次申诉，或通过新申请并关联前次申请重新提交。</p>
                    </li>
                </ol>
                <div class="guide-note">材料在服务端私有存储保留：未绑定 24 小时，审核决定后 90 天。</div>
            </aside>
        </div>
    </div>
</template>
