<script setup lang="ts">
import { computed } from 'vue'

/**
 * 滑块式切换按钮。
 * 结构：左图标 ｜ 切换文字 ｜ 右图标，白色滑块在轨道内平移。
 * 语义：modelValue = true（选中）时滑块居左，显示 labelChecked；否则居右，显示 labelUnchecked。
 */
const props = withDefaults(
    defineProps<{
        modelValue: boolean
        /** 选中（滑块居左）时显示的文字 */
        labelChecked: string
        /** 未选中（滑块居右）时显示的文字 */
        labelUnchecked: string
        ariaLabel?: string
    }>(),
    { ariaLabel: '' },
)

const emit = defineEmits<{ 'update:modelValue': [value: boolean] }>()

const uid = `asp-switch-${Math.random().toString(36).slice(2, 9)}`

const checked = computed({
    get: () => props.modelValue,
    set: (value: boolean) => emit('update:modelValue', value),
})
</script>

<template>
    <div class="switch">
        <input :id="uid" v-model="checked" type="checkbox" class="switch-input" :aria-label="ariaLabel">
        <label :for="uid" class="switch-label">
            <span class="switch-thumb" aria-hidden="true" />
            <span class="switch-icon switch-icon--a" aria-hidden="true">
                <slot name="icon-checked" />
            </span>
            <span class="switch-text">
                <span class="txt-checked">{{ labelChecked }}</span>
                <span class="txt-unchecked">{{ labelUnchecked }}</span>
            </span>
            <span class="switch-icon switch-icon--b" aria-hidden="true">
                <slot name="icon-unchecked" />
            </span>
        </label>
    </div>
</template>
