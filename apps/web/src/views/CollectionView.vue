<script setup lang="ts">
import { onMounted, ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkPanel from '@/components/WorkPanel.vue'
import type { IconName } from '@/components/icons'
import type { StatusTone } from '@/components/ui-types'
import * as api from '@/api/workbench'
import { session } from '@/api/client'
import { formatAsOf } from '@/api/format'
import { useTask } from '@/api/task'

/**
 * 采集任务管理：创建任务、按状态筛选，列表用状态灯、进度条与下游三段回执表达进度；
 * 停止与重开携带服务端最新版本，操作理由必填。
 */
const { busy, failed, message, run } = useTask()
/** 访客只展示访问门禁，不请求采集任务列表。 */
const signedIn = Boolean(session.accessToken)

const page = ref(1), total = ref(0), rows = ref<api.CollectionTask[]>([])
const status = ref<api.CollectionTask['status']>(), sourceId = ref('')
const mode = ref<api.CollectionTaskRequest['mode']>('incremental')
const reasons = ref<Record<string, string>>({})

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
function load(next: number) { run(() => refresh(next)) }
onMounted(() => {
    if (signedIn) load(1)
})
function create() {
    run(async () => {
        const task = await api.createCollectionTask({ sourceId: sourceId.value, mode: mode.value, windowStart: null, windowEnd: null })
        sourceId.value = ''
        status.value = undefined
        await refresh(1)
        message.value = '已创建任务 ' + task.id
    })
}
function change(task: api.CollectionTask) {
    run(async () => {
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
        gate-text="登录并具备采集管理权限后，可创建、筛选与跟踪采集任务。"
        @load="load"
    >
        <form class="wb-form-card" @submit.prevent="create">
            <header class="wb-form-card-head">
                <span class="wb-form-glyph" aria-hidden="true"><Icon name="plus" :size="18" /></span>
                <div>
                    <h2>创建采集任务</h2>
                    <p>任务异步执行，创建后按状态与下游回执持续跟踪。</p>
                </div>
            </header>
            <div class="wb-form-grid">
                <div class="wb-field">
                    <span class="wb-field-cap"><Icon name="source" :size="13" aria-hidden="true" />已登记来源编号</span>
                    <input v-model.trim="sourceId" required aria-label="已登记来源编号" placeholder="输入已登记来源编号" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap"><Icon name="refresh" :size="13" aria-hidden="true" />采集方式</span>
                    <select v-model="mode" aria-label="采集方式">
                        <option value="incremental">增量</option>
                        <option value="full">全量</option>
                    </select>
                </div>
                <div class="wb-form-actions">
                    <ActionButton text="创建任务" type="submit" variant="signal" />
                </div>
            </div>
        </form>

        <div class="wb-filter-row">
            <div class="wb-field">
                <span class="wb-field-cap"><Icon name="filter" :size="13" aria-hidden="true" />按状态筛选</span>
                <select v-model="status" aria-label="按状态筛选" @change="load(1)">
                    <option :value="undefined">全部状态</option>
                    <option v-for="(label, key) in states" :key="key" :value="key">{{ label }}</option>
                </select>
            </div>
            <span v-if="status" class="wb-tag is-signal">
                <Icon name="filter" :size="13" aria-hidden="true" />{{ states[status] }}
            </span>
            <span class="wb-tag is-muted">
                <Icon name="rows" :size="13" aria-hidden="true" />共 {{ total }} 条
            </span>
        </div>

        <p v-if="!busy && !failed && !rows.length" class="wb-empty">
            <Icon name="empty" :size="20" aria-hidden="true" />
            <span>暂无匹配任务</span>
        </p>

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
                        <Icon name="info" :size="13" aria-hidden="true" />{{ task.resultStatus }}
                    </span>
                    <span v-if="task.operation" class="wb-tag is-signal">
                        <Icon name="running" :size="13" aria-hidden="true" />
                        {{ task.operation.action }} · {{ task.operation.state }}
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
                        <span class="wb-receipt-state">采集 <strong>{{ states[task.status] }}</strong></span>
                    </div>
                    <div class="wb-receipt-step" :class="`is-${task.downstream.indexState}`" role="listitem">
                        <span class="wb-receipt-cap"><Icon name="file" :size="13" aria-hidden="true" />索引</span>
                        <span class="wb-receipt-state">索引 <strong>{{ task.downstream.indexState }}</strong></span>
                    </div>
                    <div class="wb-receipt-step" :class="`is-${task.downstream.statsState}`" role="listitem">
                        <span class="wb-receipt-cap"><Icon name="stats" :size="13" aria-hidden="true" />统计</span>
                        <span class="wb-receipt-state">统计 <strong>{{ task.downstream.statsState }}</strong></span>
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
                        <span class="wb-field-cap"><Icon name="quote" :size="13" aria-hidden="true" />操作理由</span>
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