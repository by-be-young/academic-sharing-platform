<script setup lang="ts">
/**
 * 页面 07 采集任务管理：任务六态列表、任务详情、停止/重开动作与新建任务。
 * 采集成功与下游检索/统计就绪分开展示；写操作携带当前版本与 Idempotency-Key，不伪造进度。
 */
import { computed, ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import AdminNav from '@/components/AdminNav.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type {
    CollectionStatus,
    CollectionTask,
    CollectionTaskAction,
    SourceRegistration,
    SourceValidation,
} from '@/api/contract'
import { formatAsOf } from '@/api/format'
import { collectionStatusLabel, downstreamLabel } from '@/api/labels'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'unauthorized' | 'forbidden' | 'notFound' | 'error'

const PAGE_SIZE = 20
const STATUS_OPTIONS: Array<{ value: CollectionStatus | ''; label: string }> = [
    { value: '', label: '全部' },
    { value: 'PENDING', label: '待执行' },
    { value: 'RUNNING', label: '运行中' },
    { value: 'SUCCESS', label: '成功' },
    { value: 'FAILED', label: '失败' },
    { value: 'RETRYING', label: '重试中' },
    { value: 'STOPPED', label: '已停止' },
]

const tasksStatus = ref<LoadStatus>('idle')
const tasks = ref<CollectionTask[]>([])
const total = ref(0)
const page = ref(1)
const filter = ref<CollectionStatus | ''>('')
const tasksError = ref<ReturnType<typeof toApiError> | null>(null)

const selectedId = ref('')
const selectedTask = ref<CollectionTask | null>(null)
const detailStatus = ref<LoadStatus>('idle')
const detailError = ref<ReturnType<typeof toApiError> | null>(null)

const sourcesStatus = ref<LoadStatus>('idle')
const sources = ref<SourceRegistration[]>([])
const sourcesError = ref<ReturnType<typeof toApiError> | null>(null)
const createSourceId = ref('')
const createMode = ref<'full' | 'incremental'>('full')
const showForm = ref(false)
const createBusy = ref(false)
const createError = ref('')
const createMessage = ref('')
let createKey: string | null = null

const validationStatus = ref<IdleStatus>('idle')
type IdleStatus = 'idle' | 'loading' | 'ready' | 'error'
const validation = ref<SourceValidation | null>(null)
const validationError = ref<ReturnType<typeof toApiError> | null>(null)

const actionReason = ref('')
const actionBusy = ref(false)
const actionError = ref('')
const actionMessage = ref('')
let actionKey: string | null = null

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))
const pageCounts = computed(() => ({
    all: tasks.value.length,
    running: tasks.value.filter((task) => task.status === 'RUNNING').length,
    success: tasks.value.filter((task) => task.status === 'SUCCESS').length,
    failed: tasks.value.filter((task) => task.status === 'FAILED').length,
}))
const canStop = computed(
    () =>
        selectedTask.value !== null &&
        ['PENDING', 'RUNNING', 'RETRYING'].includes(selectedTask.value.status) &&
        selectedTask.value.operation === null,
)
const canReopen = computed(() => selectedTask.value?.status === 'FAILED')
const selectedSource = computed(() => sources.value.find((item) => item.id === createSourceId.value) ?? null)

function errorStatus(error: ReturnType<typeof toApiError>): LoadStatus {
    if (error.isUnauthorized) return 'unauthorized'
    if (error.isForbidden) return 'forbidden'
    if (error.isNotFound) return 'notFound'
    return 'error'
}

function errorMessage(errorValue: unknown, fallback: string): string {
    const error = toApiError(errorValue, fallback)
    const trace = error.traceId ? `（traceId: ${error.traceId}）` : ''
    if (error.isUnauthorized) return `请先登录并具备采集管理权限${trace}`
    if (error.isForbidden) return `无权执行该采集操作：${error.message}${trace}`
    if (error.isConflict) {
        return `任务版本或状态冲突：${error.message}。请刷新任务后重试；不同幂等键的重复执行将被拒绝${trace}`
    }
    if (error.status === 503) return `消息中间件或服务不可用：${error.message}${trace}`
    if (error.status === 400) return `任务参数不合法：${error.message}${trace}`
    return `${error.message || fallback}${trace}`
}

