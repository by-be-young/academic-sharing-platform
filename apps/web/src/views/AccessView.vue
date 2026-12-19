<script setup lang="ts">
/**
 * 页面 14 权限范围：四类逻辑权限说明与账号权限授予/撤销。
 * 所有变更走服务端校验、审计与幂等键；不提供字段级权限，前端隐藏入口不能代替服务端鉴权。
 */
import { computed, ref, watch } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import AdminNav from '@/components/AdminNav.vue'
import PageHeading from '@/components/PageHeading.vue'
import { api, newIdempotencyKey, toApiError } from '@/api/client'
import type { AdminPermission, PermissionReceipt } from '@/api/contract'
import { permissionLabel } from '@/api/labels'

const roles: Array<{ id: AdminPermission; name: string; scope: string; boundary: string }> = [
    {
        id: 'collection:manage',
        name: '采集管理',
        scope: '数据源准入、任务提交、停止与失败重开',
        boundary: '采集完成与后续 ETL、检索可见分别反馈',
    },
    {
        id: 'claim:review',
        name: '认领审核',
        scope: '授权范围内的材料核验、通过与驳回',
        boundary: '申请人不得自审；审核依据不可缺失',
    },
    {
        id: 'data:govern',
        name: '数据治理',
        scope: '重复记录、学者关联与分类问题的人工处理，治理与审计查询',
        boundary: '变更前预览影响；执行留审计及可纠正记录',
    },
    {
        id: 'permission:configure',
        name: '权限配置',
        scope: '按已批准岗位规则维护逻辑权限',
        boundary: '前端隐藏入口不能代替服务端鉴权；撤销立即生效',
    },
]

const selected = ref<AdminPermission>('collection:manage')
const accountId = ref('')
const reason = ref('')
const action = ref<'grant' | 'revoke'>('grant')
const submitting = ref(false)
const error = ref('')
const message = ref('')
const receipt = ref<PermissionReceipt | null>(null)
let idempotencyKey: string | null = null

const selectedRole = computed(() => roles.find((role) => role.id === selected.value) ?? roles[0])

watch([accountId, reason, action, selected], () => {
    idempotencyKey = null
})

function errorMessage(errorValue: unknown): string {
    const apiError = toApiError(errorValue, '权限变更失败')
    const trace = apiError.traceId ? `（traceId: ${apiError.traceId}）` : ''
    if (apiError.isUnauthorized) return `请先登录并具备权限配置资格${trace}`
    if (apiError.isForbidden) return `无权执行权限变更：${apiError.message}${trace}`
    if (apiError.isNotFound) return `目标账号不存在：${apiError.message}${trace}`
    if (apiError.isConflict) return `权限变更冲突或继续处理中：${apiError.message}${trace}`
    if (apiError.status === 422) return `权限字段不满足契约：${apiError.message}${trace}`
    if (apiError.status === 400) return `请求参数不合法：${apiError.message}${trace}`
    return `${apiError.message || '权限变更失败'}${trace}`
}

async function submit(): Promise<void> {
    if (submitting.value) return
    error.value = ''
    message.value = ''
    const id = accountId.value.trim()
    const text = reason.value.trim()
    if (!id) {
        error.value = '请填写目标账号 ID。'
        return
    }
    if (!text) {
        error.value = '必须填写变更理由。'
        return
    }
    submitting.value = true
    idempotencyKey ??= newIdempotencyKey()
    try {
        const body = { permission: selected.value, reason: text }
        receipt.value =
            action.value === 'grant'
                ? await api.grantPermission(id, body, idempotencyKey)
                : await api.revokePermission(id, body, idempotencyKey)
        idempotencyKey = null
        message.value = `${action.value === 'grant' ? '授予' : '撤销'}成功：账号 ${receipt.value.accountId} 的 ${permissionLabel(receipt.value.permission)} 权限当前为${receipt.value.granted ? '已授予' : '未授予'}。`
    } catch (errorValue) {
        error.value = errorMessage(errorValue)
    } finally {
        submitting.value = false
    }
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="ACCESS / 14"
            en="ROLE BOUNDARIES"
            title="清楚的职责，明确的边界"
            description="四类逻辑权限分别授权；权限授予与撤销由服务端校验对象资格并写入审计。"
        />
        <AdminNav />
        <div class="queue-layout">
            <aside class="queue-list" aria-label="管理权限类别">
                <button
                    v-for="role in roles"
                    :key="role.id"
                    type="button"
                    class="queue-item"
                    :class="{ 'is-selected': selected === role.id }"
                    :aria-pressed="selected === role.id"
                    @click="selected = role.id"
                >
                    <strong>{{ role.name }}</strong>
                    <small class="mono">{{ role.id }}</small>
                </button>
            </aside>
            <section class="queue-detail">
                <span class="eyebrow">ROLE / {{ selectedRole.id }}</span>
                <h2>{{ selectedRole.name }}</h2>
                <dl class="summary-list">
                    <div>
                        <dt>允许范围</dt>
                        <dd>{{ selectedRole.scope }}</dd>
                    </div>
                    <div>
                        <dt>关键限制</dt>
                        <dd>{{ selectedRole.boundary }}</dd>
                    </div>
                    <div>
                        <dt>变更结果</dt>
                        <dd>权限变更需要校验、理由、幂等键与审计；撤销立即生效。</dd>
                    </div>
                </dl>

                <form class="permission-form" @submit.prevent="submit">
                    <h3>授予 / 撤销权限</h3>
                    <label for="access-account">目标账号 ID</label>
                    <input id="access-account" v-model="accountId" type="text" placeholder="如 account-1" autocomplete="off" />
                    <label for="access-permission">权限码</label>
                    <select id="access-permission" v-model="selected">
                        <option v-for="role in roles" :key="role.id" :value="role.id">
                            {{ role.name }}（{{ role.id }}）
                        </option>
                    </select>
                    <label for="access-action">操作</label>
                    <select id="access-action" v-model="action">
                        <option value="grant">授予</option>
                        <option value="revoke">撤销</option>
                    </select>
                    <label for="access-reason">变更理由</label>
                    <textarea id="access-reason" v-model="reason" rows="3" placeholder="说明职责调整或撤销依据" />
                    <p class="fine-print">权限变更由服务端校验权限配置资格、目标账号存在性与幂等策略；同一幂等键重放首次回执。</p>
                    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
                    <p v-if="message" class="notice" role="status">{{ message }}</p>
                    <dl v-if="receipt" class="summary-list">
                        <div>
                            <dt>回执账号</dt>
                            <dd class="mono">{{ receipt.accountId }}</dd>
                        </div>
                        <div>
                            <dt>回执权限</dt>
                            <dd>{{ permissionLabel(receipt.permission) }}（{{ receipt.permission }}）</dd>
                        </div>
                        <div>
                            <dt>当前状态</dt>
                            <dd>{{ receipt.granted ? '已授予' : '未授予' }}</dd>
                        </div>
                    </dl>
                    <ActionButton :text="action === 'grant' ? '授予权限' : '撤销权限'" size="sm" variant="signal"
                        type="submit" :disabled="submitting" />
                </form>
            </section>
        </div>
    </div>
</template>
