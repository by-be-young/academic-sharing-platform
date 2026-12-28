<script setup lang="ts">
import { onMounted, ref } from 'vue'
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
import { useTask } from '@/api/task'

/**
 * 采集任务管理：创建任务、按状态药丸筛选，列表用状态灯、信号黄进度条与下游三段回执表达进度；
 * 停止与重开携带服务端最新版本，操作理由必填。
 */
const { busy, failed, message, error, run } = useTask()
/** 访客只展示访问门禁，不请求采集任务列表；无权限账号直接提示无权限，不渲染表单与筛选。 */
const signedIn = Boolean(session.accessToken)
const forbidden = ref(signedIn && !hasPermission('collection:manage'))
async function act(job: () => Promise<void>) {
    await run(job)
    if (error.value instanceof ApiError && error.value.status === 403) forbidden.value = true
}

const page = ref(1), total = ref(0), rows = ref<api.CollectionTask[]>([])
const status = ref<api.CollectionTask['status']>(), sourceId = ref('')
const mode = ref<api.CollectionTaskRequest['mode']>('incremental')
const reasons = ref<Record<string, string>>({})
const sourceInput = ref<HTMLInputElement | null>(null)

const states: Record<api.CollectionTask['status'], string> = {
    PENDING: '等待中',
    RUNNING: '运行中',
    SUCCESS: '成功',
    FAILED: '失败',
    RETRYING: '重试中',
    STOPPED: '已停止',
}

interface StateVisual {
    label: string
    tone: StatusTone
    icon: IconName
    lamp: string
    progress: string
}

const stateVisual: Record<api.CollectionTask['status'], StateVisual> = {
    PENDING: { label: '等待中', tone: 'neutral', icon: 'clock', lamp: 'is-idle', progress: 'is-idle' },
    RUNNING: { label: '运行中', tone: 'info', icon: 'running', lamp: 'is-info is-pulse', progress: 'is-signal' },
    SUCCESS: { label: '成功', tone: 'success', icon: 'success', lamp: 'is-success', progress: 'is-success' },
    FAILED: { label: '失败', tone: 'danger', icon: 'failure', lamp: 'is-danger', progress: 'is-danger' },
    RETRYING: { label: '重试中', tone: 'signal', icon: 'refresh', lamp: 'is-signal is-pulse', progress: 'is-signal' },
    STOPPED: { label: '已停止', tone: 'neutral', icon: 'stopped', lamp: 'is-idle', progress: 'is-idle' },
}

const modeOptions: SegmentedOption[] = [
    { value: 'incremental', label: '增量', icon: 'plus' },
    { value: 'full', label: '全量', icon: 'database' },
]

const statusOptions: Array<{ value?: api.CollectionTask['status']; label: string; lamp?: string }> = [
    { value: undefined, label: '全部' },
    ...(Object.keys(states) as api.CollectionTask['status'][]).map((key) => ({
        value: key,
        label: states[key],
        lamp: stateVisual[key].lamp,
    })),
]

const downstreamLabels: Record<api.CollectionTask['downstream']['indexState'], string> = {
    pending: '待处理',
    processing: '处理中',
    ready: '就绪',
    failed: '失败',
}

const resultLabels: Record<NonNullable<api.CollectionTask['resultStatus']>, string> = {
    complete: '完成',
    partial_success: '部分成功',
}

const operationActionLabels: Record<NonNullable<api.CollectionTask['operation']>['action'], string> = {
    stop: '停止',
    reopen: '重新开启',
}

const operationStateLabels: Record<NonNullable<api.CollectionTask['operation']>['state'], string> = {
    accepted: '已受理',
    processing: '处理中',
    completed: '已完成',
}

function downstreamLabel(state: api.CollectionTask['downstream']['indexState']): string {
    return downstreamLabels[state] ?? state
}

function percent(task: api.CollectionTask): number | null {
    if (!task.total || task.total <= 0) return null
    return Math.min(100, Math.max(0, Math.round((task.processed / task.total) * 100)))
}

