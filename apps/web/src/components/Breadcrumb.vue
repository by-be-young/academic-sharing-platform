<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink, useRoute, useRouter, type RouteLocationRaw } from 'vue-router'

import Icon from './Icon.vue'
import type { IconName } from './icons'

/**
 * 图形面包屑：由路由匹配链生成，图标 + 短词 + 等宽编号。
 * 上一级可点击回退，当前页不可点击并标记 aria-current。
 * 详情页的编号段在有门户等上级时同样可点击。
 */
interface Crumb {
    label: string
    to?: RouteLocationRaw
    icon?: IconName
    mono?: boolean
    current?: boolean
}

const route = useRoute()
const router = useRouter()

const crumbs = computed<Crumb[]>(() => {
    const matched = route.matched
    const leafIndex = matched.length - 1
    const list: Crumb[] = []
    matched.forEach((record, index) => {
        const meta = record.meta
        if (!meta.crumb) return
        const icon = meta.icon as IconName | undefined
        if (index !== leafIndex) {
            list.push({ label: meta.crumb, to: record.path, icon })
            return
        }
        const id = typeof route.params.id === 'string' ? route.params.id : ''
        if (meta.crumbList) {
            // 列表上级使用列表路由自己的名称与图标，避免与当前页同名
            const listMeta = router.getRoutes().find((item) => item.name === meta.crumbList)?.meta ?? {}
            list.push({
                label: listMeta.crumb ?? meta.crumb,
                to: { name: meta.crumbList },
                icon: (listMeta.icon as IconName | undefined) ?? icon,
            })
        }
        if (id) {
            if (meta.crumbParamTo) {
                list.push({ label: id, to: { name: meta.crumbParamTo, params: { id } }, mono: true })
                list.push({ label: meta.crumb, current: true })
            } else {
                list.push({ label: id, mono: true, current: true })
            }
            return
        }
        list.push({ label: meta.crumb, icon, current: true })
    })
    return list
})
</script>

<template>
    <nav v-if="crumbs.length > 1" class="breadcrumb" aria-label="面包屑">
        <ol class="breadcrumb-list">
            <li v-for="(item, index) in crumbs" :key="`${index}-${item.label}`" class="breadcrumb-item">
                <RouterLink v-if="item.to && !item.current" class="breadcrumb-link" :to="item.to">
                    <Icon v-if="item.icon" :name="item.icon" :size="16" />
                    <span>{{ item.label }}</span>
                </RouterLink>
                <span v-else class="breadcrumb-current" :class="{ mono: item.mono }" :aria-current="item.current ? 'page' : undefined">
                    <Icon v-if="item.icon" :name="item.icon" :size="16" />
                    <span>{{ item.label }}</span>
                </span>
                <span v-if="index < crumbs.length - 1" class="breadcrumb-sep" aria-hidden="true">/</span>
            </li>
        </ol>
    </nav>
</template>

<style scoped>
.breadcrumb {
    min-width: 0;
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.breadcrumb-list {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: var(--asp-space-1);
    margin: 0;
    padding: 0;
    list-style: none;
}

.breadcrumb-item {
    display: inline-flex;
    align-items: center;
    gap: var(--asp-space-1);
    min-width: 0;
}

.breadcrumb-link,
.breadcrumb-current {
    display: inline-flex;
    align-items: center;
    gap: var(--asp-label-gap);
    min-width: 0;
}

.breadcrumb-link:hover {
    color: var(--asp-ink);
}

.breadcrumb-current {
    color: var(--asp-ink);
    font-weight: 650;
}

.breadcrumb-sep {
    color: var(--asp-line-strong);
}
</style>
