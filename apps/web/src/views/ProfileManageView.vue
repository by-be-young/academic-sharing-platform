<script setup lang="ts">
/** 以完善度接口核验维护资格，使用当前门户版本提交，冲突后保留输入供重读比较。 */
import { computed, ref, watch } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import ActionButton from '@/components/ActionButton.vue'
import Icon from '@/components/Icon.vue'
import StatePanel from '@/components/StatePanel.vue'
import ScholarAvatar from '@/components/ScholarAvatar.vue'
import WorkGate from '@/components/WorkGate.vue'
import type { IconName } from '@/components/icons'
import { canMaintainPortal } from '@/api/permissions'
import { api, ApiError, session } from '@/api/client'
import type { PortalCompleteness, ScholarCard, ScholarPortal } from '@/api/contract'

const route = useRoute()
const scholarId = computed(() => String(route.query.scholar ?? ''))
const portal = ref<ScholarPortal | null>(null)
const checklist = ref<PortalCompleteness['missingItems']>([])
const status = ref<'loading' | 'ready' | 'error' | 'forbidden' | 'guest' | 'pick'>('loading')
const message = ref('')
const saving = ref(false)
const name = ref('')
const orcid = ref('')
const fields = ref('')
const visibility = ref<'' | 'public' | 'restricted'>('')
const fieldsEditable = ref(false)
const conflict = ref(false)
let loadSequence = 0
/** 访客只展示门禁，不读取维护资格；登录回跳后重新挂载再加载。 */
const signedIn = Boolean(session.accessToken)
const loginTo = computed(() => ({
    name: 'login',
    query: { redirect: route.fullPath },
}))

/** 选人态：工作台内直接按姓名或机构搜索公开学者，选中后携带 scholar 查询参数进入维护。 */
const pickQuery = ref('')
const pickState = ref<'idle' | 'loading' | 'done' | 'error'>('idle')
const pickResults = ref<ScholarCard[]>([])
const pickTotal = ref(0)
const pickError = ref('')
let pickSequence = 0

async function searchScholars(): Promise<void> {
    const keyword = pickQuery.value.trim()
    if (!keyword) {
        pickState.value = 'error'
        pickError.value = '请输入学者姓名、机构或关键词后再搜索。'
        return
    }
    const sequence = ++pickSequence
    pickState.value = 'loading'
    pickError.value = ''
    try {
        const result = await api.searchScholars({ q: keyword, page: 1, size: 6 })
        if (sequence !== pickSequence) return
        pickResults.value = result.items.filter(item => canMaintainPortal(item.id))
        pickTotal.value = pickResults.value.length
        pickState.value = 'done'
    } catch (error) {
        if (sequence !== pickSequence) return
        pickError.value = error instanceof ApiError ? error.message : '学者搜索暂时不可用，请稍后重试。'
        pickState.value = 'error'
    }
}

async function load(): Promise<void> {
    const sequence = ++loadSequence
    const id = scholarId.value
    status.value = 'loading'
    message.value = ''
    conflict.value = false
    visibility.value = ''
    if (!signedIn) {
        status.value = 'guest'
        return
    }
    if (!canMaintainPortal(id || undefined)) {
        status.value = 'forbidden'
        message.value = '请使用已获该学者门户维护授权的账号。'
        return
    }
    if (!id) {
        status.value = 'pick'
        return
    }
    try {
        const completeness = await api.getPortalCompleteness(id)
        if (sequence !== loadSequence) return
        const current = await api.getScholarPortal(id)
        if (sequence !== loadSequence) return
        portal.value = current
        checklist.value = completeness.missingItems
        name.value = current.scholar.name
        orcid.value = current.scholar.orcid ?? ''
        fields.value = (current.researchFields ?? []).join(', ')
        fieldsEditable.value = current.researchFields !== null
        status.value = 'ready'
    } catch (error) {
        if (sequence !== loadSequence) return
        status.value = error instanceof ApiError && error.status === 403 ? 'forbidden' : 'error'
        message.value = error instanceof ApiError ? error.message : '门户维护读取失败'
    }
}

