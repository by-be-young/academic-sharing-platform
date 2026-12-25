<script setup lang="ts">
import { authorNames, fieldName, typeName, scholars, type OutputRecord } from '@/data/demo'
/** 成果列表只展示静态样例，样例编号没有线上详情。 */
defineProps<{ items: OutputRecord[]; compact?: boolean }>()
</script>
<template>
    <div class="output-list" :class="{ 'is-compact': compact }">
        <article v-for="(item, index) in items" :key="item.id" class="output-row">
            <span class="output-number mono" aria-hidden="true">{{
                String(index + 1).padStart(2, '0')
            }}</span>
            <div class="output-content">
                <div class="record-meta">
                    <span class="tag">{{ typeName(item.type) }}</span
                    ><span>{{ item.year }}</span
                    ><span>{{ fieldName(item.field) }}</span>
                </div>
                <h3>{{ item.title }}</h3>
                <p class="output-english">{{ item.englishTitle }}</p>
                <p class="output-authors">
                    {{ authorNames(item.authors)
                    }}<span
                        v-if="item.authors.some((id) => !scholars.find((s) => s.id === id)?.claimed)"
                        class="muted"
                    >
                        · 含未认领学者</span
                    >
                </p>
                <div v-if="!compact" class="record-keywords">
                    <span v-for="word in item.keywords" :key="word">{{ word }}</span>
                </div>
            </div>
            <div class="output-end">
                <span class="mono">{{ item.type === 'paper' ? item.citations : '—' }}</span
                ><small>{{ item.type === 'paper' ? '示例引用' : '档案记录' }}</small>
            </div>
        </article>
    </div>
</template>
