<script setup lang="ts">
/**
 * 缺失与未接入页：用大号档案编号图形与三枚图形入口替代段落说明。
 * 不改变路由缺失反馈，也不伪造任何业务内容。
 */
import { computed } from 'vue'
import { RouterLink, useRoute } from 'vue-router'

import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'

const route = useRoute()
const isMissing = computed(() => route.name === 'not-found')
const heading = computed(() => (isMissing.value ? '未找到这个页面' : String(route.meta.title ?? '模块尚未接入')))
const code = computed(() => (isMissing.value ? '404' : '···'))

const DESTINATIONS: ReadonlyArray<{ to: string; icon: IconName; label: string; en: string }> = [
    { to: '/', icon: 'home', label: '总览', en: 'HOME' },
    { to: '/archive/outputs?type=paper', icon: 'search', label: '成果检索', en: 'OUTPUTS' },
    { to: '/archive/scholars', icon: 'user', label: '学者目录', en: 'SCHOLARS' },
]
</script>

<template>
    <div class="lost wrap">
        <div class="lost-grid">
            <div class="lost-figure" aria-hidden="true">
                <svg viewBox="0 0 520 420" fill="none" focusable="false">
                    <defs>
                        <pattern id="lost-dots" width="12" height="12" patternUnits="userSpaceOnUse">
                            <circle cx="1.5" cy="1.5" r="1.2" fill="currentColor" opacity="0.22" />
                        </pattern>
                    </defs>
                    <rect x="24" y="24" width="472" height="372" fill="url(#lost-dots)" />
                    <circle cx="260" cy="210" r="172" stroke="currentColor" stroke-opacity="0.18" />
                    <circle cx="260" cy="210" r="126" stroke="currentColor" stroke-opacity="0.26" stroke-dasharray="3 8" />
                    <circle cx="260" cy="210" r="84" stroke="currentColor" stroke-opacity="0.5" />
                    <path d="M260 18v52M260 350v52M68 210h52M400 210h52" stroke="currentColor" stroke-opacity="0.55" stroke-width="1.5" />
                    <path d="M88 84h48M88 84v48M432 84h-48M432 84v48M88 336h48M88 336v-48M432 336h-48M432 336v-48" stroke="currentColor" stroke-opacity="0.4" stroke-width="1.5" />
                    <path d="M104 300 168 242 222 266 292 188 366 226 424 150" stroke="currentColor" stroke-opacity="0.32" stroke-width="1.5" />
                    <circle cx="104" cy="300" r="5" class="lost-node" />
                    <circle cx="222" cy="266" r="5" class="lost-node" />
                    <circle cx="366" cy="226" r="5" class="lost-node" />
                    <circle cx="424" cy="150" r="8" class="lost-node is-signal" />
                    <text x="260" y="256" text-anchor="middle" class="lost-code">{{ code }}</text>
                </svg>
                <span class="lost-stamp mono">{{ isMissing ? 'PAGE NOT FOUND' : 'PLANNED MODULE' }}</span>
            </div>

            <div class="lost-copy">
                <span class="eyebrow"><span class="lost-slashes" aria-hidden="true">///</span> {{ isMissing ? 'ARCHIVE / LOST ROUTE' : 'ARCHIVE / PLANNED' }}</span>
                <h1>{{ heading }}</h1>
                <p class="lost-lead">
                    {{ isMissing ? '这条地址不在档案中。' : '此模块尚未接入，可先浏览已开放的能力。' }}
                </p>

                <nav class="lost-links" aria-label="可前往的页面">
                    <RouterLink v-for="item in DESTINATIONS" :key="item.to" :to="item.to" class="lost-link">
                        <span class="lost-link-icon" aria-hidden="true"><Icon :name="item.icon" :size="24" /></span>
                        <span class="lost-link-text">
                            <span class="mono">{{ item.en }}</span>
                            <strong>{{ item.label }}</strong>
                        </span>
                        <Icon name="forward" :size="20" />
                    </RouterLink>
                </nav>
            </div>
        </div>
    </div>
</template>

