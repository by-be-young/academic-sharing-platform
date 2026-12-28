<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import Icon from '@/components/Icon.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkEmpty from '@/components/WorkEmpty.vue'
import WorkPanel from '@/components/WorkPanel.vue'
import * as api from '@/api/workbench'
import { ApiError, session } from '@/api/client'
import { formatAsOf } from '@/api/format'
import { hasPermission } from '@/api/permissions'
import { useTask } from '@/api/task'

/**
 * 审计记录：按追踪号、操作人与对象筛选，事件以时间轴式条目展示，
 * 变更前后值按顶层字段并排对比并高亮差异字段；只展示服务已脱敏的快照。
 */
const { busy, failed, message, error, run } = useTask()
/** 访客只展示访问门禁，不读取审计记录；无 data:govern 权限时直接提示无权限，不渲染筛选表单。 */
const signedIn = Boolean(session.accessToken)
const forbidden = ref(signedIn && !hasPermission('data:govern'))

const page = ref(1), total = ref(0), rows = ref<api.AuditEvent[]>([])
const filters = ref({ traceId: '', actorId: '', objectType: '', objectId: '', result: '' })
const activeFilterCount = computed(() =>
    Object.values(filters.value).filter((value) => value.trim() !== '').length)

interface DiffRow {
    key: string
    before: string
    after: string
    changed: boolean
}

