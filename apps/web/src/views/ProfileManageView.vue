<script setup lang="ts">
/**
 * 门户维护页：读取学者门户、更新门户资料、设置可见性、查看完善度与关联成果。
 * 所有写操作携带服务端要求的 Idempotency-Key 与当前版本；403/409/422 分别给出明确反馈。
 * 新成果新增按契约最小字段提交；修改/解除关联需要成果版本，当前读契约未提供该字段，留待后续契约决策。
 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import PageHeading from '@/components/PageHeading.vue'
import PortalCompleteness from '@/components/PortalCompleteness.vue'
import StatePanel from '@/components/StatePanel.vue'
import VisibilityControl from '@/components/VisibilityControl.vue'
import { ApiError, api, newIdempotencyKey, toApiError } from '@/api/client'
import type {
    ChangeReceipt,
    CompletenessItem,
    DatePrecision,
    OutputPage,
    OutputSummary,
    OutputType,
    PortalCompleteness as PortalCompletenessData,
    PortalUpdate,
    ScholarPortal,
    TypeDetails,
} from '@/api/contract'
import { authorLine, formatRelatedDate, typeLabel } from '@/api/format'

type PanelStatus = 'idle' | 'loading' | 'ready' | 'forbidden' | 'notFound' | 'error'

const route = useRoute()
const router = useRouter()

const scholarIdInput = ref('')
const status = ref<PanelStatus>('idle')
const portal = ref<ScholarPortal | null>(null)
const failure = ref<ApiError | null>(null)
const tab = ref<'profile' | 'visibility' | 'outputs'>('profile')
const completenessHint = ref('')

const name = ref('')
const orcid = ref('')
const researchFieldsText = ref('')
const formMessage = ref('')
const formError = ref('')
const saving = ref(false)
let profileIdempotencyKey: string | null = null

const visibilityMessage = ref('')
const visibilityError = ref('')
const visibilityBusy = ref(false)
let visibilityIdempotencyKey: string | null = null

const completenessStatus = ref<PanelStatus>('idle')
const completenessItems = ref<CompletenessItem[]>([])
const completenessError = ref<ApiError | null>(null)

const outputStatus = ref<PanelStatus>('idle')
const outputs = ref<OutputSummary[]>([])
const outputTotal = ref(0)
const outputPage = ref(1)
const OUTPUT_PAGE_SIZE = 10
const outputError = ref<ApiError | null>(null)

const createType = ref<OutputType>('paper')
const createTitle = ref('')
const createDateValue = ref('')
const createPrecision = ref<DatePrecision>('year')
const createSources = ref('')
const createAbstract = ref('')
const createKeywords = ref('')
const createMessage = ref('')
const createError = ref('')
const creating = ref(false)
let createIdempotencyKey: string | null = null

const scholarId = computed(() => (typeof route.query.scholarId === 'string' ? route.query.scholarId : ''))

const outputTotalPages = computed(() =>
    Math.max(1, Math.ceil(outputTotal.value / OUTPUT_PAGE_SIZE)),
)

function errorText(error: ApiError, fallback: string): string {
    const trace = error.traceId ? `（traceId: ${error.traceId}）` : ''
    if (error.isForbidden) return `无权执行该维护操作：需要当前门户的有效维护授权${trace}`
    if (error.isConflict) {
        return `版本冲突或重复提交：${error.message}。请重新读取最新门户版本后重试${trace}`
    }
    if (error.status === 422) return `字段不满足契约约束：${error.message}${trace}`
    if (error.status === 400) return `请求参数不合法：${error.message}${trace}`
    return `${error.message || fallback}${trace}`
}

function parseFields(value: string): string[] {
    return [...new Set(value.split(/[,，;；]/).map((item) => item.trim()).filter(Boolean))]
}

async function loadPortal(): Promise<void> {
    const id = scholarId.value
    if (!id) {
        status.value = 'idle'
        portal.value = null
        return
    }
    status.value = 'loading'
    failure.value = null
    completenessStatus.value = 'idle'
    completenessItems.value = []
    outputStatus.value = 'idle'
    outputs.value = []
    formMessage.value = ''
    formError.value = ''
    visibilityMessage.value = ''
    visibilityError.value = ''
    createMessage.value = ''
    createError.value = ''
    profileIdempotencyKey = null
    visibilityIdempotencyKey = null
    createIdempotencyKey = null
    try {
        const data = await api.getScholarPortal(id)
        portal.value = data
        name.value = data.scholar.name
        orcid.value = data.scholar.orcid ?? ''
        researchFieldsText.value = (data.researchFields ?? []).join(', ')
        status.value = 'ready'
        tab.value = 'profile'
    } catch (error) {
        failure.value = toApiError(error, '门户读取失败')
        status.value = failure.value.isForbidden
            ? 'forbidden'
            : failure.value.isNotFound
              ? 'notFound'
              : 'error'
        return
    }
    void loadCompleteness()
    void loadOutputs(1)
}

async function loadCompleteness(): Promise<void> {
    if (!scholarId.value) return
    completenessStatus.value = 'loading'
    completenessError.value = null
    try {
        const data: PortalCompletenessData = await api.getPortalCompleteness(scholarId.value)
        completenessItems.value = Array.isArray(data.missingItems) ? data.missingItems : []
        completenessStatus.value = 'ready'
    } catch (error) {
        completenessError.value = toApiError(error, '完善提示读取失败')
        completenessStatus.value = completenessError.value.isForbidden
            ? 'forbidden'
            : completenessError.value.isNotFound
              ? 'notFound'
              : 'error'
    }
}

async function loadOutputs(nextPage: number): Promise<void> {
    if (!scholarId.value) return
    outputPage.value = nextPage
    outputStatus.value = 'loading'
    outputError.value = null
    try {
        const data: OutputPage = await api.listScholarOutputs(scholarId.value, {
            page: outputPage.value,
            size: OUTPUT_PAGE_SIZE,
        })
        outputs.value = Array.isArray(data.items) ? data.items : []
        outputTotal.value = Number.isFinite(data.total) ? data.total : 0
        outputStatus.value = 'ready'
    } catch (error) {
        outputError.value = toApiError(error, '成果读取失败')
        outputStatus.value = outputError.value.isForbidden
            ? 'forbidden'
            : outputError.value.isNotFound
              ? 'notFound'
              : 'error'
    }
}

function loadFromInput(): void {
    const id = scholarIdInput.value.trim()
    if (!id) return
    const resolved = router.resolve({ path: '/profile/manage', query: { scholarId: id } }).fullPath
    if (resolved === route.fullPath) void loadPortal()
    else void router.push({ path: '/profile/manage', query: { scholarId: id } })
}

function buildUpdatedBody(): PortalUpdate | null {
    if (!portal.value) return null
    const body: PortalUpdate = { version: portal.value.version }
    const trimmedName = name.value.trim()
    if (trimmedName !== '' && trimmedName !== portal.value.scholar.name) body.name = trimmedName
    const trimmedOrcid = orcid.value.trim()
    const originalOrcid = portal.value.scholar.orcid ?? ''
    if (trimmedOrcid !== originalOrcid) {
        body.orcid = trimmedOrcid === '' ? null : trimmedOrcid
        if (body.orcid !== null && !/^\d{4}-\d{4}-\d{4}-\d{3}[\dX]$/.test(body.orcid)) {
            formError.value = 'ORCID 格式应为 0000-0000-0000-000X。'
            return null
        }
    }
    const fields = parseFields(researchFieldsText.value)
    const originalFields = portal.value.researchFields ?? []
    if (fields.length !== originalFields.length || fields.some((item, index) => item !== originalFields[index])) {
        body.researchFields = fields
    }
    if (Object.keys(body).length < 2) {
        formError.value = '没有可保存的修改。'
        return null
    }
    return body
}

async function saveProfile(): Promise<void> {
    if (saving.value || !portal.value) return
    formMessage.value = ''
    formError.value = ''
    const body = buildUpdatedBody()
    if (!body) return
    saving.value = true
    profileIdempotencyKey ??= newIdempotencyKey()
    try {
        const receipt: ChangeReceipt = await api.updateScholarPortal(scholarId.value, body, profileIdempotencyKey)
        portal.value.version = receipt.version
        if (body.name !== undefined) portal.value.scholar.name = body.name
        if (body.orcid !== undefined) portal.value.scholar.orcid = body.orcid
        if (body.researchFields !== undefined) portal.value.researchFields = body.researchFields
        name.value = portal.value.scholar.name
        orcid.value = portal.value.scholar.orcid ?? ''
        researchFieldsText.value = (portal.value.researchFields ?? []).join(', ')
        profileIdempotencyKey = null
        formMessage.value = `门户资料已保存，当前版本 ${receipt.version}；变更已写入审计。`
        void loadCompleteness()
    } catch (error) {
        formError.value = errorText(toApiError(error, '门户资料保存失败'), '门户资料保存失败')
    } finally {
        saving.value = false
    }
}

async function saveVisibility(portalInformation: 'public' | 'restricted'): Promise<void> {
    if (visibilityBusy.value || !portal.value) return
    visibilityMessage.value = ''
    visibilityError.value = ''
    visibilityBusy.value = true
    visibilityIdempotencyKey ??= newIdempotencyKey()
    try {
        const receipt = await api.setPortalVisibility(
            scholarId.value,
            { version: portal.value.version, portalInformation, claimEvidence: 'authorized_only' },
            visibilityIdempotencyKey,
        )
        portal.value.version = receipt.version
        visibilityIdempotencyKey = null
        visibilityMessage.value = `可见性已更新为 ${portalInformation}，当前版本 ${receipt.version}。`
    } catch (error) {
        visibilityError.value = errorText(toApiError(error, '可见性保存失败'), '可见性保存失败')
    } finally {
        visibilityBusy.value = false
    }
}

function buildTypeDetails(): TypeDetails {
    if (createType.value === 'paper') {
        return { type: 'paper', doi: null, venue: null, keywords: [], citationCount: null }
    }
    if (createType.value === 'patent') {
        return {
            type: 'patent',
            patentNumber: null,
            inventors: [],
            applicants: [],
            applicationDate: { value: null, precision: 'unknown' },
            grantDate: { value: null, precision: 'unknown' },
            legalStatus: null,
        }
    }
    if (createType.value === 'project') {
        return {
            type: 'project',
            projectNumber: null,
            principal: null,
            institution: null,
            category: null,
            startDate: { value: null, precision: 'unknown' },
            endDate: { value: null, precision: 'unknown' },
        }
    }
    return {
        type: 'award',
        awardName: null,
        level: null,
        awardYear: null,
        recipients: [],
        institution: null,
        relatedOutputIds: [],
    }
}

function buildRelatedDate() {
    const value = createDateValue.value.trim()
    if (createPrecision.value === 'unknown') return { value: null, precision: 'unknown' as const }
    if (createPrecision.value === 'year' && !/^\d{4}$/.test(value)) return null
    if (createPrecision.value === 'month' && !/^\d{4}-(0[1-9]|1[0-2])$/.test(value)) return null
    if (createPrecision.value === 'day' && !/^\d{4}-\d{2}-\d{2}$/.test(value)) return null
    return { value, precision: createPrecision.value }
}

async function createNewOutput(): Promise<void> {
    if (creating.value || !portal.value) return
    createMessage.value = ''
    createError.value = ''
    const title = createTitle.value.trim()
    if (!title) {
        createError.value = '请填写成果标题。'
        return
    }
    const relatedDate = buildRelatedDate()
    if (!relatedDate) {
        createError.value = '日期值与所选精度不匹配（年 YYYY、月 YYYY-MM、日 YYYY-MM-DD）。'
        return
    }
    const sourceReferences = createSources.value
        .split(/[\n,，]/)
        .map((item) => item.trim())
        .filter(Boolean)
    if (sourceReferences.length === 0) {
        createError.value = '至少填写 1 条来源 URL。'
        return
    }
    const keywords = parseFields(createKeywords.value)
    creating.value = true
    createIdempotencyKey ??= newIdempotencyKey()
    try {
        const body = {
            type: createType.value,
            title,
            ...(createAbstract.value.trim() ? { abstract: createAbstract.value.trim() } : {}),
            ...(keywords.length ? { keywords } : {}),
            relatedDate,
            typeDetails: buildTypeDetails(),
            sourceReferences,
        }
        const receipt = await api.createOutput(scholarId.value, body, createIdempotencyKey)
        createIdempotencyKey = null
        createTitle.value = ''
        createDateValue.value = ''
        createPrecision.value = 'year'
        createSources.value = ''
        createAbstract.value = ''
        createKeywords.value = ''
        createMessage.value = `成果已新建并关联（ID ${receipt.id}，版本 ${receipt.version}）。`
        void loadCompleteness()
        void loadOutputs(1)
    } catch (error) {
        createError.value = errorText(toApiError(error, '新增成果失败'), '新增成果失败')
    } finally {
        creating.value = false
    }
}

function handleCompletenessAction(item: CompletenessItem): void {
    if (item.kind === 'missingField') {
        tab.value = 'profile'
        completenessHint.value =
            item.field === 'orcid'
                ? '请在“门户信息”中补充 ORCID 后保存。'
                : item.field === 'researchFields'
                  ? '请在“门户信息”中补充研究领域后保存。'
                  : '请在“门户信息”中补充缺失字段后保存。'
        return
    }
    if (item.kind === 'unlinkedOutput') {
        tab.value = 'outputs'
        completenessHint.value = `目标成果 #${item.targetId ?? '—'}：请在关联成果中核对并补充关联。`
        return
    }
    tab.value = 'outputs'
    completenessHint.value = `目标成果 #${item.targetId ?? '—'}：缺少来源追溯，请在成果详情核对来源。`
}

watch(
    () => [route.query.scholarId, route.query.kind, route.query.field, route.query.targetId],
    () => {
        const id = typeof route.query.scholarId === 'string' ? route.query.scholarId : ''
        scholarIdInput.value = id
        if (typeof route.query.field === 'string' || typeof route.query.targetId === 'string') {
            const kind = typeof route.query.kind === 'string' ? route.query.kind : ''
            const field = typeof route.query.field === 'string' ? route.query.field : ''
            const target = typeof route.query.targetId === 'string' ? route.query.targetId : ''
            completenessHint.value = `来自门户完善提示：${kind || '缺项'}${field ? ` / ${field}` : ''}${target ? ` / #${target}` : ''}`
        } else {
            completenessHint.value = ''
        }
        void loadPortal()
    },
    { immediate: true },
)
</script>
<template>
    <div class="workspace wrap">
        <PageHeading code="PROFILE EDIT / 12" en="MAINTAIN YOUR PROFILE" title="整理你的研究档案"
            description="已认领学者维护门户资料、可见性与关联成果；所有写操作由服务端校验对象权限、版本与幂等。">
            <RouterLink v-if="scholarId" class="text-link" :to="`/scholars/${scholarId}`">← 返回公开门户</RouterLink>
        </PageHeading>

        <StatePanel v-if="!scholarId" kind="empty" title="请选择要维护的学者门户"
            message="从学者门户的“维护门户”入口进入，或输入学者 ID 后读取。" />
        <form v-if="!scholarId" class="filter-bar" @submit.prevent="loadFromInput">
            <div>
                <label for="profile-scholar-id">学者 ID</label>
                <input id="profile-scholar-id" v-model="scholarIdInput" type="text" placeholder="如 scholar-1" />
            </div>
            <div class="filter-actions">
                <ActionButton text="读取门户" size="sm" variant="signal" type="submit" />
            </div>
        </form>

        <StatePanel v-else-if="status === 'loading'" kind="loading" title="正在读取门户" message="正在从网关读取学者档案、完善度与关联成果。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看该门户"
            message="当前身份没有访问该学者门户的权限。">
            <ActionButton text="重试" size="sm" @click="loadPortal" />
        </StatePanel>
        <StatePanel v-else-if="status === 'notFound'" kind="empty" title="未找到该学者档案"
            message="档案可能已合并、撤下或链接有误。">
            <ActionButton to="/scholars" text="返回学者目录" size="sm" />
        </StatePanel>
        <StatePanel v-else-if="status === 'error'" kind="error" title="门户维护暂时不可用"
            :message="`${failure?.message ?? '请求失败'}（traceId: ${failure?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="loadPortal" />
        </StatePanel>

        <div v-else-if="portal" class="detail-layout">
            <aside class="profile-panel dark-panel">
                <div class="record-meta">
                    <span class="mono">#{{ portal.scholar.id }}</span>
                    <span class="tag">{{ portal.scholar.claimState === 'claimed' ? '已认领' : '未认领' }}</span>
                </div>
                <h2>{{ portal.scholar.name }}</h2>
                <p>{{ portal.scholar.institutionNames.join('、') || '机构未详' }}</p>
                <div class="profile-rule" />
                <p class="fine-print">门户版本 <span class="mono">{{ portal.version }}</span>；写操作成功后版本会推进。</p>
                <p class="fine-print">完善提示是维护清单，不是学术评分或排名；公开门户不提供字段级可见性开关。</p>
                <ActionButton :to="`/scholars/${portal.scholar.id}`" text="查看公开门户" size="sm" />
                <div class="section-heading">
                    <div>
                        <span class="eyebrow">COMPLETENESS</span>
                        <h2>完善提示</h2>
                    </div>
                </div>
                <p v-if="completenessHint" class="notice" role="status">{{ completenessHint }}</p>
                <PortalCompleteness :items="completenessItems" :status="completenessStatus"
                    :error="completenessError" @retry="loadCompleteness" @action="handleCompletenessAction" />
            </aside>

            <section class="content-panel">
                <div class="pill-tabs" aria-label="维护内容">
                    <button type="button" :class="{ 'is-active': tab === 'profile' }"
                        :aria-pressed="tab === 'profile'" @click="tab = 'profile'">门户信息</button>
                    <button type="button" :class="{ 'is-active': tab === 'visibility' }"
                        :aria-pressed="tab === 'visibility'" @click="tab = 'visibility'">可见性</button>
                    <button type="button" :class="{ 'is-active': tab === 'outputs' }"
                        :aria-pressed="tab === 'outputs'" @click="tab = 'outputs'">关联成果</button>
                </div>

                <form v-if="tab === 'profile'" @submit.prevent="saveProfile">
                    <h2>公开门户信息</h2>
                    <label for="profile-name">姓名</label>
                    <input id="profile-name" v-model="name" type="text" autocomplete="off" />
                    <label for="profile-orcid">ORCID</label>
                    <input id="profile-orcid" v-model="orcid" type="text" placeholder="0000-0000-0000-0000" />
                    <label for="profile-fields">研究领域代码（逗号分隔）</label>
                    <input id="profile-fields" v-model="researchFieldsText" type="text" placeholder="如 0812, 0810" />
                    <p class="fine-print">只能维护本人门户及授权关联成果；共同署名不会自动产生管理资格。保存时只提交发生变化的字段与当前门户版本。</p>
                    <p v-if="formError" class="notice" role="alert">{{ formError }}</p>
                    <p v-if="formMessage" class="notice" role="status">{{ formMessage }}</p>
                    <ActionButton text="保存门户资料" size="sm" variant="signal" type="submit" :disabled="saving" />
                </form>

                <div v-else-if="tab === 'visibility'">
                    <VisibilityControl :version="portal.version" :busy="visibilityBusy" :error="visibilityError"
                        :message="visibilityMessage" @submit="saveVisibility" />
                </div>

                <div v-else>
                    <h2>关联成果</h2>
                    <p class="muted">
                        读取该门户的公开成果；新增、修改与解除关联须由服务端校验对象权限与版本，修改/解除需要成果版本字段。
                    </p>
                    <StatePanel v-if="outputStatus === 'loading'" kind="loading" title="正在读取关联成果" message="正在从网关读取成果。" />
                    <StatePanel v-else-if="outputStatus === 'forbidden'" kind="forbidden" title="无权查看关联成果"
                        message="当前身份没有访问该成果列表的权限。" />
                    <StatePanel v-else-if="outputStatus === 'error'" kind="error" title="关联成果暂时不可用"
                        :message="`${outputError?.message ?? '请求失败'}（traceId: ${outputError?.traceId ?? '—'}）`">
                        <ActionButton text="重试" size="sm" @click="loadOutputs(outputPage)" />
                    </StatePanel>
                    <StatePanel v-else-if="outputStatus === 'ready' && outputs.length === 0" kind="empty"
                        title="暂无关联成果" message="当前门户没有可公开的关联成果。" />
                    <template v-else-if="outputStatus === 'ready'">
                        <div class="output-list">
                            <article v-for="item in outputs" :key="item.id" class="manage-record">
                                <div>
                                    <span class="mono">{{ item.id }}</span>
                                    <h3><RouterLink :to="`/outputs/${item.id}`">{{ item.title }}</RouterLink></h3>
                                    <p class="fine-print">
                                        {{ typeLabel(item.type) }} · {{ formatRelatedDate(item.relatedDate) }} · {{ authorLine(item.authors.map((author) => author.name)) }}
                                    </p>
                                </div>
                            </article>
                        </div>
                        <div v-if="outputTotal > OUTPUT_PAGE_SIZE" class="pagination">
                            <span>第 {{ outputPage }} / {{ outputTotalPages }} 页，共 {{ outputTotal }} 条</span>
                            <nav aria-label="关联成果分页">
                                <button type="button" :disabled="outputPage <= 1" aria-label="上一页"
                                    @click="loadOutputs(outputPage - 1)">‹</button>
                                <button type="button" :disabled="outputPage >= outputTotalPages" aria-label="下一页"
                                    @click="loadOutputs(outputPage + 1)">›</button>
                            </nav>
                        </div>
                    </template>

                    <form class="manage-form" @submit.prevent="createNewOutput">
                        <h3>新增关联成果</h3>
                        <label for="create-type">成果类型</label>
                        <select id="create-type" v-model="createType">
                            <option value="paper">论文</option>
                            <option value="patent">专利</option>
                            <option value="project">项目</option>
                            <option value="award">获奖</option>
                        </select>
                        <label for="create-title">标题（必填）</label>
                        <input id="create-title" v-model="createTitle" type="text" autocomplete="off" />
                        <label for="create-precision">来源日期精度</label>
                        <select id="create-precision" v-model="createPrecision">
                            <option value="year">年</option>
                            <option value="month">月</option>
                            <option value="day">日</option>
                            <option value="unknown">未知</option>
                        </select>
                        <label for="create-date">来源日期值</label>
                        <input id="create-date" v-model="createDateValue" type="text" placeholder="未知可留空；年 YYYY，月 YYYY-MM，日 YYYY-MM-DD" />
                        <label for="create-sources">来源 URL（至少 1 条，换行分隔）</label>
                        <textarea id="create-sources" v-model="createSources" rows="3" placeholder="https://example.org/record/1" />
                        <label for="create-abstract">摘要（可选）</label>
                        <textarea id="create-abstract" v-model="createAbstract" rows="3" />
                        <label for="create-keywords">关键词（逗号分隔，可选）</label>
                        <input id="create-keywords" v-model="createKeywords" type="text" />
                        <p class="fine-print">新增成果只写入当前门户的授权成果范围，不改变其他署名与来源追溯；请求携带幂等键防重复提交。</p>
                        <p v-if="createError" class="notice" role="alert">{{ createError }}</p>
                        <p v-if="createMessage" class="notice" role="status">{{ createMessage }}</p>
                        <ActionButton text="新增成果" size="sm" variant="signal" type="submit" :disabled="creating" />
                    </form>
                </div>
            </section>
        </div>
    </div>
</template>