async function loadTasks(): Promise<void> {
    tasksStatus.value = 'loading'
    tasksError.value = null
    try {
        const data = await api.listCollectionTasks({
            ...(filter.value ? { status: filter.value } : {}),
            page: page.value,
            size: PAGE_SIZE,
        })
        tasks.value = Array.isArray(data.items) ? data.items : []
        total.value = Number.isFinite(data.total) ? data.total : 0
        tasksStatus.value = 'ready'
        if (tasks.value.length && !tasks.value.some((task) => task.id === selectedId.value)) {
            await selectTask(tasks.value[0].id)
        } else if (tasks.value.length) {
            await loadDetail(selectedId.value)
        } else {
            selectedId.value = ''
            selectedTask.value = null
            detailStatus.value = 'idle'
        }
    } catch (error) {
        tasksError.value = toApiError(error, '采集任务列表读取失败')
        tasksStatus.value = errorStatus(tasksError.value)
    }
}

async function loadDetail(id: string): Promise<void> {
    if (!id) {
        detailStatus.value = 'idle'
        selectedTask.value = null
        return
    }
    detailStatus.value = 'loading'
    detailError.value = null
    try {
        selectedTask.value = await api.getCollectionTask(id)
        detailStatus.value = 'ready'
    } catch (error) {
        detailError.value = toApiError(error, '采集任务详情读取失败')
        detailStatus.value = errorStatus(detailError.value)
    }
}

async function selectTask(id: string): Promise<void> {
    selectedId.value = id
    actionReason.value = ''
    actionError.value = ''
    actionMessage.value = ''
    actionKey = null
    await loadDetail(id)
}

function applyFilter(value: CollectionStatus | ''): void {
    filter.value = value
    page.value = 1
    void loadTasks()
}

function changePage(next: number): void {
    if (next < 1 || next > totalPages.value) return
    page.value = next
    void loadTasks()
}

async function refreshSelected(): Promise<void> {
    if (selectedId.value) await loadDetail(selectedId.value)
    await loadTasks()
}

async function loadSources(): Promise<void> {
    sourcesStatus.value = 'loading'
    sourcesError.value = null
    try {
        const data = await api.listSourceRegistrations({ page: 1, size: 100 })
        sources.value = Array.isArray(data.items) ? data.items : []
        sourcesStatus.value = 'ready'
        if (!createSourceId.value && sources.value.length) createSourceId.value = sources.value[0].id
    } catch (error) {
        sourcesError.value = toApiError(error, '数据源登记读取失败')
        sourcesStatus.value = errorStatus(sourcesError.value)
    }
}

function resetCreateKey(): void {
    createKey = null
    validation.value = null
    validationError.value = null
    validationStatus.value = 'idle'
}

async function validateSource(): Promise<void> {
    if (!selectedSource.value) return
    validationStatus.value = 'loading'
    validationError.value = null
    validation.value = null
    try {
        validation.value = await api.validateSourceRegistration(
            selectedSource.value.id,
            selectedSource.value.configVersion,
        )
        validationStatus.value = 'ready'
    } catch (error) {
        validationError.value = toApiError(error, '数据源准入校验失败')
        validationStatus.value = 'error'
    }
}

async function createTask(): Promise<void> {
    if (createBusy.value) return
    createError.value = ''
    createMessage.value = ''
    if (!createSourceId.value) {
        createError.value = '请先选择已登记的数据源。'
        return
    }
    createBusy.value = true
    createKey ??= newIdempotencyKey()
    try {
        const result = await api.createCollectionTask(
            {
                sourceId: createSourceId.value,
                mode: createMode.value,
                windowStart: null,
                windowEnd: null,
            },
            createKey,
        )
        createKey = null
        createMessage.value = `采集任务已受理：${result.id}（状态 ${collectionStatusLabel(result.status)}，版本 ${result.version}）`
        selectedId.value = result.id
        page.value = 1
        filter.value = ''
        await loadTasks()
        await loadDetail(result.id)
        showForm.value = false
    } catch (error) {
        createError.value = errorMessage(error, '创建采集任务失败')
    } finally {
        createBusy.value = false
    }
}

