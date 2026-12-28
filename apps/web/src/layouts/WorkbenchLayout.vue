<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { RouterLink, RouterView, useRoute } from 'vue-router'

import Breadcrumb from '@/components/Breadcrumb.vue'
import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'
import { session } from '@/api/client'
import { ADMIN_MODULE_PERMISSION, hasPermission, type PermissionCode } from '@/api/permissions'

/**
 * 工作台外壳：桌面左侧模块图标导航，顶部面包屑与状态汇总芯片；
 * 窄屏模块导航改为单行横向滚动并自动将当前模块滚入视野，未登录时给出访客说明与登录、学者认领图形入口。
 * 导航只表达入口，权限判断仍由网关与业务服务执行。
 */
interface WorkModule {
    label: string
    route: string
    icon: IconName
    permission?: PermissionCode
}

const groups: { key: string; title: string; items: WorkModule[] }[] = [
    {
        key: 'applicant',
        title: '申请与维护',
        items: [
            { label: '我的申请', route: 'claim-status', icon: 'claim' },
            { label: '门户维护', route: 'profile-manage', icon: 'id-card' },
        ],
    },
    {
        key: 'admin',
        title: '管理模块',
        items: [
            { label: '采集任务', route: 'admin-collection', icon: 'database', permission: ADMIN_MODULE_PERMISSION['admin-collection'] },
            { label: '认领审核', route: 'admin-claims', icon: 'check', permission: ADMIN_MODULE_PERMISSION['admin-claims'] },
            { label: '数据治理', route: 'admin-governance', icon: 'network', permission: ADMIN_MODULE_PERMISSION['admin-governance'] },
            { label: '审计记录', route: 'admin-audit', icon: 'file', permission: ADMIN_MODULE_PERMISSION['admin-audit'] },
            { label: '权限范围', route: 'admin-access', icon: 'locked', permission: ADMIN_MODULE_PERMISSION['admin-access'] },
        ],
    },
]

const allModules = groups.flatMap((group) => group.items)

const route = useRoute()
const currentName = computed(() => String(route.name ?? ''))
const currentModule = computed(() => allModules.find((item) => item.route === currentName.value))
/** 会话令牌只在内存保存；路由切换时重新读取以反映登录或退出 */
const signedIn = computed(() => {
    void route.fullPath
    return Boolean(session.accessToken)
})
/** 已登录但缺少对应权限的管理模块不进入导航；访客保留全部入口，点击后走登录门禁。 */
const visibleGroups = computed(() => {
    void route.fullPath
    const signed = signedIn.value
    return groups
        .map((group) => ({
            ...group,
            items: group.items.filter((item) => !item.permission || !signed || hasPermission(item.permission)),
        }))
        .filter((group) => group.items.length > 0)
})
const loginTarget = computed(() => (signedIn.value
    ? { name: 'login' }
    : { name: 'login', query: { redirect: route.fullPath } }))

function isActive(item: WorkModule): boolean {
    return item.route === currentName.value
}

/** 窄屏模块导航为单行横向滚动：切换模块后把当前项滚到轨道中部。 */
const navEl = ref<HTMLElement | null>(null)
async function revealActiveModule(): Promise<void> {
    await nextTick()
    const nav = navEl.value
    if (!nav || nav.scrollWidth <= nav.clientWidth + 1) return
    const active = nav.querySelector<HTMLElement>('.wb-nav-item.is-active')
    if (!active) return
    const left = active.offsetLeft - (nav.clientWidth - active.offsetWidth) / 2
    const reduced = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches
    nav.scrollTo({ left: Math.max(0, left), behavior: reduced ? 'auto' : 'smooth' })
}
watch(() => route.name, revealActiveModule)
onMounted(revealActiveModule)
</script>

<template>
    <div class="shell wb-shell">
        <div class="wrap wb-top">
            <Breadcrumb />
            <ul class="wb-chips" aria-label="工作台状态">
                <li v-if="currentModule" class="wb-chip">
                    <Icon :name="currentModule.icon" :size="15" aria-hidden="true" />
                    {{ currentModule.label }}
                </li>
                <li class="wb-chip" :class="signedIn ? 'is-online' : 'is-guest'">
                    <span class="wb-lamp" :class="signedIn ? 'is-success' : 'is-idle'" aria-hidden="true" />
                    {{ signedIn ? '已登录' : '未登录' }}
                </li>
            </ul>
        </div>

        <div class="wrap wb-layout">
            <aside class="wb-side">
                <div class="wb-side-head">
                    <span class="wb-side-glyph" aria-hidden="true"><Icon name="grid" :size="20" /></span>
                    <div>
                        <p class="wb-side-kicker mono">WORKBENCH</p>
                        <p class="wb-side-title">工作台</p>
                    </div>
                </div>

                <nav ref="navEl" class="subnav wb-nav" aria-label="工作台模块">
                    <div v-for="group in visibleGroups" :key="group.key" class="wb-nav-group">
                        <p class="wb-nav-group-title">{{ group.title }}</p>
                        <RouterLink
                            v-for="item in group.items"
                            :key="item.route"
                            class="wb-nav-item"
                            :class="{ 'is-active': isActive(item) }"
                            :to="{ name: item.route }"
                            :aria-current="isActive(item) ? 'page' : undefined"
                        >
                            <span class="wb-nav-icon" aria-hidden="true"><Icon :name="item.icon" :size="18" /></span>
                            <span class="wb-nav-label">{{ item.label }}</span>
                            <Icon class="wb-nav-arrow" name="forward" :size="14" aria-hidden="true" />
                        </RouterLink>
                    </div>
                </nav>

                <div class="wb-side-foot">
                    <p class="wb-side-note">
                        <Icon name="locked" :size="15" aria-hidden="true" />
                        <span>操作权限以当前账号为准</span>
                    </p>
                    <RouterLink class="wb-side-link" :to="loginTarget">
                        <Icon name="id-card" :size="16" aria-hidden="true" />
                        <span>{{ signedIn ? '账号登录 / 退出' : '账号登录' }}</span>
                        <Icon name="forward" :size="14" aria-hidden="true" />
                    </RouterLink>
                </div>
            </aside>

            <div class="wb-main">
                <div v-if="!signedIn" class="wb-guest" role="note">
                    <span class="wb-guest-glyph" aria-hidden="true"><Icon name="locked" :size="18" /></span>
                    <p class="wb-guest-text">访客模式 · 登录后查看工作台数据并执行操作</p>
                    <div class="wb-guest-actions">
                        <RouterLink class="wb-guest-link is-primary" :to="loginTarget">
                            <Icon name="id-card" :size="16" aria-hidden="true" />
                            <span>账号登录</span>
                        </RouterLink>
                        <RouterLink class="wb-guest-link" :to="{ name: 'scholars' }">
                            <Icon name="claim" :size="16" aria-hidden="true" />
                            <span>学者认领</span>
                        </RouterLink>
                    </div>
                </div>
                <RouterView />
            </div>
        </div>
    </div>
</template>