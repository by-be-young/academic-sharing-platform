<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import AdminNav from '@/components/AdminNav.vue'
import ActionButton from '@/components/ActionButton.vue'
type TaskStatus = '待执行' | '运行中' | '成功' | '失败' | '重试中' | '已停止'
interface Task {
    id: string
    name: string
    source: string
    status: TaskStatus
    processed: number
    total: number
    updated: string
    downstream: string
}
const tasks = ref<Task[]>([
    {
        id: 'COL-DEMO-01',
        name: '计算机领域 · 增量归档样例',
        source: '示例开放数据源 A',
        status: '运行中',
        processed: 640,
        total: 1000,
        updated: '2026-11-14T08:30:00Z',
        downstream: '等待采集完成',
    },
    {
        id: 'COL-DEMO-02',
        name: '数学文献 · 元数据更新样例',
        source: '示例开放数据源 B',
        status: '成功',
        processed: 820,
        total: 820,
        updated: '2026-11-14T08:00:00Z',
        downstream: '等待索引完成信号',
    },
    {
        id: 'COL-DEMO-03',
        name: '材料科学 · 历史档案样例',
        source: '示例开放数据源 C',
        status: '失败',
        processed: 120,
        total: 400,
        updated: '2026-11-13T16:00:00Z',
        downstream: '未开始',
    },
    {
        id: 'COL-DEMO-04',
        name: '学者关联 · 周期检查样例',
        source: '示例开放数据源 A',
        status: '待执行',
        processed: 0,
        total: 600,
        updated: '2026-11-13T12:00:00Z',
        downstream: '未开始',
    },
])
const selectedId = ref(tasks.value[0]!.id)
const selected = computed(() => tasks.value.find((t) => t.id === selectedId.value))
const filter = ref('全部')
const visible = computed(() =>
    tasks.value.filter((t) => filter.value === '全部' || t.status === filter.value),
)
const showForm = ref(false)
const taskName = ref('')
const source = ref('示例开放数据源 A')
const feedback = ref('')
const formError = ref('')
function selectTask(id: string): void {
    selectedId.value = id
    feedback.value = ''
}
watch(
    filter,
    () => {
        selectedId.value = visible.value[0]?.id ?? ''
        feedback.value = ''
    },
    { flush: 'sync' },
)
function create(): void {
    if (!taskName.value.trim()) {
        formError.value = '请填写样例任务名称。'
        return
    }
    const id = 'COL-DEMO-' + String(tasks.value.length + 1).padStart(2, '0')
    tasks.value.unshift({
        id,
        name: taskName.value.trim(),
        source: source.value,
        status: '待执行',
        processed: 0,
        total: 0,
        updated: new Date().toISOString(),
        downstream: '未开始',
    })
    selectedId.value = id
    filter.value = '全部'
    showForm.value = false
    taskName.value = ''
    formError.value = ''
    feedback.value = '已添加本地任务预览，未启动实际采集。'
}
/** 仅演示规范允许的动作，终态不提供停止操作。 */
function act(action: 'stop' | 'reopen'): void {
    const task = selected.value
    if (!task) return
    if (action === 'stop' && ['待执行', '运行中', '重试中'].includes(task.status)) {
        task.status = '已停止'
        feedback.value = '本地预览：任务已停止。未处理分片与停止记录需由真实服务保存。'
    } else if (action === 'reopen' && task.status === '失败') {
        task.status = '待执行'
        feedback.value = '本地预览：失败任务已重开为待执行，未启动采集。'
    }
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="WORKSPACE / 06"
            en="COLLECTION CONTROL"
            title="采集任务管理"
            description="追踪任务进度、失败原因与下游状态。"
            ><ActionButton text="新建样例任务" variant="signal" size="sm" @click="showForm = !showForm"
        /></PageHeading>
        <AdminNav />
        <div v-if="showForm" class="inline-form">
            <form @submit.prevent="create">
                <h2>新建任务预览</h2>
                <div class="form-grid">
                    <div>
                        <label for="task-name">任务名称</label
                        ><input id="task-name" v-model="taskName" placeholder="为这次任务命名" />
                    </div>
                    <div>
                        <label for="task-source">样例数据源</label
                        ><select id="task-source" v-model="source">
                            <option>示例开放数据源 A</option>
                            <option>示例开放数据源 B</option>
                            <option>示例开放数据源 C</option>
                        </select>
                    </div>
                </div>
                <p class="muted">数据源均为虚构选项，不代表已完成合规准入。</p>
                <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>
                <div class="button-row">
                    <ActionButton text="添加本地预览" size="sm" type="submit" /><button
                        type="button"
                        class="secondary-button"
                        @click="showForm = false"
                    >
                        取消
                    </button>
                </div>
            </form>
        </div>
        <div class="admin-metrics">
            <div>
                <span>全部样例任务</span
                ><strong class="mono">{{ String(tasks.length).padStart(2, '0') }}</strong>
            </div>
            <div>
                <span>运行中</span
                ><strong class="mono">{{
                    String(tasks.filter((t) => t.status === '运行中').length).padStart(2, '0')
                }}</strong>
            </div>
            <div>
                <span>采集成功</span
                ><strong class="mono">{{
                    String(tasks.filter((t) => t.status === '成功').length).padStart(2, '0')
                }}</strong>
            </div>
            <div>
                <span>需要关注</span
                ><strong class="mono">{{
                    String(tasks.filter((t) => t.status === '失败').length).padStart(2, '0')
                }}</strong>
            </div>
        </div>
        <div class="pill-tabs" aria-label="任务状态">
            <button
                v-for="status in ['全部', '待执行', '运行中', '成功', '失败', '重试中', '已停止']"
                :key="status"
                type="button"
                :class="{ 'is-active': filter === status }"
                :aria-pressed="filter === status"
                @click="filter = status"
            >
                {{ status }}
            </button>
        </div>
        <p v-if="feedback" class="notice" role="status">{{ feedback }}</p>
        <div class="queue-layout">
            <section class="queue-list" aria-label="采集任务列表">
                <button
                    v-for="task in visible"
                    :key="task.id"
                    type="button"
                    class="queue-item"
                    :class="{ 'is-selected': selectedId === task.id }"
                    :aria-pressed="selectedId === task.id"
                    @click="selectTask(task.id)"
                >
                    <div class="record-meta">
                        <span class="mono">{{ task.id }}</span><span
                            class="status-label"
                            :class="{ 'is-danger': task.status === '失败' }"
                            >{{ task.status }}</span
                        >
                    </div>
                    <strong>{{ task.name }}</strong><small>{{ task.source }}</small>
                    <div
                        class="progress-track"
                        role="progressbar"
                        :aria-label="task.name + '进度'"
                        :aria-valuenow="task.processed"
                        :aria-valuemin="0"
                        :aria-valuemax="task.total || 1"
                    >
                        <span
                            :style="{ width: task.total ? (task.processed / task.total) * 100 + '%' : '0%' }"
                        />
                    </div>
                    <span class="mono">{{ task.processed }} / {{ task.total || '待确定' }}</span>
                </button>
                <div v-if="!visible.length" class="empty-state">
                    <h3>该状态下暂无任务</h3>
                    <p>切换其他状态查看样例。</p>
                </div>
            </section>
            <section v-if="selected" class="queue-detail">
                <div class="eyebrow">TASK INSPECTOR / {{ selected.id }}</div>
                <h2>{{ selected.name }}</h2>
                <dl class="summary-list">
                    <div>
                        <dt>当前状态</dt>
                        <dd>{{ selected.status }}</dd>
                    </div>
                    <div>
                        <dt>数据来源</dt>
                        <dd>{{ selected.source }}</dd>
                    </div>
                    <div>
                        <dt>已处理 / 总数</dt>
                        <dd class="mono">{{ selected.processed }} / {{ selected.total || '待确定' }}</dd>
                    </div>
                    <div>
                        <dt>样例更新时间</dt>
                        <dd>
                            <time>{{ selected.updated }}</time>
                        </dd>
                    </div>
                    <div>
                        <dt>下游索引</dt>
                        <dd>{{ selected.downstream }}</dd>
                    </div>
                </dl>
                <div v-if="selected.status === '失败'" class="notice danger-notice">
                    <strong>样例失败原因</strong>
                    <p>源站响应超时；失败分片及重试次数需从真实服务读取。</p>
                </div>
                <div class="notice">
                    <strong>采集成功不等于下游可用</strong>
                    <p>只有索引完成信号到达后，真实数据才能对外提供检索。</p>
                </div>
                <div class="form-actions">
                    <ActionButton
                        v-if="['待执行', '运行中', '重试中'].includes(selected.status)"
                        text="预览停止"
                        size="sm"
                        @click="act('stop')"
                    /><ActionButton
                        v-else-if="selected.status === '失败'"
                        text="预览重开任务"
                        size="sm"
                        @click="act('reopen')"
                    /><span v-else class="muted">终态任务不提供停止操作</span>
                </div>
            </section>
            <div v-else class="empty-state">
                <h2>暂无可查看的任务</h2>
                <p>切换状态或添加一项本地任务预览。</p>
            </div>
        </div>
    </div>
</template>