async function save(kind: 'profile' | 'visibility'): Promise<void> {
    if (!portal.value || status.value !== 'ready' || saving.value || conflict.value) return
    if (kind === 'visibility' && !visibility.value) return
    saving.value = true
    message.value = ''
    const current = portal.value
    const id = scholarId.value
    try {
        const key = globalThis.crypto.randomUUID()
        const version = current.version
        const receipt = kind === 'profile'
            ? await api.updateScholarPortal(id, {
                version, name: name.value, orcid: orcid.value || null,
                ...(fieldsEditable.value ? { researchFields: fields.value.split(',').map(s => s.trim()).filter(Boolean) } : {}),
            }, key)
            : await api.setPortalVisibility(id, {
                version, portalInformation: visibility.value as 'public' | 'restricted', claimEvidence: 'authorized_only',
            }, key)
        if (portal.value !== current || scholarId.value !== id) return
        current.version = receipt.version
        message.value = '已保存。'
        try {
            const refreshed = await api.getPortalCompleteness(id)
            if (portal.value === current && scholarId.value === id) checklist.value = refreshed.missingItems
        } catch (error) {
            if (portal.value !== current || scholarId.value !== id) return
            if (error instanceof ApiError && error.isForbidden) {
                status.value = 'forbidden'
                message.value = '保存后已无权读取完善提示。'
                return
            }
            message.value = '已保存，完善提示刷新失败，请重新读取。'
        }
    } catch (error) {
        if (portal.value !== current || scholarId.value !== id) return
        conflict.value = error instanceof ApiError && error.status === 409
        if (error instanceof ApiError && error.status === 403) status.value = 'forbidden'
        message.value = conflict.value ? '对象版本已变化，输入已保留。请重新读取后核对并提交。'
            : error instanceof ApiError ? error.message : '保存失败，请重试。'
    } finally {
        saving.value = false
    }
}

