<script setup lang="ts">
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import PlotFrame from './PlotFrame.vue'
import TerrainScene from './TerrainScene.vue'

/** 首屏学科地形直接消费线上学科分面按成果数排序后的前三个学科，不再读取静态演示字段。 */
interface TerrainField {
    code: string
    name: string
    count?: number
}

const props = withDefaults(defineProps<{
    fields: TerrainField[]
    state?: 'loading' | 'ready' | 'error'
}>(), { state: 'loading' })

const labels = computed(() => props.fields.map((field) => field.name))
const pendingTitle = computed(() => (props.state === 'error' ? '学科地形暂时读取失败' : '正在读取线上学科…'))
const pendingHint = computed(() => (
    props.state === 'error' ? '可前往成果检索查看全部学科' : '按成果数加载前 3 个学科'
))
</script>
<template>
    <PlotFrame v-if="fields.length" title="学科地形" :labels="labels" class="terrain">
        <template #default="{ index, select }">
            <TerrainScene :scene="index" />
            <div class="site-ruler" role="group" aria-label="切换学科模型">
                <button
                    v-for="(field, i) in fields"
                    :key="field.code"
                    type="button"
                    :aria-label="`切换到 ${field.name}，${field.code}`"
                    :aria-pressed="i === index"
                    :title="`${field.name} · ${field.code}`"
                    @click="select(i)"
                >
                    <span class="site-ruler-name">{{ field.name }}</span>
                    <span class="site-ruler-code mono">{{ field.code }}</span>
                </button>
            </div>
        </template>
        <template #action>
            <RouterLink class="atlas-link" to="/search">检索全部成果 ↗</RouterLink>
        </template>
    </PlotFrame>
    <figure
        v-else
        class="plot terrain terrain--pending"
        :aria-busy="state === 'loading' ? 'true' : undefined"
        :aria-label="state === 'error' ? '学科地形读取失败' : '学科地形读取中'"
    >
        <div class="plot-surface">
            <div class="model-stage terrain-pending-stage">
                <div class="terrain-pending-copy" role="status">
                    <span class="mono">{{ state === 'error' ? 'FIELDS UNAVAILABLE' : 'FIELDS LOADING' }}</span>
                    <strong>{{ pendingTitle }}</strong>
                    <small>{{ pendingHint }}</small>
                </div>
            </div>
            <div class="site-ruler terrain-pending-ruler" aria-hidden="true">
                <span></span>
                <span></span>
                <span></span>
            </div>
        </div>
        <figcaption class="terrain-pending-caption">
            <span class="mono">— / —</span>
            <span>{{ state === 'error' ? '暂无可展示学科' : '读取线上学科分面' }}</span>
        </figcaption>
        <RouterLink class="atlas-link" to="/search">检索全部成果 ↗</RouterLink>
    </figure>
</template>