<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import { RouterLink } from 'vue-router'
import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'

/**
 * 工作台访问门禁：纸墨底、信号黄核心图标与同心轨道图形。
 * 访客进入鉴权模块或未选定门户时给出明确说明与主次入口，不展示无效表单与红色错误块。
 */
withDefaults(
    defineProps<{
        icon?: IconName
        kicker?: string
        title: string
        message: string
        primaryLabel: string
        primaryTo: RouteLocationRaw
        primaryIcon?: IconName
        secondaryLabel?: string
        secondaryTo?: RouteLocationRaw
        tone?: 'guest' | 'guide'
    }>(),
    {
        icon: 'locked',
        kicker: 'ACCESS GATE / 访问入口',
        primaryIcon: 'id-card',
        secondaryLabel: undefined,
        secondaryTo: undefined,
        tone: 'guest',
    },
)
</script>

<template>
    <section class="wb-gate" :class="`is-${tone}`" :aria-label="title">
        <div class="wb-gate-art" aria-hidden="true">
            <svg class="wb-gate-orbit" viewBox="0 0 180 180" focusable="false">
                <circle cx="90" cy="90" r="78" class="wb-gate-ring is-dashed" />
                <circle cx="90" cy="90" r="58" class="wb-gate-ring" />
                <path d="M90 4v20M90 156v20M4 90h20M156 90h20" class="wb-gate-tick" />
                <path d="M90 34v10M90 136v10M34 90h10M136 90h10" class="wb-gate-tick is-fine" />
                <circle cx="90" cy="10" r="4.5" class="wb-gate-node is-signal" />
                <circle cx="152" cy="128" r="3.6" class="wb-gate-node" />
                <circle cx="28" cy="126" r="3" class="wb-gate-node" />
            </svg>
            <span class="wb-gate-core"><Icon :name="icon" :size="34" /></span>
        </div>
        <div class="wb-gate-body">
            <p class="wb-gate-kicker mono">{{ kicker }}</p>
            <h2 class="wb-gate-title">{{ title }}</h2>
            <p class="wb-gate-text">{{ message }}</p>
            <div class="wb-gate-actions">
                <RouterLink class="wb-gate-btn is-primary" :to="primaryTo">
                    <Icon :name="primaryIcon" :size="16" aria-hidden="true" />
                    <span>{{ primaryLabel }}</span>
                    <Icon class="wb-gate-btn-arrow" name="forward" :size="14" aria-hidden="true" />
                </RouterLink>
                <RouterLink
                    v-if="secondaryLabel && secondaryTo"
                    class="wb-gate-btn"
                    :to="secondaryTo"
                >
                    <Icon name="archive" :size="16" aria-hidden="true" />
                    <span>{{ secondaryLabel }}</span>
                </RouterLink>
            </div>
        </div>
    </section>
</template>