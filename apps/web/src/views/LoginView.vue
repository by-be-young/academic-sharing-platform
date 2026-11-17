<script setup lang="ts">
import { ref } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
const role = ref('applicant')
const message = ref('')
const states = [
    { id: 'applicant', name: '认领申请人', detail: '查看申请与审核反馈', to: '/claim/status' },
    { id: 'scholar', name: '已认领学者', detail: '维护本人门户与授权成果', to: '/profile/manage' },
    { id: 'admin', name: '平台管理员', detail: '按岗位访问管理功能', to: '/admin/collection' },
]
/** 只读演示账号，不读取密码、创建会话、持久化角色或绕过对象授权。 */
function preview(): void {
    message.value = '登录结果仅作界面演示。未发送凭据、未创建登录会话，也未授予所选角色。'
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="IDENTITY / 13"
            en="ACCESS YOUR WORKSPACE"
            title="回到你的研究现场"
            description="浏览公开档案无需登录。申请认领与维护门户需要通过身份与权限校验。"
        />
        <div class="detail-layout">
            <aside class="profile-panel dark-panel">
                <span class="eyebrow">IDENTITY & ACCESS</span>
                <h2>账号、档案、资格<br />各司其职</h2>
                <p>登录账号用于识别申请人；学者档案用于组织学术信息；审核通过才授予对应管理资格。</p>
                <p>申请人不能审核自己的申请，四类管理权限分别授权。</p>
            </aside>
            <section class="content-panel">
                <h2>登录界面样张</h2>
                <p class="muted">使用只读演示信息，不填写真实账号或密码。</p>
                <form @submit.prevent="preview">
                    <label for="login-account">演示账号</label
                    ><input id="login-account" value="demo.scholar" autocomplete="off" readonly /><label
                        for="login-password"
                        >演示密码</label
                    ><input
                        id="login-password"
                        type="password"
                        value="preview-only"
                        autocomplete="off"
                        readonly
                    /><label for="login-role">查看角色界面</label
                    ><select id="login-role" v-model="role">
                        <option v-for="r in states" :key="r.id" :value="r.id">{{ r.name }}</option>
                    </select>
                    <p>{{ states.find((r) => r.id === role)?.detail }}</p>
                    <ActionButton text="预览登录反馈" type="submit" variant="signal" size="sm" />
                </form>
                <p v-if="message" class="notice" role="status">{{ message }}</p>
                <ActionButton
                    v-if="message"
                    text="查看所选角色样张"
                    :to="states.find((r) => r.id === role)?.to"
                    size="sm"
                />
                <p class="fine-print">
                    会话失效返回登录页并保留安全的站内返回目标；无权限操作使用独立的禁止访问页面，不显示为无数据。
                </p>
            </section>
        </div>
    </div>
</template>
