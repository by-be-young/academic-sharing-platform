<script setup lang="ts">
import { useRoute } from 'vue-router'

import ActionButton from '@/components/ActionButton.vue'

const route = useRoute()
</script>

<template>
    <section class="section placeholder">
        <div class="wrap">
            <div class="sec-head">
                <span class="sec-no num">--</span>
                <span class="sec-divider" aria-hidden="true" />
                <span class="sec-title">页面待实现</span>
                <span class="sec-en">Pending</span>
                <span class="sec-rule" aria-hidden="true" />
            </div>

            <div class="placeholder-body">
                <p class="placeholder-route">
                    当前路由：<code>{{ route.fullPath }}</code>
                </p>
                <p class="placeholder-note">
                    该页面的原型尚未完成，先通过首页进入。页面清单与实现状态见
                    <code>docs/05-构件设计/ui/README.md</code>。
                </p>

                <div class="action-row">
                    <ActionButton to="/" text="返回首页" />
                    <ActionButton to="/search" variant="signal" text="先看检索页" />
                </div>
            </div>
        </div>
    </section>
</template>

<style scoped>
.placeholder {
    min-height: 56vh;
}

.placeholder-body {
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-md);
    background: var(--asp-panel);
    padding: var(--asp-space-4);
    display: flex;
    flex-direction: column;
    gap: 12px;
}

.placeholder-route,
.placeholder-note {
    margin: 0;
    color: var(--asp-ink-muted);
    font-size: 14px;
}

.placeholder-route code,
.placeholder-note code {
    font-family: var(--asp-font-mono);
    color: var(--asp-ink);
    background: var(--asp-sunken);
    border-radius: var(--asp-radius-sm);
    padding: 2px 6px;
}

.placeholder-body .action-row {
    justify-content: flex-end;
    margin-top: 8px;
}
</style>