async function refresh(next: number) {
    rows.value = []
    const data = await api.listCollectionTasks({ page: next, size: 20, status: status.value })
    rows.value = data.items
    total.value = data.total
    page.value = data.page
}
function load(next: number) {
    if (forbidden.value) return
    void act(() => refresh(next))
}
function selectStatus(next?: api.CollectionTask['status']) {
    if (status.value === next) return
    status.value = next
    load(1)
}
function clearStatus() { selectStatus(undefined) }
function focusSource() { sourceInput.value?.focus() }
onMounted(() => {
    if (signedIn && !forbidden.value) load(1)
})
function create() {
    act(async () => {
        const task = await api.createCollectionTask({ sourceId: sourceId.value, mode: mode.value, windowStart: null, windowEnd: null })
        sourceId.value = ''
        status.value = undefined
        await refresh(1)
        message.value = '已创建任务 ' + task.id
    })
}
function change(task: api.CollectionTask) {
    act(async () => {
        const action = ['FAILED', 'STOPPED'].includes(task.status) ? 'reopen' : 'stop'
        await api.actOnCollectionTask(task.id, { action, version: task.version, reason: reasons.value[task.id]! })
        delete reasons.value[task.id]
        await refresh(page.value)
        message.value = '操作已提交，请刷新查看回执'
    })
}
</script>