async function act(action: 'stop' | 'reopen'): Promise<void> {
    if (actionBusy.value || !selectedTask.value) return
    actionError.value = ''
    actionMessage.value = ''
    const reason = actionReason.value.trim()
    if (!reason) {
        actionError.value = '必须填写操作依据。'
        return
    }
    actionBusy.value = true
    actionKey ??= newIdempotencyKey()
    try {
        const body: CollectionTaskAction = { action, version: selectedTask.value.version, reason }
        const result = await api.actOnCollectionTask(selectedTask.value.id, body, actionKey)
        actionKey = null
        selectedTask.value = result
        actionMessage.value = `${action === 'stop' ? '停止' : '重开'}动作已受理（状态 ${collectionStatusLabel(result.status)}，版本 ${result.version}${result.operation ? `，动作状态 ${result.operation.state}` : ''}）`
        actionReason.value = ''
        await loadTasks()
    } catch (error) {
        actionError.value = errorMessage(error, action === 'stop' ? '停止任务失败' : '重开任务失败')
    } finally {
        actionBusy.value = false
    }
}

void loadTasks()
void loadSources()
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="WORKSPACE / 06"
            en="COLLECTION CONTROL"
            title="采集任务管理"
            description="追踪任务进度、失败原因与下游状态。"
        >
            <ActionButton text="新建采集任务" variant="signal" size="sm" @click="showForm = !showForm" />
        </PageHeading>
        <AdminNav />
        <p v-if="createMessage" class="notice" role="status">{{ createMessage }}</p>

        <div v-if="showForm" class="inline-form">
            <form @submit.prevent="createTask">
                <h2>新建采集任务</h2>
                <StatePanel v-if="sourcesStatus === 'loading'" kind="loading" title="正在读取数据源" message="正在读取已登记数据源。" />
                <StatePanel v-else-if="sourcesStatus === 'forbidden'" kind="forbidden" title="无权读取数据源"
                    message="当前账号没有采集管理权限。" />
                <StatePanel v-else-if="sourcesStatus === 'error'" kind="error" title="数据源登记暂时不可用"
                    :message="`${sourcesError?.message ?? '请求失败'}（traceId: ${sourcesError?.traceId ?? '—'}）`">
                    <ActionButton text="重试" size="sm" @click="loadSources" />
                </StatePanel>
                <template v-else-if="sourcesStatus === 'ready'">
                    <div class="form-grid">
                        <div>
                            <label for="task-source">已登记数据源</label>
                            <select id="task-source" v-model="createSourceId" @change="resetCreateKey">
                                <option value="">请选择数据源</option>
                                <option v-for="source in sources" :key="source.id" :value="source.id">
                                    {{ source.name }} · {{ source.permissionStatus }}
                                </option>
                            </select>
                        </div>
                        <div>
                            <label for="task-mode">采集模式</label>
                            <select id="task-mode" v-model="createMode" @change="resetCreateKey">
                                <option value="full">全量</option>
                                <option value="incremental">增量</option>
                            </select>
                        </div>
                    </div>
                    <dl v-if="selectedSource" class="summary-list">
                        <div>
                            <dt>准入状态</dt>
                            <dd>{{ selectedSource.permissionStatus }} · 源状态 {{ selectedSource.status }}</dd>
                        </div>
                        <div>
                            <dt>robots / 许可 / 限速</dt>
                            <dd>
                                {{ selectedSource.robotsAllowed === null ? '未登记' : String(selectedSource.robotsAllowed) }} /
                                {{ selectedSource.license ?? '未登记' }} /
                                {{ selectedSource.rateLimit ?? '未登记' }}
                            </dd>
                        </div>
                        <div>
                            <dt>配置版本</dt>
                            <dd class="mono">{{ selectedSource.configVersion }}</dd>
                        </div>
                    </dl>
                    <p v-if="validationStatus === 'ready' && validation" class="notice"
                        :role="validation.eligible ? 'status' : 'alert'">
                        准入校验：{{ validation.eligible ? '符合准入条件' : '不满足准入条件' }}
                        <template v-if="validation.reasons.length">；原因：{{ validation.reasons.join('；') }}</template>
                    </p>
                    <p v-if="validationStatus === 'error'" class="form-error" role="alert">
                        准入校验失败：{{ validationError?.message ?? '请求失败' }}（traceId: {{ validationError?.traceId ?? '—' }}）
                    </p>
                    <p class="muted">窗口参数未填写时按全量/增量默认受理；任务受理返回 202，后续通过查询获取执行结果。</p>
                    <p v-if="createError" class="form-error" role="alert">{{ createError }}</p>
                    <div class="button-row">
                        <ActionButton text="校验数据源准入" size="sm" :disabled="!selectedSource || validationStatus === 'loading'"
                            @click="validateSource" />
                        <ActionButton text="提交采集任务" size="sm" variant="signal" type="submit" :disabled="createBusy" />
                        <button type="button" class="secondary-button" @click="showForm = false">取消</button>
                    </div>
                </template>
            </form>
        </div>

        <StatePanel v-if="tasksStatus === 'loading' && !tasks.length" kind="loading" title="正在读取采集任务" message="正在从网关读取任务列表。" />
        <StatePanel v-else-if="tasksStatus === 'unauthorized'" kind="forbidden" title="需要登录后管理采集"
            message="采集任务只向具有采集管理权限的账号开放。" />
        <StatePanel v-else-if="tasksStatus === 'forbidden'" kind="forbidden" title="无权访问采集任务"
            message="当前账号没有采集管理权限。" />
        <StatePanel v-else-if="tasksStatus === 'error' && !tasks.length" kind="error" title="采集任务暂时不可用"
            :message="`${tasksError?.message ?? '请求失败'}（traceId: ${tasksError?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="loadTasks" />
        </StatePanel>
        <template v-else>
            <div class="admin-metrics">
                <div>
                    <span>当前页任务</span>
                    <strong class="mono">{{ String(pageCounts.all).padStart(2, '0') }}</strong>
                </div>
                <div>
                    <span>当前页运行中</span>
                    <strong class="mono">{{ String(pageCounts.running).padStart(2, '0') }}</strong>
                </div>
                <div>
                    <span>当前页成功</span>
                    <strong class="mono">{{ String(pageCounts.success).padStart(2, '0') }}</strong>
                </div>
                <div>
                    <span>当前页需要关注</span>
                    <strong class="mono">{{ String(pageCounts.failed).padStart(2, '0') }}</strong>
                </div>
            </div>
            <div class="pill-tabs" aria-label="任务状态">
                <button
                    v-for="option in STATUS_OPTIONS"
                    :key="option.value || 'all'"
                    type="button"
                    :class="{ 'is-active': filter === option.value }"
                    :aria-pressed="filter === option.value"
                    @click="applyFilter(option.value)"
                >
                    {{ option.label }}
                </button>
            </div>
            <p v-if="tasksError && tasks.length" class="form-error" role="alert">
                刷新失败：{{ tasksError.message }}（traceId: {{ tasksError.traceId ?? '—' }}），当前保留上次结果。
            </p>
            <StatePanel v-if="tasksStatus === 'ready' && tasks.length === 0" kind="empty" title="该状态下暂无任务"
                message="切换状态或新建采集任务。" />
            <div v-else class="queue-layout">
                <section class="queue-list" aria-label="采集任务列表">
                    <button
                        v-for="task in tasks"
                        :key="task.id"
                        type="button"
                        class="queue-item"
                        :class="{ 'is-selected': selectedId === task.id }"
                        :aria-pressed="selectedId === task.id"
                        @click="selectTask(task.id)"
                    >
                        <div class="record-meta">
                            <span class="mono">{{ task.id }}</span>
                            <span class="status-label" :class="{ 'is-danger': task.status === 'FAILED' }">
                                {{ collectionStatusLabel(task.status) }}
                            </span>
                        </div>
                        <strong>采集任务 · 尝试 {{ task.attempt }}</strong>
                        <small>版本 {{ task.version }} · 下游 {{ downstreamLabel(task.downstream.indexState) }} / {{ downstreamLabel(task.downstream.statsState) }}</small>
                        <div class="progress-track" role="progressbar" :aria-label="`任务 ${task.id} 进度`"
                            :aria-valuenow="task.processed" :aria-valuemin="0" :aria-valuemax="task.total || 1">
                            <span :style="{ width: task.total ? Math.min(100, (task.processed / task.total) * 100) + '%' : '0%' }" />
                        </div>
                        <span class="mono">{{ task.processed }} / {{ task.total ?? '待确定' }}</span>
                    </button>
                    <div v-if="total > PAGE_SIZE" class="pagination">
                        <span>第 {{ page }} / {{ totalPages }} 页，共 {{ total }} 条</span>
                        <nav aria-label="采集任务分页">
                            <button type="button" :disabled="page <= 1" aria-label="上一页" @click="changePage(page - 1)">‹</button>
                            <button type="button" :disabled="page >= totalPages" aria-label="下一页" @click="changePage(page + 1)">›</button>
                        </nav>
                    </div>
                </section>
                <section class="queue-detail">
                    <StatePanel v-if="detailStatus === 'loading'" kind="loading" title="正在读取任务详情" message="正在读取任务进度与下游状态。" />
                    <StatePanel v-else-if="detailStatus === 'forbidden'" kind="forbidden" title="无权查看该任务"
                        message="当前账号没有访问该任务的权限。" />
                    <StatePanel v-else-if="detailStatus === 'notFound'" kind="empty" title="未找到该任务"
                        message="任务可能不存在或已被移除。">
                        <ActionButton text="刷新列表" size="sm" @click="loadTasks" />
                    </StatePanel>
                    <StatePanel v-else-if="detailStatus === 'error'" kind="error" title="任务详情暂时不可用"
                        :message="`${detailError?.message ?? '请求失败'}（traceId: ${detailError?.traceId ?? '—'}）`">
                        <ActionButton text="重试" size="sm" @click="loadDetail(selectedId)" />
                    </StatePanel>
                    <template v-else-if="selectedTask">
                        <div class="eyebrow">TASK INSPECTOR / {{ selectedTask.id }}</div>
                        <div class="heading-line">
                            <h2>采集任务详情</h2>
                            <span class="tag">{{ collectionStatusLabel(selectedTask.status) }}</span>
                        </div>
                        <dl class="summary-list">
                            <div>
                                <dt>结果状态</dt>
                                <dd>{{ selectedTask.resultStatus ?? '尚未形成结果' }}</dd>
                            </div>
                            <div>
                                <dt>已处理 / 总数</dt>
                                <dd class="mono">{{ selectedTask.processed }} / {{ selectedTask.total ?? '待确定（未知总量不显示为 0）' }}</dd>
                            </div>
                            <div>
                                <dt>抓取 / 失败</dt>
                                <dd class="mono">{{ selectedTask.fetched }} / {{ selectedTask.failed }}</dd>
                            </div>
                            <div>
                                <dt>下游检索 / 统计</dt>
                                <dd>{{ downstreamLabel(selectedTask.downstream.indexState) }} / {{ downstreamLabel(selectedTask.downstream.statsState) }}</dd>
                            </div>
                            <div>
                                <dt>实际更新时间</dt>
                                <dd>{{ formatAsOf(selectedTask.progressUpdatedAt) }}</dd>
                            </div>
                            <div>
                                <dt>尝试 / 版本</dt>
                                <dd class="mono">{{ selectedTask.attempt }} / {{ selectedTask.version }}</dd>
                            </div>
                            <div v-if="selectedTask.operation">
                                <dt>当前动作</dt>
                                <dd>{{ selectedTask.operation.action }} · {{ selectedTask.operation.state }}（不等于已停止）</dd>
                            </div>
                        </dl>
                        <div v-if="selectedTask.failureReasons.length" class="notice danger-notice" role="alert">
                            <strong>失败原因</strong>
                            <ul>
                                <li v-for="reason in selectedTask.failureReasons" :key="reason">{{ reason }}</li>
                            </ul>
                        </div>
                        <p class="notice" role="status">采集成功不等于下游可用：检索与统计就绪状态分别反馈。</p>
                        <div class="button-row">
                            <ActionButton text="刷新任务" size="sm" @click="refreshSelected" />
                        </div>
                        <form v-if="canStop || canReopen" @submit.prevent="act(canStop ? 'stop' : 'reopen')">
                            <label for="collection-action-reason">操作依据</label>
                            <textarea id="collection-action-reason" v-model="actionReason" rows="3"
                                placeholder="填写停止或重开的具体依据" @input="actionKey = null" />
                            <p v-if="actionError" class="form-error" role="alert">{{ actionError }}</p>
                            <p v-if="actionMessage" class="notice" role="status">{{ actionMessage }}</p>
                            <div class="form-actions">
                                <ActionButton v-if="canStop" text="停止任务" size="sm" type="submit" :disabled="actionBusy" />
                                <ActionButton v-if="canReopen" text="重开任务" size="sm" type="submit" variant="signal"
                                    :disabled="actionBusy" />
                            </div>
                        </form>
                        <p v-else class="muted">终态任务不提供停止操作；仅失败任务可人工重开。</p>
                    </template>
                    <p v-else class="muted">从左侧选择一条任务查看详情。</p>
                </section>
            </div>
        </template>
    </div>
</template>
