<script setup lang="ts">
const props = defineProps<{
    label: string
    values: readonly string[]
    options: readonly { value: string; label: string; count?: number }[]
}>()
const emit = defineEmits<{ change: [values: string[]] }>()
function toggle(value: string) {
    emit('change', props.values.includes(value) ? props.values.filter((item) => item !== value) : [...props.values, value])
}
</script>
<template>
    <fieldset v-if="options.length" class="archive-facets">
        <legend>{{ label }}</legend>
        <label v-for="item in options" :key="item.value">
            <input type="checkbox" :checked="values.includes(item.value)" @change="toggle(item.value)" />
            <span>{{ item.label }}</span>
            <span v-if="item.count !== undefined" class="mono">{{ item.count }}</span>
        </label>
    </fieldset>
</template>