<style scoped>
.lost {
    padding-top: clamp(var(--asp-space-3), 3vw, var(--asp-space-5));
    padding-bottom: var(--asp-space-6);
    min-height: 620px;
}

.lost-grid {
    display: grid;
    grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
    align-items: center;
    gap: clamp(var(--asp-space-3), 5vw, 72px);
    padding-block: clamp(var(--asp-space-3), 4vw, var(--asp-space-5));
    border-top: 1px solid var(--asp-line-strong);
    animation: lost-rise var(--asp-dur-slow) var(--asp-ease) both;
}

.lost-figure {
    position: relative;
    display: grid;
    place-items: center;
    color: var(--asp-ink);
}

.lost-figure svg {
    display: block;
    width: 100%;
    height: auto;
    max-width: 560px;
}

.lost-code {
    font-family: var(--asp-font-sans);
    font-size: 148px;
    font-weight: 900;
    letter-spacing: -0.04em;
    fill: var(--asp-ink);
    fill-opacity: 0.08;
    stroke: var(--asp-ink);
    stroke-width: 1;
}

.lost-node {
    fill: var(--asp-paper);
    stroke: var(--asp-ink);
    stroke-width: 1.5;
}

.lost-node.is-signal {
    fill: var(--asp-signal);
    stroke: var(--asp-ink);
}

.lost-stamp {
    position: absolute;
    right: 6%;
    bottom: 10%;
    padding: 4px 10px;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    font-size: var(--asp-fs-nano);
    font-weight: 700;
    letter-spacing: var(--asp-tracking-latin);
    clip-path: polygon(0 0, 100% 0, 100% calc(100% - 6px), calc(100% - 6px) 100%, 0 100%);
}

.lost-copy .eyebrow {
    color: var(--asp-coast);
}

.lost-slashes {
    color: var(--asp-signal);
    letter-spacing: -0.08em;
    font-weight: 900;
}

.lost-copy h1 {
    margin: 10px 0 8px;
    font-size: clamp(32px, 4.2vw, 56px);
    line-height: 1.15;
}

.lost-lead {
    margin: 0 0 var(--asp-space-3);
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-body);
}

.lost-links {
    display: grid;
    gap: 8px;
    max-width: 460px;
}

.lost-link {
    display: grid;
    grid-template-columns: auto minmax(0, 1fr) auto;
    align-items: center;
    gap: 12px;
    padding: 12px 14px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-md);
    transition: border-color var(--asp-dur-fast) var(--asp-ease), transform var(--asp-dur-fast) var(--asp-ease), background-color var(--asp-dur-fast) var(--asp-ease);
}

.lost-link:hover,
.lost-link:focus-visible {
    border-color: var(--asp-line-strong);
    background: var(--asp-ink);
    color: var(--asp-panel);
    transform: translateX(4px);
}

.lost-link-icon {
    display: grid;
    place-items: center;
    width: 42px;
    height: 42px;
    background: var(--asp-sunken);
    color: var(--asp-ink);
    border-radius: var(--asp-radius-sm);
}

.lost-link:hover .lost-link-icon,
.lost-link:focus-visible .lost-link-icon {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
}

.lost-link-text {
    display: grid;
    gap: 0;
}

.lost-link-text .mono {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.lost-link:hover .lost-link-text .mono,
.lost-link:focus-visible .lost-link-text .mono {
    color: inherit;
    opacity: 0.62;
}

.lost-link-text strong {
    font-size: var(--asp-fs-body);
}

@keyframes lost-rise {
    from { opacity: 0; transform: translateY(8px); }
    to { opacity: 1; transform: translateY(0); }
}

@media (prefers-reduced-motion: reduce) {
    .lost-grid {
        animation: none;
    }
}

@media (max-width: 900px) {
    .lost-grid {
        grid-template-columns: minmax(0, 1fr);
        gap: var(--asp-space-3);
    }
    .lost-figure svg {
        max-width: 420px;
    }
    .lost-copy {
        max-width: 560px;
    }
}

@media (max-width: 520px) {
    .lost-code {
        font-size: 128px;
    }
    .lost-stamp {
        right: 2%;
        bottom: 2%;
    }
}
</style>