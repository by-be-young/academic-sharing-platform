<script setup lang="ts">
/**
 * 页面 10 审计日志：按追踪号、操作主体、对象、结果与 UTC 时间过滤并分页读取。
 * 前后值由服务端脱敏后返回；页面只展示、不提供修改或删除入口，180 天保留由服务端执行。
 */
import { computed, ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import AdminNav from '@/components/AdminNav.vue'
import PageHeading from '@/components/PageHeading.vue'
import StatePanel from '@/components/StatePanel.vue'
import { api, toApiError } from '@/api/client'
import type { AuditEvent } from '@/api/contract'
import { formatAsOf } from '@/api/format'

type LoadStatus = 'idle' | 'loading' | 'ready' | 'unauthorized' | 'forbidden' | 'error'

const PAGE_SIZE = 20
const traceId = ref('')
const actorId = ref('')
const objectType = ref('')
const objectId = ref('')
const result = ref('')
const from = ref('')
const to = ref('')
const page = ref(1)

const status = ref<LoadStatus>('idle')
const events = ref<AuditEvent[]>([])
const total = ref(0)
const error = ref<ReturnType<typeof toApiError> | null>(null)
const selectedId = ref('')
const selected = computed(
    () => events.value.find((event) => event.id === selectedId.value) ?? events.value[0] ?? null,
)
const totalPages = computed(() => Math.max(1, Math.ceil(total.value / PAGE_SIZE)))

function errorStatus(errorValue: ReturnType<typeof toApiError>): LoadStatus {
    if (errorValue.isUnauthorized) return 'unauthorized'
    if (errorValue.isForbidden) return 'forbidden'
    return 'error'
}

function clean(value: string): string | undefined {
    return value.trim() || undefined
}

async function load(): Promise<void> {
    status.value = 'loading'
    error.value = null
    try {
        const data = await api.listAuditEvents({
            traceId: clean(traceId.value),
            actorId: clean(actorId.value),
            objectType: clean(objectType.value),
            objectId: clean(objectId.value),
            result: clean(result.value),
            from: clean(from.value),
            to: clean(to.value),
            page: page.value,
            size: PAGE_SIZE,
        })
        events.value = Array.isArray(data.items) ? data.items : []
        total.value = Number.isFinite(data.total) ? data.total : 0
        status.value = 'ready'
        if (!events.value.some((event) => event.id === selectedId.value)) {
            selectedId.value = events.value[0]?.id ?? ''
        }
    } catch (errorValue) {
        error.value = toApiError(errorValue, '审计记录读取失败')
        status.value = errorStatus(error.value)
    }
}

function applyFilters(): void {
    page.value = 1
    void load()
}

function resetFilters(): void {
    traceId.value = ''
    actorId.value = ''
    objectType.value = ''
    objectId.value = ''
    result.value = ''
    from.value = ''
    to.value = ''
    page.value = 1
    void load()
}

function changePage(next: number): void {
    if (next < 1 || next > totalPages.value) return
    page.value = next
    void load()
}

function formatValue(value: unknown): string {
    if (value === null || value === undefined) return '无'
    if (typeof value === 'string') return value
    try {
        return JSON.stringify(value, null, 2)
    } catch {
        return String(value)
    }
}

void load()
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="AUDIT / 10"
            en="OPERATION RECORDS"
            title="每一次操作，都有依据"
            description="按对象与操作类型定位记录，核对前后值、结果、时间与追踪标识。"
        />
        <AdminNav />
        <form class="filter-bar" @submit.prevent="applyFilters">
            <div>
                <label for="audit-trace">追踪号</label>
                <input id="audit-trace" v-model="traceId" type="search" placeholder="traceId" />
            </div>
            <div>
                <label for="audit-actor">操作主体 ID</label>
                <input id="audit-actor" v-model="actorId" type="text" placeholder="actorId" />
            </div>
            <div>
                <label for="audit-object-type">对象类型</label>
                <input id="audit-object-type" v-model="objectType" type="text" placeholder="governance / task / claim" />
            </div>
            <div>
                <label for="audit-object-id">对象标识</label>
                <input id="audit-object-id" v-model="objectId" type="text" placeholder="objectId" />
            </div>
            <div>
                <label for="audit-result">处理结果</label>
                <input id="audit-result" v-model="result" type="text" placeholder="success / accepted" />
            </div>
            <div>
                <label for="audit-from">起始 UTC 时间</label>
                <input id="audit-from" v-model="from" type="text" placeholder="2026-12-01T00:00:00Z" />
            </div>
            <div>
                <label for="audit-to">结束 UTC 时间</label>
                <input id="audit-to" v-model="to" type="text" placeholder="2026-12-31T23:59:59Z" />
            </div>
            <div class="filter-actions">
                <ActionButton text="查询审计" size="sm" variant="signal" type="submit" />
                <button type="button" class="text-button" @click="resetFilters">重置</button>
            </div>
        </form>
        <p class="fine-print">
            时间以 UTC 显示；前后值由服务端脱敏后返回（敏感字段以 [REDACTED] 表示）。审计记录保留 180 天，归档策略由服务端执行。
        </p>
        <StatePanel v-if="status === 'loading' && !events.length" kind="loading" title="正在读取审计记录" message="正在从网关读取授权范围内的审计。" />
        <StatePanel v-else-if="status === 'unauthorized'" kind="forbidden" title="需要登录后查看审计"
            message="审计查询只向具有数据治理权限的账号开放。" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权查看审计记录"
            message="当前账号没有数据治理权限。" />
        <StatePanel v-else-if="status === 'error' && !events.length" kind="error" title="审计记录暂时不可用"
            :message="`${error?.message ?? '请求失败'}（traceId: ${error?.traceId ?? '—'}）`">
            <ActionButton text="重试" size="sm" @click="load" />
        </StatePanel>
        <template v-else>
            <p v-if="error && events.length" class="form-error" role="alert">
                刷新失败：{{ error.message }}（traceId: {{ error.traceId ?? '—' }}），当前保留上次结果。
            </p>
            <StatePanel v-if="status === 'ready' && events.length === 0" kind="empty" title="没有符合条件的审计记录"
                message="调整过滤条件或时间范围继续查看。" />
            <div v-else class="table-scroll" tabindex="0" aria-label="审计记录，可横向滚动">
                <table class="data-table">
                    <thead>
                        <tr>
                            <th>记录</th>
                            <th>UTC 时间</th>
                            <th>主体</th>
                            <th>操作</th>
                            <th>对象</th>
                            <th>结果</th>
                            <th>详情</th>
                        </tr>
                    </thead>
                    <tbody>
                        <tr v-for="event in events" :key="event.id">
                            <td class="mono">{{ event.id }}</td>
                            <td class="mono">{{ formatAsOf(event.createdAt) }}</td>
                            <td>{{ event.actorType }} / {{ event.actorId ?? '—' }}</td>
                            <td>{{ event.action }}</td>
                            <td class="mono">{{ event.objectType }} / {{ event.objectId }}</td>
                            <td>{{ event.result }}</td>
                            <td>
                                <button type="button" class="secondary-button" :aria-pressed="selected?.id === event.id"
                                    @click="selectedId = event.id">查看</button>
                            </td>
                        </tr>
                    </tbody>
                </table>
            </div>
            <div v-if="total > PAGE_SIZE" class="pagination">
                <span>第 {{ page }} / {{ totalPages }} 页，共 {{ total }} 条</span>
                <nav aria-label="审计记录分页">
                    <button type="button" :disabled="page <= 1" aria-label="上一页" @click="changePage(page - 1)">‹</button>
                    <button type="button" :disabled="page >= totalPages" aria-label="下一页" @click="changePage(page + 1)">›</button>
                </nav>
            </div>
            <section v-if="selected" class="content-panel audit-detail">
                <span class="eyebrow">{{ selected.id }} / RECORD DETAIL</span>
                <h2>{{ selected.action }}</h2>
                <dl class="summary-list">
                    <div>
                        <dt>追踪标识</dt>
                        <dd class="mono">{{ selected.traceId }}</dd>
                    </div>
                    <div>
                        <dt>对象与结果</dt>
                        <dd>{{ selected.objectType }} / {{ selected.objectId }} · {{ selected.result }}</dd>
                    </div>
                    <div>
                        <dt>详情</dt>
                        <dd>{{ selected.detail ?? '无' }}</dd>
                    </div>
                </dl>
                <div class="comparison-grid">
                    <div class="content-panel">
                        <span class="eyebrow">BEFORE / 脱敏后前值</span>
                        <pre class="fine-print mono">{{ formatValue(selected.beforeValue) }}</pre>
                    </div>
                    <div class="content-panel">
                        <span class="eyebrow">AFTER / 脱敏后后值</span>
                        <pre class="fine-print mono">{{ formatValue(selected.afterValue) }}</pre>
                    </div>
                </div>
            </section>
        </template>
    </div>
</template>
