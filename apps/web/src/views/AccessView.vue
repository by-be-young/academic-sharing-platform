<script setup lang="ts">
import { computed, ref } from 'vue'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import Segmented from '@/components/Segmented.vue'
import StatusBadge from '@/components/StatusBadge.vue'
import WorkPanel from '@/components/WorkPanel.vue'
import type { IconName } from '@/components/icons'
import type { SegmentedOption } from '@/components/ui-types'
import * as api from '@/api/workbench'
import { ApiError, session } from '@/api/client'
import { hasPermission } from '@/api/permissions'
import { useTask } from '@/api/task'

/**
 * 权限管理：四项权限范围的图形矩阵、授予/撤销切换与操作回执。
 * 权限校验与生效由服务端决定，界面只展示服务端回执，提交成功后清空理由。
 */
const { busy, failed, message, error, run } = useTask()
/** 访客只展示访问门禁，不渲染权限变更表单；无 permission:configure 权限时直接提示无权限。 */
const signedIn = Boolean(session.accessToken)
const forbidden = ref(signedIn && !hasPermission('permission:configure'))

interface PermissionOption {
    value: api.PermissionChange['permission']
    label: string
    icon: IconName
    hint: string
}

const permissions: PermissionOption[] = [
    { value: 'collection:manage', label: '采集管理', icon: 'database', hint: '任务与数据源' },
    { value: 'claim:review', label: '认领审核', icon: 'claim', hint: '认领与申诉' },
    { value: 'data:govern', label: '数据治理', icon: 'network', hint: '合并、更正与恢复' },
    { value: 'permission:configure', label: '权限配置', icon: 'locked', hint: '授予与撤销' },
]

const operationOptions: SegmentedOption[] = [
    { value: 'grant', label: '授予', icon: 'plus' },
    { value: 'revoke', label: '撤销', icon: 'minus' },
]

const account = ref(''), reason = ref('')
const permission = ref<api.PermissionChange['permission']>('collection:manage')
const grant = ref(true)
const receipt = ref<api.PermissionReceipt>()

const selectedLabel = computed(() =>
    permissions.find((item) => item.value === permission.value)?.label ?? permission.value)

const permissionLabel = computed(() =>
    permissions.find((item) => item.value === (receipt.value?.permission ?? permission.value))?.label ?? permission.value)

async function submit() {
    if (forbidden.value) return
    if (!account.value || !reason.value) {
        error.value = null
        failed.value = true
        message.value = '请填写账号编号与变更理由'
        return
    }
    await run(async () => {
        receipt.value = undefined
        const result = await (grant.value ? api.grantPermission : api.revokePermission)(
            account.value, { permission: permission.value, reason: reason.value })
        receipt.value = result
        message.value = result.accountId + (result.granted ? ' 已授予 ' : ' 已撤销 ') + result.permission
        reason.value = ''
    })
    if (error.value instanceof ApiError && error.value.status === 403) forbidden.value = true
}
</script>

<template>
    <WorkPanel
        admin
        title="权限管理"
        icon="locked"
        code="ADMIN / ACCESS"
        :busy="busy"
        :failed="failed"
        :message="message"
        :guest="!signedIn"
        :forbidden="forbidden"
        forbidden-text="当前账号没有「权限配置」权限。如需授予或撤销权限，请联系管理员授予 permission:configure 权限。"
        gate-text="登录并具备权限配置权限后，可授予或撤销操作权限并查看回执。"
    >
        <form class="wb-form-card wb-access-form" @submit.prevent="submit">
            <header class="wb-form-card-head">
                <span class="wb-form-glyph" aria-hidden="true"><Icon name="locked" :size="18" /></span>
                <div>
                    <h2>权限变更</h2>
                    <p>选择权限范围并填写账号与理由，一次只提交一次写入。</p>
                </div>
            </header>

            <fieldset class="wb-perm-field">
                <legend class="wb-perm-legend">权限范围</legend>
                <div class="wb-perm-grid">
                    <button
                        v-for="item in permissions"
                        :key="item.value"
                        type="button"
                        class="wb-perm-cell"
                        :class="{ 'is-active': permission === item.value }"
                        :aria-pressed="permission === item.value"
                        @click="permission = item.value"
                    >
                        <span class="wb-perm-icon" aria-hidden="true"><Icon :name="item.icon" :size="18" /></span>
                        <span class="wb-perm-name">{{ item.label }}</span>
                        <span class="wb-perm-code">{{ item.value }}</span>
                        <span class="wb-perm-state">
                            <Icon :name="permission === item.value ? 'check' : 'minus'" :size="13" aria-hidden="true" />
                            {{ item.hint }}
                        </span>
                    </button>
                </div>
            </fieldset>

            <div class="wb-form-grid">
                <div class="wb-field">
                    <span class="wb-field-cap"><Icon name="id-card" :size="13" aria-hidden="true" />账号编号</span>
                    <input v-model.trim="account" required aria-label="账号编号" placeholder="输入被授权账号编号" />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap"><Icon name="edit" :size="13" aria-hidden="true" />操作</span>
                    <Segmented
                        :model-value="grant ? 'grant' : 'revoke'"
                        :options="operationOptions"
                        label="操作"
                        block
                        @update:model-value="(value) => (grant = value === 'grant')"
                    />
                </div>
                <div class="wb-field">
                    <span class="wb-field-cap"><Icon name="quote" :size="13" aria-hidden="true" />变更理由</span>
                    <input v-model.trim="reason" required aria-label="变更理由" placeholder="填写授予或撤销理由" />
                </div>
            </div>

            <div class="wb-access-submit">
                <p class="wb-access-summary" role="status">
                    <span class="wb-access-summary-glyph" :class="{ 'is-revoke': !grant }" aria-hidden="true">
                        <Icon :name="grant ? 'plus' : 'minus'" :size="15" />
                    </span>
                    <span>
                        将{{ grant ? '授予' : '撤销' }}账号
                        <strong class="mono">{{ account || '待填写' }}</strong>
                        的「{{ selectedLabel }}」权限
                    </span>
                </p>
                <ActionButton
                    type="submit"
                    :variant="grant ? 'signal' : 'plate'"
                    :icon="grant ? '✓' : '−'"
                    :text="grant ? '确认授予' : '确认撤销'"
                />
            </div>
        </form>

        <div
            v-if="receipt"
            class="wb-access-receipt"
            :class="receipt.granted ? 'is-granted' : 'is-revoked'"
            role="status"
        >
            <span class="wb-evidence-glyph" aria-hidden="true">
                <Icon :name="receipt.granted ? 'plus' : 'minus'" :size="18" />
            </span>
            <div class="wb-receipt-card-text">
                <strong>{{ receipt.accountId }} · {{ receipt.permission }}</strong>
                <span>{{ receipt.granted ? '已授予' : '已撤销' }}「{{ permissionLabel }}」权限</span>
            </div>
            <StatusBadge
                :label="receipt.granted ? '已授予' : '已撤销'"
                :tone="receipt.granted ? 'success' : 'danger'"
                :icon="receipt.granted ? 'check' : 'minus'"
            />
        </div>
    </WorkPanel>
</template>