function itemLink(item: PortalCompleteness['missingItems'][number]): string {
    return item.kind === 'missingField' ? `#profile-${item.field}` : `/outputs/${item.targetId}`
}
function itemLabel(item: PortalCompleteness['missingItems'][number]): string {
    const labels: Record<string, string> = { orcid: 'ORCID', institutionNames: '所属机构', researchFields: '研究领域' }
    return item.kind === 'missingField' ? `补充${labels[item.field ?? ''] ?? item.field}`
        : item.kind === 'unlinkedOutput' ? `核对未关联成果 ${item.targetId}` : `补齐成果来源 ${item.targetId}`
}
function itemIcon(item: PortalCompleteness['missingItems'][number]): IconName {
    if (item.kind === 'missingField') return 'id-card'
    return item.kind === 'unlinkedOutput' ? 'link' : 'file'
}
watch(scholarId, () => void load(), { immediate: true })
</script>
<template>
    <div class="workspace wrap wb-page">
        <header class="wb-head">
            <span class="wb-head-glyph" aria-hidden="true"><Icon name="id-card" :size="22" /></span>
            <div class="wb-head-text">
                <p class="wb-head-kicker">
                    <span class="mono">PROFILE / 03</span>
                    <span aria-hidden="true">/</span>
                    <span>格物志工作台</span>
                </p>
                <h1 class="wb-head-title">门户维护</h1>
            </div>
            <div class="wb-head-chips">
                <span class="wb-chip is-applicant">
                    <Icon name="claim" :size="15" aria-hidden="true" />申请人
                </span>
                <span v-if="portal" class="wb-chip is-online">
                    <Icon name="check" :size="15" aria-hidden="true" />已载入
                </span>
                <RouterLink v-if="scholarId" :to="`/scholars/${scholarId}`" class="wb-guest-link">
                    <Icon name="back" :size="15" aria-hidden="true" />
                    <span>返回学者门户</span>
                </RouterLink>
            </div>
        </header>

        <WorkGate
            v-if="status === 'guest'"
            icon="id-card"
            kicker="ACCOUNT REQUIRED / 登录后访问"
            title="登录后维护学者门户"
            message="门户维护与认领申请共用工作台账号；登录后可编辑已认领学者的信息、研究领域与可见范围。"
            primary-label="账号登录"
            :primary-to="loginTo"
            secondary-label="浏览学者目录"
            secondary-to="/archive/scholars"
        />
        <section v-else-if="status === 'pick'" class="wb-pick" aria-labelledby="wb-pick-title">
            <header class="wb-pick-head">
                <span class="wb-pick-glyph" aria-hidden="true"><Icon name="id-card" :size="24" /></span>
                <div class="wb-pick-head-text">
                    <p class="wb-pick-kicker mono">SCHOLAR PORTAL / 门户入口</p>
                    <h2 id="wb-pick-title">选择要维护的学者门户</h2>
                    <p class="wb-pick-desc">搜索结果只列出当前账号可维护的学者门户。</p>
                </div>
            </header>

            <form class="wb-pick-search" @submit.prevent="searchScholars">
                <label class="sr-only" for="wb-pick-query">搜索学者姓名或机构</label>
                <div class="wb-pick-search-box">
                    <Icon name="search" :size="18" aria-hidden="true" />
                    <input
                        id="wb-pick-query"
                        v-model.trim="pickQuery"
                        type="search"
                        placeholder="输入学者姓名或机构关键词"
                        autocomplete="off"
                    />
                </div>
                <button type="submit" class="wb-btn is-signal" :disabled="pickState === 'loading'">
                    <Icon name="search" :size="16" aria-hidden="true" />
                    <span>{{ pickState === 'loading' ? '搜索中…' : '搜索学者' }}</span>
                </button>
            </form>

            <p v-if="pickState === 'error'" class="wb-pick-msg is-error" role="alert">
                <Icon name="warning" :size="15" aria-hidden="true" />
                <span>{{ pickError }}</span>
            </p>
            <p v-else-if="pickState === 'loading'" class="wb-pick-msg" role="status">
                <Icon name="refresh" :size="15" class="wb-spin" aria-hidden="true" />
                <span>正在搜索学者…</span>
            </p>
            <template v-else-if="pickState === 'done'">
                <p v-if="!pickResults.length" class="wb-pick-msg">
                    <Icon name="info" :size="15" aria-hidden="true" />
                    <span>未找到匹配学者，可尝试更短的关键词，或前往学者目录按机构筛查。</span>
                </p>
                <template v-else>
                    <p class="wb-pick-meta">
                        找到 <strong class="mono">{{ pickTotal }}</strong> 位学者 · 显示前 {{ pickResults.length }} 位
                    </p>
                    <ul class="wb-pick-results">
                        <li v-for="item in pickResults" :key="item.id">
                            <RouterLink
                                class="wb-pick-item"
                                :to="{ name: 'profile-manage', query: { scholar: item.id } }"
                                :title="`${item.name} · 学者编号 ${item.id}`"
                            >
                                <ScholarAvatar :name="item.name" size="sm" />
                                <span class="wb-pick-item-main">
                                    <strong>{{ item.name }}</strong>
                                    <span>{{ item.institutionNames.join(' · ') || '机构未提供' }}</span>
                                </span>
                                <span class="wb-tag" :class="item.claimState === 'claimed' ? 'is-signal' : 'is-muted'">
                                    {{ item.claimState === 'claimed' ? '已认领' : '未认领' }}
                                </span>
                                <span class="wb-pick-go">
                                    <span>选择并维护</span>
                                    <Icon name="forward" :size="14" aria-hidden="true" />
                                </span>
                            </RouterLink>
                        </li>
                    </ul>
                </template>
            </template>

            <div class="wb-pick-links">
                <RouterLink class="wb-gate-btn is-primary" to="/archive/scholars">
                    <Icon name="search" :size="16" aria-hidden="true" />
                    <span>去学者目录</span>
                    <Icon class="wb-gate-btn-arrow" name="forward" :size="14" aria-hidden="true" />
                </RouterLink>
                <RouterLink class="wb-gate-btn" to="/workbench/claims">
                    <Icon name="claim" :size="16" aria-hidden="true" />
                    <span>返回我的申请</span>
                </RouterLink>
            </div>
        </section>
        <StatePanel v-else-if="status === 'loading'" kind="loading" title="正在读取维护资格与门户" />
        <StatePanel v-else-if="status === 'forbidden'" kind="forbidden" title="无权维护此门户" :message="message" />
        <StatePanel v-else-if="status === 'error'" kind="error" title="门户维护暂时不可用" :message="message">
            <ActionButton text="重新读取" @click="load" />
        </StatePanel>

        <div v-else class="wb-profile-layout">
            <aside class="wb-profile-panel dark-panel">
                <h2>
                    <Icon name="id-card" :size="18" aria-hidden="true" />
                    完善提示
                    <span class="wb-profile-count">{{ checklist.length }}</span>
                    项
                </h2>
                <p v-if="!checklist.length" class="wb-profile-hint">
                    <Icon name="check" :size="15" aria-hidden="true" />
                    <span>当前维护清单为空</span>
                </p>
                <ul v-else class="wb-maintenance">
                    <li v-for="(item, index) in checklist" :key="index">
                        <a :href="itemLink(item)">
                            <Icon :name="itemIcon(item)" :size="16" aria-hidden="true" />
                            <span>{{ itemLabel(item) }}</span>
                            <Icon name="forward" :size="14" aria-hidden="true" />
                        </a>
                    </li>
                </ul>
                <p class="wb-profile-hint">
                    <Icon name="help" :size="14" aria-hidden="true" />
                    <span>完善项与门户字段和关联成果对应，修改后需重新读取核对。</span>
                </p>
            </aside>

            <div class="wb-profile-forms">
                <form class="wb-form-card" @submit.prevent="save('profile')">
                    <header class="wb-form-card-head">
                        <span class="wb-form-glyph" aria-hidden="true"><Icon name="edit" :size="18" /></span>
                        <div>
                            <h2>门户信息</h2>
                            <p>姓名、ORCID 与研究领域随门户版本保存，版本冲突时输入保留。</p>
                        </div>
                    </header>
                    <div class="wb-field-pair">
                        <div class="wb-field">
                            <label class="sr-only" for="profile-name">姓名</label>
                            <span class="wb-field-cap" aria-hidden="true">姓名</span>
                            <input id="profile-name" v-model="name" required aria-label="姓名" />
                        </div>
                        <div class="wb-field">
                            <label class="sr-only" for="profile-orcid">ORCID</label>
                            <span class="wb-field-cap" aria-hidden="true">ORCID</span>
                            <input id="profile-orcid" v-model="orcid" pattern="[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{3}[0-9X]" aria-label="ORCID" placeholder="0000-0000-0000-0000" />
                        </div>
                        <div class="wb-field">
                            <label class="sr-only" for="profile-researchFields">研究领域代码，以英文逗号分隔</label>
                            <span class="wb-field-cap" aria-hidden="true"><Icon name="tag" :size="13" />研究领域代码，以英文逗号分隔</span>
                            <input id="profile-researchFields" v-model="fields" :disabled="!fieldsEditable" aria-label="研究领域代码，以英文逗号分隔" placeholder="如 0812, 0811" />
                        </div>
                        <div class="wb-kv">
                            <span class="wb-kv-cap"><Icon name="building" :size="13" aria-hidden="true" />所属机构</span>
                            <span id="profile-institutionNames" class="wb-kv-val">{{ portal?.scholar.institutionNames.join('、') || '未提供' }}</span>
                        </div>
                    </div>
                    <div class="wb-form-actions">
                        <ActionButton text="保存门户信息" type="submit" variant="plate" :disabled="saving || conflict" />
                    </div>
                </form>

                <form class="wb-form-card" @submit.prevent="save('visibility')">
                    <header class="wb-form-card-head">
                        <span class="wb-form-glyph" aria-hidden="true"><Icon name="eye" :size="18" /></span>
                        <div>
                            <h2>对象可见性</h2>
                            <p>门户展示信息整体的目标可见性，认领材料仅授权对象可访问。</p>
                        </div>
                    </header>
                    <div class="wb-field">
                        <label class="sr-only" for="portal-visibility">门户展示信息整体的目标可见性</label>
                        <span class="wb-field-cap" aria-hidden="true"><Icon name="eye" :size="13" />门户展示信息整体的目标可见性</span>
                        <select id="portal-visibility" v-model="visibility" required aria-label="门户展示信息整体的目标可见性">
                            <option value="" disabled>选择可见性</option>
                            <option value="public">公开</option>
                            <option value="restricted">受限</option>
                        </select>
                    </div>
                    <div class="wb-vis-preview" aria-hidden="true">
                        <div class="wb-vis-tile" :class="{ 'is-active': visibility === 'public' }">
                            <span class="wb-vis-tile-glyph"><Icon name="eye" :size="18" /></span>
                            <div>
                                <strong>公开</strong>
                                <span>访客可查看门户信息</span>
                            </div>
                        </div>
                        <div class="wb-vis-tile" :class="{ 'is-active': visibility === 'restricted' }">
                            <span class="wb-vis-tile-glyph"><Icon name="locked" :size="18" /></span>
                            <div>
                                <strong>受限</strong>
                                <span>仅授权对象可访问</span>
                            </div>
                        </div>
                    </div>
                    <p class="wb-profile-note">
                        <Icon name="locked" :size="15" aria-hidden="true" />
                        <span>认领材料仅授权对象可访问。</span>
                    </p>
                    <p v-if="visibility === 'restricted'" class="wb-profile-note">
                        <Icon name="info" :size="15" aria-hidden="true" />
                        <span>保存后，未获授权的访客将无法查看门户信息。</span>
                    </p>
                    <div class="wb-form-actions">
                        <ActionButton text="应用可见性" type="submit" variant="plate" :disabled="saving || conflict" />
                    </div>
                </form>

                <p v-if="message" class="wb-msg" :class="conflict ? 'is-error' : 'is-ok'" role="status">
                    <Icon :name="conflict ? 'warning' : 'success'" :size="18" aria-hidden="true" />
                    <span>{{ message }}</span>
                </p>
                <div class="wb-form-actions">
                    <ActionButton text="重新读取门户" :disabled="saving" @click="load" />
                </div>
            </div>
        </div>
    </div>
</template>