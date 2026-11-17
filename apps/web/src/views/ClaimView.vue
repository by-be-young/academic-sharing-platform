<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute } from 'vue-router'
import PageHeading from '@/components/PageHeading.vue'
import ActionButton from '@/components/ActionButton.vue'
import { scholars, fieldName } from '@/data/demo'

/** 认领交互原型：材料仅保留文件元信息，不读取内容、不上传、不授予资格。 */
interface Evidence {
    name: string
    size: number
}
const route = useRoute()
const target = ref(
    typeof route.query.scholar === 'string' && scholars.some((s) => s.id === route.query.scholar)
        ? route.query.scholar
        : '',
)
const selected = computed(() => scholars.find((s) => s.id === target.value))
const step = ref(0)
const evidence = ref<Evidence[]>([])
const error = ref('')
const accepted = ref(false)
const previewed = ref(false)
const steps = ['选择学者档案', '核对验证材料', '确认申请信息']
function next(): void {
    error.value = ''
    if (step.value === 0 && !selected.value) {
        error.value = '请先选择要认领的学者档案。'
        return
    }
    if (step.value === 1 && !evidence.value.length) {
        error.value = '请添加一份样例材料，或选择本地文件预览材料列表。'
        return
    }
    step.value++
}
function previous(): void {
    step.value--
    error.value = ''
}
function addExample(): void {
    if (evidence.value.some((e) => e.name === '身份说明-虚构样例.pdf')) return
    const sampleSize = 128 * 1024
    if (evidence.value.reduce((sum, file) => sum + file.size, 0) + sampleSize > 20 * 1024 * 1024) {
        error.value = '材料总大小不得超过 20 MB。'
        return
    }
    evidence.value.push({ name: '身份说明-虚构样例.pdf', size: sampleSize })
    error.value = ''
}
function pickFiles(event: Event): void {
    const input = event.target as HTMLInputElement
    const files = Array.from(input.files ?? [])
    const invalid = files.find(
        (file) => !/\.(pdf|jpe?g|png)$/i.test(file.name) || file.size > 5 * 1024 * 1024,
    )
    if (invalid) error.value = '材料仅支持 PDF / JPG / PNG，单个文件不得超过 5 MB。'
    else if (
        files.reduce(
            (sum, f) => sum + f.size,
            evidence.value.reduce((sum, f) => sum + f.size, 0),
        ) >
        20 * 1024 * 1024
    )
        error.value = '材料总大小不得超过 20 MB。'
    else {
        evidence.value.push(...files.map((f) => ({ name: f.name, size: f.size })))
        error.value = ''
    }
    input.value = ''
}
function preview(): void {
    if (!accepted.value) {
        error.value = '请确认已知晓这是一份未实际提交的本地预览。'
        return
    }
    error.value = ''
    previewed.value = true
}
function restart(): void {
    step.value = 0
    previewed.value = false
    accepted.value = false
    evidence.value = []
    error.value = ''
}
</script>
<template>
    <div class="workspace wrap">
        <PageHeading
            code="CLAIM / 05"
            en="CLAIM YOUR PROFILE"
            title="建立你的学术身份"
            description="找到属于你的档案，了解材料核验与人工审核流程。"
        />
        <div class="claim-layout">
            <section class="form-panel">
                <ol class="stepper">
                    <li
                        v-for="(label, i) in steps"
                        :key="label"
                        :class="{ 'is-current': i === step, 'is-complete': i < step }"
                        :aria-current="i === step ? 'step' : undefined"
                    >
                        <span class="mono">{{ i < step ? '✓' : '0' + (i + 1) }}</span><strong>{{
                            label
                        }}</strong>
                    </li>
                </ol>
                <template v-if="!previewed">
                    <form @submit.prevent="step < 2 ? next() : preview()">
                        <div v-if="step === 0" class="form-section">
                            <span class="eyebrow">01 / FIND YOUR PROFILE</span>
                            <h2>选择要认领的学者档案</h2>
                            <p class="muted">使用下列虚构档案体验认领流程，无需填写真实个人信息。</p>
                            <label for="claim-scholar">目标学者</label
                            ><select id="claim-scholar" v-model="target">
                                <option value="">请选择学者档案</option>
                                <option v-for="scholar in scholars" :key="scholar.id" :value="scholar.id">
                                    {{ scholar.name }} · {{ scholar.institution
                                    }}{{ scholar.claimed ? '（已认领样例）' : '（未认领）' }}
                                </option>
                            </select>
                            <div v-if="selected" class="selected-profile">
                                <span class="scholar-avatar mono">{{ selected.initials }}</span>
                                <div>
                                    <strong>{{ selected.name }}</strong>
                                    <p>{{ selected.institution }}</p>
                                    <small
                                        >{{ fieldName(selected.field) }} ·
                                        {{ selected.claimed ? '已认领样例' : '未认领' }}</small
                                    >
                                </div>
                            </div>
                            <div class="notice">
                                <strong>账号与学者是两个对象</strong>
                                <p>
                                    真实提交需要登录。一个账号至多持有一个已认领学者身份；本页不会授予门户管理资格。
                                </p>
                            </div>
                        </div>
                        <div v-else-if="step === 1" class="form-section">
                            <span class="eyebrow">02 / IDENTITY EVIDENCE</span>
                            <h2>核对身份验证材料</h2>
                            <p class="muted">
                                请使用样例材料体验界面。选择本地文件时仅显示名称与大小，不读取或上传文件内容。
                            </p>
                            <div class="upload-zone">
                                <span class="empty-symbol" aria-hidden="true">↑</span
                                ><strong>添加身份说明或学术身份材料</strong>
                                <p>PDF / JPG / PNG · 单件 ≤ 5 MB · 合计 ≤ 20 MB</p>
                                <div class="button-row">
                                    <ActionButton
                                        text="添加样例材料"
                                        size="sm"
                                        :rail="false"
                                        @click="addExample"
                                    /><label class="file-picker"
                                        >选择本地文件<input
                                            type="file"
                                            accept=".pdf,.jpg,.jpeg,.png"
                                            multiple
                                            @change="pickFiles"
                                    /></label>
                                </div>
                            </div>
                            <ul class="evidence-list">
                                <li v-for="(file, i) in evidence" :key="i">
                                    <span
                                        ><strong>{{ file.name }}</strong
                                        ><small class="mono"
                                            >{{ (file.size / 1024).toFixed(0) }} KB</small
                                        ></span
                                    ><button
                                        type="button"
                                        class="icon-button"
                                        :aria-label="'移除' + file.name"
                                        @click="evidence.splice(i, 1)"
                                    >
                                        ×
                                    </button>
                                </li>
                            </ul>
                        </div>
                        <div v-else class="form-section">
                            <span class="eyebrow">03 / REVIEW YOUR REQUEST</span>
                            <h2>确认申请信息</h2>
                            <dl class="summary-list">
                                <div>
                                    <dt>目标档案</dt>
                                    <dd>{{ selected?.name }}</dd>
                                </div>
                                <div>
                                    <dt>所属机构</dt>
                                    <dd>{{ selected?.institution }}</dd>
                                </div>
                                <div>
                                    <dt>验证材料</dt>
                                    <dd>{{ evidence.length }} 份 · 仅本地预览</dd>
                                </div>
                                <div>
                                    <dt>资格授予</dt>
                                    <dd>真实申请审核通过后授予</dd>
                                </div>
                            </dl>
                            <label class="checkbox-row"
                                ><input v-model="accepted" type="checkbox" /><span
                                    >我已知晓本次仅生成界面预览，申请未实际提交。</span
                                ></label
                            >
                        </div>
                        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
                        <div class="form-actions">
                            <button v-if="step > 0" type="button" class="secondary-button" @click="previous">
                                ← 上一步</button
                            ><ActionButton
                                :text="step < 2 ? '下一步' : '生成申请预览'"
                                variant="signal"
                                type="submit"
                            />
                        </div>
                    </form>
                </template>
                <div v-else class="preview-success">
                    <span class="success-symbol" aria-hidden="true">✓</span
                    ><span class="eyebrow">PREVIEW GENERATED</span>
                    <h2>申请信息已在本地预览</h2>
                    <p>目标门户：{{ selected?.name }}。申请未发送，也未进入真实审核队列。</p>
                    <div class="request-id">
                        <span>预览编号</span><strong class="mono">PREVIEW-0001</strong>
                    </div>
                    <ol class="timeline">
                        <li class="is-done">
                            <strong>本地预览完成</strong><span>材料仅在当前页面显示</span>
                        </li>
                        <li><strong>身份验证</strong><span>未开始 · 待真实提交</span></li>
                        <li><strong>人工审核</strong><span>未开始 · 通过后才能维护门户</span></li>
                    </ol>
                    <div class="button-row">
                        <ActionButton text="重新体验" size="sm" @click="restart" /><ActionButton
                            text="查看审核反馈样张"
                            to="/claim/status"
                            size="sm"
                        />
                    </div>
                </div>
            </section>
            <aside class="claim-guide dark-panel">
                <span class="eyebrow">A PROFILE OF YOUR OWN</span>
                <h2>让研究足迹，<br />成为你的名片。</h2>
                <p>将散落在不同来源的学术成果，整理到一个清晰的门户中。</p>
                <div class="profile-rule" />
                <h3>认领流程说明</h3>
                <ol>
                    <li>
                        <strong>材料核验</strong>
                        <p>依据材料的清晰、有效与一致性进行核验。</p>
                    </li>
                    <li>
                        <strong>人工审核</strong>
                        <p>不自动通过；申请人不得审核本人申请。</p>
                    </li>
                    <li>
                        <strong>结果反馈</strong>
                        <p>可查看审核结果，驳回时展示理由并通过新申请重新提交。</p>
                    </li>
                </ol>
                <div class="guide-note">真实材料保留至审核结束后 90 天；本地预览刷新后清空。</div>
            </aside>
        </div>
    </div>
</template>