<template>
    <WorkPanel
        admin
        title="采集任务"
        icon="database"
        code="ADMIN / COLLECTION"
        :busy="busy"
        :failed="failed"
        :message="message"
        :page="page"
        :total="total"
        :guest="!signedIn"
        :forbidden="forbidden"
        forbidden-text="当前账号没有「采集管理」权限。如需创建或跟踪采集任务，请联系管理员授予 collection:manage 权限。"
        gate-text="登录并具备采集管理权限后，可创建、筛选与跟踪采集任务。"
        @load="load"
    >
        <form class="wb-form-card wb-collection-create" @submit.prevent="create">
            <header class="wb-form-card-head">
                <span class="wb-form-glyph" aria-hidden="true"><Icon name="plus" :size="18" /></span>
                <div>
                    <h2>创建采集任务</h2>
                    <p>选择已登记来源与采集方式，创建后持续跟踪进度和下游回执。</p>
                </div>
            </header>
            <div class="wb-collection-form-grid">
                <div class="wb-field">
                    <label class="wb-field-cap" for="collection-source">已登记来源编号</label>
                    <input
                        id="collection-source"
                        ref="sourceInput"
                        v-model.trim="sourceId"
                        required
                        aria-label="已登记来源编号"
                        placeholder="如 src-2026-001"
                    />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap">采集方式</span>
                    <Segmented
                        :model-value="mode"
                        :options="modeOptions"
                        label="采集方式"
                        block
                        @update:model-value="(value) => (mode = value as api.CollectionTaskRequest['mode'])"
                    />
                </div>
                <div class="wb-form-actions">
                    <ActionButton text="创建任务" type="submit" variant="signal" />
                </div>
            </div>
        </form>

        <section class="wb-filter-panel" aria-label="任务筛选">
            <div class="wb-filter-panel-head">
                <span class="wb-subhead"><Icon name="filter" :size="14" aria-hidden="true" />按状态筛选</span>
                <span class="wb-tag is-muted">
                    <Icon name="rows" :size="13" aria-hidden="true" />共 {{ total }} 条
                </span>
            </div>
            <div class="wb-status-pills" role="group" aria-label="按状态筛选">
                <button
                    v-for="option in statusOptions"
                    :key="option.label"
                    type="button"
                    class="wb-status-pill"
                    :class="{ 'is-active': status === option.value }"
                    :aria-pressed="status === option.value"
                    @click="selectStatus(option.value)"
                >
                    <Icon v-if="!option.lamp" name="rows" :size="14" aria-hidden="true" />
                    <span v-else class="wb-lamp" :class="option.lamp" aria-hidden="true" />
                    <span>{{ option.label }}</span>
                </button>
            </div>
        </section>

        <WorkEmpty
            v-if="!busy && !failed && !rows.length"
            :icon="status ? 'filter' : 'database'"
            :title="status ? `没有「${states[status]}」任务` : '还没有采集任务'"
            :description="status ? '调整状态筛选或清空条件，查看全部采集任务。' : '在上方填写已登记来源编号并创建任务，进度、失败原因与索引、统计回执会显示在这里。'"
            :action-label="status ? '查看全部任务' : '填写来源编号'"
            :action-icon="status ? 'rows' : 'plus'"
            @action="status ? clearStatus() : focusSource()"
        />

        <div class="wb-task-list">
            <article
                v-for="task in rows"
                :key="task.id"
                class="wb-task-card"
                :class="{ 'is-running': task.status === 'RUNNING' || task.status === 'RETRYING' }"
            >
                <header class="wb-task-head">
                    <span class="wb-lamp" :class="stateVisual[task.status].lamp" aria-hidden="true" />
                    <strong class="wb-task-id">{{ task.id }}</strong>
                    <StatusBadge
                        :label="states[task.status]"
                        :tone="stateVisual[task.status].tone"
                        :icon="stateVisual[task.status].icon"
                    />
                    <span v-if="task.resultStatus" class="wb-tag" :class="task.resultStatus === 'partial_success' ? 'is-signal' : ''">
                        <Icon name="info" :size="13" aria-hidden="true" />{{ resultLabels[task.resultStatus] }}
                    </span>
                    <span v-if="task.operation" class="wb-tag is-signal">
                        <Icon name="running" :size="13" aria-hidden="true" />
                        {{ operationActionLabels[task.operation.action] }} · {{ operationStateLabels[task.operation.state] }}
                    </span>
                    <span class="wb-task-head-end">
                        <span class="mono">v{{ task.version }}</span>
                        <span>·</span>
                        <span class="mono">{{ formatAsOf(task.progressUpdatedAt) }}</span>
                    </span>
                </header>

                <div class="wb-task-progress">
                    <div class="wb-progress-meta">
                        <span>采集进度 <strong>{{ task.processed }} / {{ task.total ?? '未知' }}</strong></span>
                        <span v-if="percent(task) !== null"><strong>{{ percent(task) }}%</strong></span>
                        <span v-else>总量待定</span>
                    </div>
                    <div
                        class="wb-progress-track"
                        :class="{ 'is-unknown': percent(task) === null }"
                        role="progressbar"
                        :aria-label="`采集任务 ${task.id} 进度`"
                        :aria-valuetext="percent(task) !== null ? `${percent(task)}%` : '总量待定'"
                        aria-valuemin="0"
                        :aria-valuemax="100"
                        :aria-valuenow="percent(task) ?? undefined"
                    >
                        <span
                            class="wb-progress-fill"
                            :style="percent(task) !== null ? { transform: `scaleX(${percent(task)! / 100})` } : undefined"
                        />
                    </div>
                </div>

                <ul class="wb-task-metrics">
                    <li class="wb-metric"><Icon name="download" :size="13" aria-hidden="true" />获取 <strong>{{ task.fetched }}</strong></li>
                    <li class="wb-metric"><Icon name="warning" :size="13" aria-hidden="true" />失败 <strong>{{ task.failed }}</strong></li>
                    <li class="wb-metric"><Icon name="refresh" :size="13" aria-hidden="true" />第 <strong>{{ task.attempt }}</strong> 次</li>
                </ul>

                <div class="wb-receipt" role="list" aria-label="采集与下游回执">
                    <div class="wb-receipt-step" :class="stateVisual[task.status].progress" role="listitem">
                        <span class="wb-receipt-cap"><Icon name="database" :size="13" aria-hidden="true" />采集</span>
                        <span class="wb-receipt-state"><strong>{{ states[task.status] }}</strong></span>
                    </div>
                    <div class="wb-receipt-step" :class="`is-${task.downstream.indexState}`" role="listitem">
                        <span class="wb-receipt-cap"><Icon name="file" :size="13" aria-hidden="true" />索引</span>
                        <span class="wb-receipt-state"><strong>{{ downstreamLabel(task.downstream.indexState) }}</strong></span>
                    </div>
                    <div class="wb-receipt-step" :class="`is-${task.downstream.statsState}`" role="listitem">
                        <span class="wb-receipt-cap"><Icon name="stats" :size="13" aria-hidden="true" />统计</span>
                        <span class="wb-receipt-state"><strong>{{ downstreamLabel(task.downstream.statsState) }}</strong></span>
                    </div>
                </div>

                <p v-if="task.failureReasons.length" class="wb-task-fail">
                    <Icon name="warning" :size="15" aria-hidden="true" />
                    <span>{{ task.failureReasons.join('、') }}</span>
                </p>

                <form
                    v-if="task.status !== 'SUCCESS' && (!task.operation || task.operation.state === 'completed')"
                    class="wb-task-action"
                    @submit.prevent="change(task)"
                >
                    <div class="wb-field">
                        <span class="wb-field-cap">操作理由</span>
                        <input
                            v-model.trim="reasons[task.id]"
                            required
                            :aria-label="`任务 ${task.id} 操作理由`"
                            placeholder="填写停止或重新开启的理由"
                        />
                    </div>
                    <ActionButton
                        type="submit"
                        :text="['FAILED', 'STOPPED'].includes(task.status) ? '重新开启' : '停止任务'"
                    />
                </form>
            </article>
        </div>
    </WorkPanel>
</template>