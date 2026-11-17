<script setup lang="ts">
import { ref } from 'vue'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import { outputs } from '@/data/demo'
/** 门户维护设计样张，表单仅留在组件内存，不改变公开档案或成果关联。 */
const bio = ref('研究多源异构数据中的知识组织、实体关联与信息检索。')
const website = ref('')
const message = ref('')
const tab = ref('profile')
const own = outputs.filter((o) => o.authors.includes('S001'))
function save(): void {
    message.value = bio.value.trim()
        ? '修改已在本地预览。公开档案与真实授权均未改变；刷新后恢复样例。'
        : '请填写研究简介。'
}
function previewRelation(title: string): void {
    message.value =
        '已选择“' + title + '”的关联维护预览。解除关联不等于删除成果；正式操作需要确认授权并留下变更记录。'
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="PROFILE EDIT / 12"
            en="MAINTAIN YOUR PROFILE"
            title="整理你的研究档案"
            description="已认领学者的维护界面样张。当前未建立登录会话，也不具备实际编辑权限。"
        />
        <div class="detail-layout">
            <aside class="profile-panel dark-panel">
                <span class="eyebrow">MAINTENANCE GUIDE</span>
                <h2>从缺失信息开始</h2>
                <p>完善提示是维护清单，不是学术评分或排名。</p>
                <ul class="maintenance-list">
                    <li>补充公开主页链接</li>
                    <li>核对尚未关联的成果</li>
                    <li>补齐成果来源追溯项</li>
                </ul>
                <p class="fine-print">认领材料独立保护；公开门户不提供字段级可见性开关。</p>
                <ActionButton text="返回公开门户" to="/scholars/S001" size="sm" />
            </aside>
            <section class="content-panel">
                <div class="pill-tabs">
                    <button
                        type="button"
                        :class="{ 'is-active': tab === 'profile' }"
                        :aria-pressed="tab === 'profile'"
                        @click="tab = 'profile'"
                    >
                        门户信息</button
                    ><button
                        type="button"
                        :class="{ 'is-active': tab === 'outputs' }"
                        :aria-pressed="tab === 'outputs'"
                        @click="tab = 'outputs'"
                    >
                        关联成果
                    </button>
                </div>
                <form v-if="tab === 'profile'" @submit.prevent="save">
                    <h2>公开门户信息 · 林知远样例</h2>
                    <label for="profile-bio">研究简介</label
                    ><textarea id="profile-bio" v-model="bio" rows="6" /><label for="profile-website"
                        >公开主页（只填样例信息）</label
                    ><input
                        id="profile-website"
                        v-model="website"
                        type="url"
                        placeholder="https://example.org"
                    />
                    <p class="fine-print">只能维护本人门户及授权关联成果；共同署名不会自动产生管理资格。</p>
                    <ActionButton text="预览保存结果" size="sm" variant="signal" type="submit" />
                </form>
                <div v-else>
                    <h2>授权关联成果 · 固定样例</h2>
                    <p class="muted">新增、修改与解除关联均须校验对象权限；此处不新增实际成果。</p>
                    <article v-for="o in own" :key="o.id" class="manage-record">
                        <div>
                            <span class="mono">{{ o.id }}</span>
                            <h3>{{ o.title }}</h3>
                        </div>
                        <button class="secondary-button" type="button" @click="previewRelation(o.title)">
                            维护关联
                        </button>
                    </article>
                </div>
                <p v-if="message" class="notice" role="status">{{ message }}</p>
            </section>
        </div>
    </div>
</template>