function isRecord(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function displayValue(value: unknown): string {
    if (value === undefined) return '—'
    if (value === null) return 'null'
    if (typeof value === 'string') return value === '' ? '""' : value
    if (typeof value === 'number' || typeof value === 'boolean') return String(value)
    return JSON.stringify(value)
}

function diffFields(before: unknown, after: unknown): DiffRow[] {
    if (isRecord(before) || isRecord(after)) {
        const left = isRecord(before) ? before : {}
        const right = isRecord(after) ? after : {}
        const keys = Array.from(new Set([...Object.keys(left), ...Object.keys(right)])).sort()
        return keys.map((key) => ({
            key,
            before: displayValue(left[key]),
            after: displayValue(right[key]),
            changed: JSON.stringify(left[key]) !== JSON.stringify(right[key]),
        }))
    }
    return [{
        key: '值',
        before: displayValue(before),
        after: displayValue(after),
        changed: JSON.stringify(before) !== JSON.stringify(after),
    }]
}

function resultTone(result: string): 'success' | 'danger' | 'neutral' {
    if (/success|ok|allow|pass|succeed/i.test(result)) return 'success'
    if (/fail|deny|reject|error|block/i.test(result)) return 'danger'
    return 'neutral'
}

async function load(next: number) {
    if (forbidden.value) return
    await run(async () => {
        rows.value = []
        const data = await api.listAuditEvents({ ...filters.value, page: next, size: 20 })
        rows.value = data.items
        page.value = data.page
        total.value = data.total
    })
    if (error.value instanceof ApiError && error.value.status === 403) forbidden.value = true
}
function resetFilters() {
    filters.value = { traceId: '', actorId: '', objectType: '', objectId: '', result: '' }
    load(1)
}
onMounted(() => {
    if (signedIn && !forbidden.value) load(1)
})
</script>

<template>
    <WorkPanel
        admin
        title="审计记录"
        icon="file"
        code="ADMIN / AUDIT"
        :busy="busy"
        :failed="failed"
        :message="message"
        :page="page"
        :total="total"
        :guest="!signedIn"
        :forbidden="forbidden"
        forbidden-text="当前账号没有「数据治理」权限。如需查看审计记录，请联系管理员授予 data:govern 权限。"
        gate-text="登录并具备审计权限后，可按追踪号、操作人与对象筛选并查看审计记录。"
        @load="load"
    >
        <form class="wb-audit-filter" @submit.prevent="load(1)">
            <div class="wb-filter-head">
                <span class="wb-subhead"><Icon name="filter" :size="14" aria-hidden="true" />筛选条件</span>
                <span v-if="activeFilterCount" class="wb-tag is-signal">已筛选 {{ activeFilterCount }} 项</span>
                <button
                    type="button"
                    class="wb-btn is-ghost"
                    :disabled="!activeFilterCount"
                    @click="resetFilters"
                >
                    <Icon name="reset" :size="15" aria-hidden="true" />
                    <span>重置</span>
                </button>
            </div>
            <div class="wb-filter-grid">
                <div class="wb-field">
                    <span class="wb-field-cap">追踪号</span>
                    <input v-model.trim="filters.traceId" aria-label="追踪号" placeholder="粘贴 traceId" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap">操作人</span>
                    <input v-model.trim="filters.actorId" aria-label="操作人" placeholder="如 9000001" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap">对象类型</span>
                    <input v-model.trim="filters.objectType" aria-label="对象类型" placeholder="如 output / scholar" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap">对象编号</span>
                    <input v-model.trim="filters.objectId" aria-label="对象编号" placeholder="如 out_1024" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap">结果</span>
                    <input v-model.trim="filters.result" aria-label="结果" placeholder="如 success / denied" />
                </div>
                <div class="wb-form-actions wb-filter-actions">
                    <button type="submit" class="wb-btn is-signal">
                        <Icon name="filter" :size="16" aria-hidden="true" />
                        <span>筛选</span>
                    </button>
                </div>
            </div>
        </form>

        <WorkEmpty
            v-if="!busy && !failed && !rows.length"
            :icon="activeFilterCount ? 'filter' : 'file'"
            :title="activeFilterCount ? '没有符合条件的审计事件' : '暂无审计事件'"
            :description="activeFilterCount ? '放宽筛选条件或重置后重新查询，也可以缩短追踪号与对象编号。' : '数据治理、认领审核与权限变更执行后，会在这里留下可追溯的操作记录。'"
            :action-label="activeFilterCount ? '重置筛选' : '刷新记录'"
            :action-icon="activeFilterCount ? 'reset' : 'refresh'"
            @action="activeFilterCount ? resetFilters() : load(1)"
        />

        <section class="wb-audit-list" aria-label="审计事件列表">
            <article
                v-for="row in rows"
                :key="row.id"
                class="wb-audit-event"
                :class="`is-${resultTone(row.result)}`"
            >
                <header class="wb-audit-head">
                    <StatusBadge
                        :label="row.result"
                        :tone="resultTone(row.result)"
                        :icon="resultTone(row.result) === 'success' ? 'check' : resultTone(row.result) === 'danger' ? 'warning' : 'info'"
                    />
                    <strong class="wb-audit-action">{{ row.action }}</strong>
                    <span class="wb-audit-time">
                        <Icon name="calendar" :size="13" aria-hidden="true" />{{ formatAsOf(row.createdAt) }}
                    </span>
                </header>

                <ul class="wb-audit-meta">
                    <li class="wb-tag">
                        <Icon name="user" :size="13" aria-hidden="true" />
                        {{ row.actorType }}<template v-if="row.actorId"> {{ row.actorId }}</template>
                    </li>
                    <li class="wb-tag">
                        <Icon name="tag" :size="13" aria-hidden="true" />{{ row.objectType }}
                        <span class="mono">{{ row.objectId }}</span>
                    </li>
                    <li class="wb-tag is-muted">
                        <Icon name="link" :size="13" aria-hidden="true" />trace
                        <span class="mono">{{ row.traceId }}</span>
                    </li>
                </ul>

                <p v-if="row.detail" class="wb-audit-detail">{{ row.detail }}</p>

                <div class="wb-diff-wrap">
                    <table class="wb-diff">
                        <caption>字段级对比 · 变更前 / 变更后</caption>
                        <thead>
                            <tr>
                                <th scope="col">字段</th>
                                <th scope="col">变更前</th>
                                <th scope="col">变更后</th>
                            </tr>
                        </thead>
                        <tbody>
                            <tr v-for="field in diffFields(row.beforeValue, row.afterValue)" :key="field.key" :class="{ 'is-changed': field.changed }">
                                <td class="is-field">{{ field.key }}</td>
                                <td class="is-val is-old">{{ field.before }}</td>
                                <td class="is-val">{{ field.after }}</td>
                            </tr>
                        </tbody>
                    </table>
                </div>
            </article>
        </section>
    </WorkPanel>
</template>