<script setup lang="ts">
import type { RouteLocationRaw } from 'vue-router'
import { RouterLink } from 'vue-router'
import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'

/**
 * 工作台空态：图标、标题、一句说明与可选下一步入口。
 * 空结果不再只留一行“暂无…”，而是说明这里会出现什么以及接下来可以做什么。
 */
const props = withDefaults(
    defineProps<{
        title: string
        description?: string
        icon?: IconName
        actionLabel?: string
        actionTo?: RouteLocationRaw
        actionIcon?: IconName
        tone?: 'neutral' | 'guide'
    }>(),
    {
        description: undefined,
        icon: 'empty',
        actionLabel: undefined,
        actionTo: undefined,
        actionIcon: 'forward',
        tone: 'neutral',
    },
)

const emit = defineEmits<{ action: [] }>()
</script>

<template>
    <div class="wb-empty-card" :class="`is-${props.tone}`" role="note">
        <span class="wb-empty-glyph" aria-hidden="true"><Icon :name="icon" :size="22" /></span>
        <div class="wb-empty-copy">
            <strong>{{ title }}</strong>
            <p v-if="description">{{ description }}</p>
            <div v-if="actionLabel" class="wb-empty-action">
                <RouterLink v-if="actionTo" class="wb-empty-btn" :to="actionTo">
                    <span>{{ actionLabel }}</span>
                    <Icon :name="actionIcon" :size="14" aria-hidden="true" />
                </RouterLink>
                <button v-else type="button" class="wb-empty-btn" @click="emit('action')">
                    <span>{{ actionLabel }}</span>
                    <Icon :name="actionIcon" :size="14" aria-hidden="true" />
                </button>
            </div>
        </div>
        <slot />
    </div>
</template>