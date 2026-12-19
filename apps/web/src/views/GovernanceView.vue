<script setup lang="ts">
/**
 * 页面 09 数据治理：治理队列、影响预览与执行对照。
 * 预览只计算影响不落库；执行必须携带预览标识、版本与幂等键，执行后显示与预览影响范围的对照。
 */
import { computed, ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import AdminNav from '@/components/AdminNav.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type { GovernanceExecution, GovernanceItem, GovernanceItemStatus, GovernancePreview } from '@/api/contract'
import { governanceStatusLabel } from '@/api/labels'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'unauthorized' | 'forbidden' | 'notFound' | 'error'
type MutationStatus = 'idle' | 'loading' | 'ready' | 'error'

const PAGE_SIZE = 20
const listStatus = ref<LoadStatus>('idle')
const items = ref<GovernanceItem[]>([])
const total = ref(0)
const page = ref(1)
const statusFilter = ref<GovernanceItemStatus | ''>('pending')
const listError = ref<ReturnType<typeof toApiError> | null>(null)
const selectedId = ref('')
const selected = computed(() => items.value.find((item) => item.id === selectedId.value) ?? null)
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

const action = ref<'merge' | 'correct' | 'restore'>('merge')
const targetId = ref('')
const reason = ref('')
const preview = ref<GovernancePreview | null>(null)
const previewStatus = ref<MutationStatus>('idle')
const previewError = ref('')
const executeStatus = ref<MutationStatus>('idle')
const executeError = ref('')
const execution = ref<GovernanceExecution | null>(null)
const executeMessage = ref('')
let executeKey: string | null = null

const comparedIds = computed(() => {
    if (!preview.value || !execution.value) return null
    const expected = [...preview.value.affectedIds].sort().join('|')
    const actual = [...execution.value.affectedIds].sort().join('|')
    return expected === actual
})

function errorStatus(error: ReturnType<typeof toApiError>): LoadStatus {
    if (error.isUnauthorized) return 'unauthorized'
    if (error.isForbidden) return 'forbidden'
    if (error.isNotFound) return 'notFound'
    return 'error'
}

function errorMessage(errorValue: unknown, fallback: string): string {
    const error = toApiError(errorValue, fallback)
    const trace = error.traceId ? `（traceId: ${error.traceId}）` : ''
    if (error.isUnauthorized) return `请先登录并具备数据治理权限${trace}`
    if (error.isForbidden) return `无权执行该治理操作：${error.message}${trace}`
    if (error.isConflict) return `治理状态、版本或预览已失效：${error.message}。请重新读取并预览${trace}`
    if (error.status === 400) return `治理参数不合法：${error.message}${trace}`
    if (error.status === 422) return `治理字段不满足契约：${error.message}${trace}`
    return `${error.message || fallback}${trace}`
}

function resetForms(): void {
    action.value = 'merge'
    targetId.value = ''
    reason.value = ''
    preview.value = null
    previewStatus.value = 'idle'
    previewError.value = ''
    executeStatus.value = 'idle'
    executeError.value = ''
    execution.value = null
    executeMessage.value = ''
    executeKey = null
}

async function loadItems(): Promise<void> {
    listStatus.value = 'loading'
    listError.value = null
    try {
        const data = await api.listGovernanceItems({
            ...(statusFilter.value ? { status: statusFilter.value } : {}),
            page: page.value,
            size: PAGE_SIZE,
        })
        items.value = Array.isArray(data.items) ? data.items : []
        total.value = Number.isFinite(data.total) ? data.total : 0
        listStatus.value = 'ready'
        if (items.value.length && !items.value.some((item) => item.id === selectedId.value)) {
            selectedId.value = items.value[0].id
            resetForms()
        } else if (!items.value.length) {
            selectedId.value = ''
            resetForms()
        }
    } catch (error) {
        listError.value = toApiError(error, '治理队列读取失败')
        listStatus.value = errorStatus(listError.value)
    }
}

function select(id: string): void {
    selectedId.value = id
    resetForms()
}

function applyFilter(value: GovernanceItemStatus | ''): void {
    statusFilter.value = value
    page.value = 1
    selectedId.value = ''
    resetForms()
    void loadItems()
}

function changePage(next: number): void {
    if (next < 1 || next > totalPages.value) return
    page.value = next
    void loadItems()
}

async function previewGovernance(): Promise<void> {
    if (previewStatus.value === 'loading' || !selected.value) return
    previewError.value = ''
    executeError.value = ''
    executeMessage.value = ''
    const text = reason.value.trim()
    if (!text) {
        previewError.value = '必须填写处理依据。'
        return
    }
    previewStatus.value = 'loading'
    execution.value = null
    try {
        preview.value = await api.previewGovernance(selected.value.id, {
            version: selected.value.version,
            action: action.value,
            reason: text,
            targetId: targetId.value.trim() || null,
        })
        previewStatus.value = 'ready'
    } catch (error) {
        previewStatus.value = 'error'
        preview.value = null
        previewError.value = errorMessage(error, '治理预览失败')
    }
}

async function executeGovernance(): Promise<void> {
    if (executeStatus.value === 'loading' || !selected.value || !preview.value) return
    executeError.value = ''
    executeMessage.value = ''
    executeStatus.value = 'loading'
    executeKey ??= newIdempotencyKey()
    try {
        const result = await api.executeGovernance(
            selected.value.id,
            { previewId: preview.value.previewId, version: preview.value.version },
            executeKey,
        )
        executeKey = null
        execution.value = result
        executeStatus.value = 'ready'
        executeMessage.value = `治理执行完成，审计标识 ${result.auditId}，当前版本 ${result.version}。`
        const index = items.value.findIndex((item) => item.id === selected.value?.id)
        if (index >= 0) {
            items.value[index] = { ...items.value[index], status: 'applied', version: result.version }
        }
    } catch (error) {
        executeStatus.value = 'error'
        executeError.value = errorMessage(error, '治理执行失败')
        if (toApiError(error).isConflict) preview.value = null
    }
}

void loadItems()
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="GOVERNANCE / 09"
            en="DATA STEWARDSHIP"
            title="让档案，保持清晰"
            description="逐项核对重复记录、学者关联与分类问题，在变更前理解影响。"
        />
        <AdminNav />
        <StatePanel v-if="listStatus === 'loading' && !items.length" kind="loading" title="正在读取治理队列" message="正在从网关读取授权范围内的治理项。" />
        <StatePanel v-else-if="listStatus === 'unauthorized'" kind="forbidden" title="需要登录后治理"
            message="治理队列只向具有数据治理权限的账号开放。" />
        <StatePanel v-else-if="listStatus === 'forbidden'" kind="forbidden" title="无权访问治理队列"
            message="当前账号没有数据治理权限。" />
        <StatePanel v-else-if="listStatus === 'error' && !items.length" kind="error" title="治理队列暂时不可用"
            :message="`${listError?.message ?? '请求失败'}（traceId: ${listError?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="loadItems" />
        </StatePanel>
        <template v-else>
            <div class="pill-tabs" aria-label="治理状态">
                <button type="button" :class="{ 'is-active': statusFilter === 'pending' }"
                    :aria-pressed="statusFilter === 'pending'" @click="applyFilter('pending')">待处理</button>
                <button type="button" :class="{ 'is-active': statusFilter === 'applied' }"
                    :aria-pressed="statusFilter === 'applied'" @click="applyFilter('applied')">已应用</button>
                <button type="button" :class="{ 'is-active': statusFilter === 'rejected' }"
                    :aria-pressed="statusFilter === 'rejected'" @click="applyFilter('rejected')">已拒绝</button>
                <button type="button" :class="{ 'is-active': statusFilter === '' }"
                    :aria-pressed="statusFilter === ''" @click="applyFilter('')">全部</button>
            </div>
            <StatePanel v-if="listStatus === 'ready' && items.length === 0" kind="empty" title="该状态下暂无治理项"
                message="切换其他状态或稍后刷新。" />
            <div v-else class="queue-layout">
                <aside class="queue-list" aria-label="治理候选">
                    <button
                        v-for="item in items"
                        :key="item.id"
                        class="queue-item"
                        :class="{ 'is-selected': selectedId === item.id }"
                        :aria-pressed="selectedId === item.id"
                        type="button"
                        @click="select(item.id)"
                    >
                        <span class="record-meta">
                            <span class="mono">{{ item.id }}</span>
                            <span>{{ governanceStatusLabel(item.status) }}</span>
                        </span>
                        <strong>{{ item.kind }}</strong>
                        <small>对象 {{ item.objectId }} · 版本 {{ item.version }}</small>
                    </button>
                    <div v-if="total > PAGE_SIZE" class="pagination">
                        <span>第 {{ page }} / {{ totalPages }} 页，共 {{ total }} 条</span>
                        <nav aria-label="治理队列分页">
                            <button type="button" :disabled="page <= 1" aria-label="上一页" @click="changePage(page - 1)">‹</button>
                            <button type="button" :disabled="page >= totalPages" aria-label="下一页" @click="changePage(page + 1)">›</button>
                        </nav>
                    </div>
                </aside>
                <section v-if="selected" class="queue-detail">
                    <span class="eyebrow">{{ selected.id }} / {{ governanceStatusLabel(selected.status) }}</span>
                    <h2>{{ selected.kind }}</h2>
                    <dl class="summary-list">
                        <div>
                            <dt>对象与版本</dt>
                            <dd class="mono">{{ selected.objectId }} · v{{ selected.version }}</dd>
                        </div>
                        <div>
                            <dt>治理依据</dt>
                            <dd v-if="selected.evidence">
                                {{ selected.evidence.kind }} · {{ selected.evidence.referenceId }}<br />
                                {{ selected.evidence.summary }}
                            </dd>
                            <dd v-else>缺少治理依据</dd>
                        </div>
                    </dl>
                    <div v-if="selected.status === 'pending'" class="impact-form">
                        <div class="form-grid">
                            <div>
                                <label for="governance-action">处理动作</label>
                                <select id="governance-action" v-model="action" @change="executeKey = null">
                                    <option value="merge">归并（merge）</option>
                                    <option value="correct">纠错（correct）</option>
                                    <option value="restore">恢复（restore）</option>
                                </select>
                            </div>
                            <div>
                                <label for="governance-target">目标对象 ID（可选，merge/correct 可能需要）</label>
                                <input id="governance-target" v-model="targetId" type="text" @input="executeKey = null" />
                            </div>
                        </div>
                        <label for="governance-reason">处理依据</label>
                        <textarea id="governance-reason" v-model="reason" rows="3"
                            placeholder="说明核对结果、来源与建议处理方式" @input="executeKey = null" />
                        <p v-if="previewError" class="form-error" role="alert">{{ previewError }}</p>
                        <div class="form-actions">
                            <ActionButton text="预览影响" size="sm" variant="signal" :disabled="previewStatus === 'loading'"
                                @click="previewGovernance" />
                        </div>
                    </div>
                    <p v-if="executeError" class="form-error" role="alert">{{ executeError }}</p>
                    <p v-if="executeMessage" class="notice" role="status">{{ executeMessage }}</p>
                    <section v-if="preview" class="impact-panel" aria-label="治理影响预览">
                        <span class="eyebrow">IMPACT PREVIEW / {{ preview.previewId }}</span>
                        <h3>预览影响（业务事实保持原状）</h3>
                        <dl class="summary-list">
                            <div>
                                <dt>成果记录</dt>
                                <dd>{{ preview.affectedOutputs }} 项</dd>
                            </div>
                            <div>
                                <dt>学者档案</dt>
                                <dd>{{ preview.affectedScholars }} 位</dd>
                            </div>
                            <div>
                                <dt>检索视图</dt>
                                <dd>{{ preview.affectedSearch }} 项（与事实状态分别反馈）</dd>
                            </div>
                            <div>
                                <dt>预览版本</dt>
                                <dd class="mono">{{ preview.version }}</dd>
                            </div>
                            <div>
                                <dt>受影响标识</dt>
                                <dd class="mono">{{ preview.affectedIds.join('、') || '无' }}</dd>
                            </div>
                        </dl>
                        <ActionButton v-if="selected.status === 'pending'" text="执行治理" size="sm"
                            :disabled="executeStatus === 'loading'" @click="executeGovernance" />
                    </section>
                    <section v-if="execution" class="impact-panel" aria-label="治理执行回执">
                        <span class="eyebrow">EXECUTION / {{ execution.auditId }}</span>
                        <h3>执行对照</h3>
                        <dl class="summary-list">
                            <div>
                                <dt>执行后版本</dt>
                                <dd class="mono">{{ execution.version }}</dd>
                            </div>
                            <div>
                                <dt>审计标识</dt>
                                <dd class="mono">{{ execution.auditId }}</dd>
                            </div>
                            <div>
                                <dt>执行影响标识</dt>
                                <dd class="mono">{{ execution.affectedIds.join('、') || '无' }}</dd>
                            </div>
                            <div>
                                <dt>与预览对照</dt>
                                <dd>{{
                                    comparedIds === null ? '无预览对照' : comparedIds ? '执行受影响 ID 与预览一致' : '执行受影响 ID 与预览不一致，请核对执行回执'
                                }}</dd>
                            </div>
                        </dl>
                    </section>
                    <p v-if="selected.status !== 'pending'" class="notice" role="status">
                        该治理项状态为 {{ governanceStatusLabel(selected.status) }}，不再提供预览或执行操作。
                    </p>
                </section>
                <div v-else class="queue-detail">
                    <p class="muted">从左侧选择一项治理候选查看依据与影响。</p>
                </div>
            </div>
        </template>
    </div>
</template>
