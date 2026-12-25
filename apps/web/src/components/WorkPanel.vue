<script setup lang="ts">
import PageHeading from './PageHeading.vue'
import AdminNav from './AdminNav.vue'
import ActionButton from './ActionButton.vue'

/** 工作台统一反馈、分页和忙碌状态，写入期间锁定表单。 */
defineProps<{title:string; admin?:boolean; message:string; failed:boolean; busy:boolean; page?:number; total?:number}>()
defineEmits<{load:[page:number]}>()
</script>
<template>
    <div class="workspace wrap work-panel">
        <PageHeading :title="title" :code="admin ? 'ADMIN' : 'CLAIM'" en="SCHOLARIS" />
        <AdminNav v-if="admin" />
        <p v-if="message" :role="failed ? 'alert' : 'status'">{{ message }}</p>
        <fieldset :disabled="busy" :aria-busy="busy">
            <slot />
            <footer v-if="page" class="work-pager">
                <span>第 {{ page }} 页 · 共 {{ total }} 条</span>
                <ActionButton text="刷新" @click="$emit('load',page)" />
                <ActionButton text="上一页" :disabled="page===1" @click="$emit('load',page-1)" />
                <ActionButton text="下一页" :disabled="page*20 >= (total ?? 0)" @click="$emit('load',page+1)" />
            </footer>
        </fieldset>
        <p v-if="busy" role="status">正在处理…</p>
    </div>
</template>
<style>
.work-panel fieldset { border:0; padding:0; margin:0; min-width:0 }
.work-panel :is(form,article,footer,fieldset>section) { background:var(--asp-panel); border:1px solid var(--asp-line); border-radius:var(--asp-radius-md); margin-block:var(--asp-space-2); padding:var(--asp-space-3); display:flex; gap:var(--asp-space-2); flex-wrap:wrap; align-items:center; overflow-wrap:anywhere }
.work-panel :is(h2,h3,article>p,pre) { flex-basis:100%; margin:0 }
.work-panel fieldset label:not(.checkbox-row):not(.file-picker):not(.sr-only) {
    display: grid;
    gap: var(--asp-space-1);
    margin: 0;
    min-width: 0;
    max-width: 100%;
    font-size: var(--asp-fs-nav);
}
.work-panel form { align-items: end; }
.work-panel .btn--action {
    min-width: 0;
    max-width: 100%;
    min-height: 44px;
    padding-inline: var(--asp-space-2);
    white-space: normal;
    font-size: var(--asp-fs-nav);
}
.work-panel :is(.action-rail, .action-icon) { display: none; }
.work-panel .work-pager {
    padding-block: var(--asp-space-2);
    gap: var(--asp-space-1);
    font-size: var(--asp-fs-nav);
}
.work-pager > span { margin-right: auto; }
.work-panel :is(input:not([type=checkbox]),select,textarea) { border-radius:var(--asp-radius-input); padding:.75rem; border:1px solid var(--asp-line); color:var(--asp-ink); background:var(--asp-paper); max-width:100%; min-width:0 }
.work-panel pre { white-space:pre-wrap; word-break:break-word; padding:1rem; background:var(--asp-sunken) }
@media (max-width: 600px) {
    .work-panel :is(form,article,footer,fieldset>section) { padding:var(--asp-space-2); gap:var(--asp-space-1) }
    .work-panel form label { width: 100%; }
    .work-panel fieldset > section > .btn { flex: 1 1 40%; }
    .work-panel .work-pager { display: grid; grid-template-columns: 1fr 1fr; }
}
</style>
