<script setup lang="ts">
import { RouterLink } from 'vue-router'
import { fields } from '@/data/demo'
import PlotFrame from './PlotFrame.vue'
import TerrainScene from './TerrainScene.vue'

const labels = fields.map(field => field.name)
</script>
<template>
    <PlotFrame title="学科地形" :labels="labels" class="terrain">
        <template #default="{ index, select }">
            <TerrainScene :scene="index" />
            <div class="site-ruler" role="group" aria-label="切换学科模型">
                <button v-for="(field, i) in fields" :key="field.code" type="button"
                    :aria-label="'切换到' + field.name" :aria-pressed="i === index" @click="select(i)">
                    {{ field.code }}
                </button>
            </div>
        </template>
        <template #action="{ index }">
            <RouterLink class="atlas-link" :to="{ path: '/search', query: { field: fields[index]?.code } }">查看该学科成果 ↗</RouterLink>
        </template>
    </PlotFrame>
</template>
