<script setup lang="ts">
/**
 * 能力目录：用一张能力图与按权限展示的图形卡替代长段文字说明。
 * 每个入口只保留名称、图标、范围芯片与直达链接，不发起业务请求。
 */
import { computed } from 'vue'
import { hasPermission } from '@/api/permissions'
import { RouterLink } from 'vue-router'

import Icon from '@/components/Icon.vue'
import type { IconName } from '@/components/icons'

type Capability = {
    no: string
    en: string
    name: string
    icon: IconName
    scope: string[]
    to: string
    action: string
    variant: 'feature' | 'scholar' | 'claim' | 'collect' | 'stats'
}

const catalog: Capability[] = [
    {
        no: '01',
        en: 'OUTPUT SEARCH',
        name: '成果检索',
        icon: 'search',
        scope: ['关键词', '类型 · 学科', '年份', '分页'],
        to: '/archive/outputs?type=paper',
        action: '检索论文样例',
        variant: 'feature',
    },
    {
        no: '02',
        en: 'SCHOLAR PROFILE',
        name: '学者门户与成果',
        icon: 'user',
        scope: ['公开档案', '成果关系', '来源追溯', '可见范围'],
        to: '/archive/scholars',
        action: '打开学者目录',
        variant: 'scholar',
    },
    {
        no: '03',
        en: 'CLAIM REVIEW',
        name: '认领申请与审核',
        icon: 'claim',
        scope: ['申请追踪', '证明材料', '人工决定', '申诉'],
        to: '/workbench/claims',
        action: '进入申请反馈',
        variant: 'claim',
    },
    {
        no: '04',
        en: 'COLLECTION',
        name: '异步采集任务',
        icon: 'database',
        scope: ['提交', '进度', '停止', '失败重开'],
        to: '/workbench/admin/collection',
        action: '查看采集任务',
        variant: 'collect',
    },
    {
        no: '05',
        en: 'STATISTICS',
        name: '统计快照',
        icon: 'stats',
        scope: ['口径版本', '更新时间', '刷新状态', '预测'],
        to: '/stats/overview',
        action: '查看统计总览',
        variant: 'stats',
    },
]

const entries = computed(() => catalog.filter(entry =>
    entry.variant !== 'collect' || hasPermission('collection:manage'),
))

const NOTICES: ReadonlyArray<{ icon: IconName; label: string }> = [
    { icon: 'source', label: '统一网关' },
    { icon: 'locked', label: '权限校验' },
    { icon: 'database', label: '服务返回' },
]
</script>

<template>
    <div class="cap wrap">
        <header class="cap-hero">
            <div class="cap-hero-main">
                <span class="eyebrow"><span class="cap-slashes" aria-hidden="true">///</span> CAPABILITY CATALOG / 0{{ entries.length }}</span>
                <h1>连接平台能力</h1>
                <p class="cap-lead">按当前访问权限展示可用入口。</p>
            </div>
            <div class="cap-dial" aria-hidden="true">
                <svg viewBox="0 0 240 100" fill="none">
                    <circle cx="190" cy="52" r="34" />
                    <circle cx="190" cy="52" r="22" stroke-dasharray="2 5" />
                    <path d="M190 8v12M190 84v10M144 52h12M224 52h14" />
                    <path d="M18 76 78 58 128 68 168 44 190 52" stroke-width="2" />
                    <circle cx="18" cy="76" r="4" class="cap-dial-node" />
                    <circle cx="78" cy="58" r="4" />
                    <circle cx="128" cy="68" r="4" />
                    <circle cx="168" cy="44" r="4" />
                    <circle cx="190" cy="52" r="5" class="cap-dial-node is-signal" />
                </svg>
                <span class="cap-dial-label mono">0{{ entries.length }} DOMAINS / 01 GATEWAY</span>
            </div>
        </header>

        <ul class="cap-notices" aria-label="访问约定">
            <li v-for="notice in NOTICES" :key="notice.label">
                <Icon :name="notice.icon" :size="16" />
                <span>{{ notice.label }}</span>
            </li>
        </ul>

        <section class="cap-grid" aria-label="能力入口">
            <RouterLink
                v-for="(entry, index) in entries"
                :key="entry.no"
                :to="entry.to"
                class="cap-card"
                :class="`is-${entry.variant}`"
            >
                <span class="cap-card-top">
                    <span class="cap-no mono">0{{ index + 1 }}</span>
                    <span class="cap-en mono">{{ entry.en }}</span>
                    <span class="cap-icon" aria-hidden="true"><Icon :name="entry.icon" :size="24" /></span>
                </span>

                <span class="cap-card-body">
                    <span class="cap-card-title">
                        <h2>{{ entry.name }}</h2>
                        <Icon class="cap-card-arrow" name="forward" :size="20" />
                    </span>
                    <span class="cap-chips">
                        <span v-for="item in entry.scope" :key="item" class="cap-chip">{{ item }}</span>
                    </span>
                </span>

                <span class="cap-action">
                    <span>{{ entry.action }}</span>
                </span>

                <span class="cap-art" aria-hidden="true">
                    <template v-if="entry.variant === 'feature'">
                        <span class="cap-lens"><Icon name="search" :size="48" /></span>
                        <span class="cap-lens-ring is-outer" />
                        <span class="cap-lens-ring is-inner" />
                        <span class="cap-bars"><i /><i /><i /><i /><i /></span>
                    </template>
                    <template v-else-if="entry.variant === 'scholar'">
                        <span class="cap-people">
                            <span class="cap-person">林</span>
                            <span class="cap-person">陈</span>
                            <span class="cap-person">周</span>
                        </span>
                        <span class="cap-org"><Icon name="building" :size="24" /></span>
                        <span class="cap-person-line" />
                    </template>
                    <template v-else-if="entry.variant === 'claim'">
                        <span class="cap-claim-dot is-done"><Icon name="check" :size="16" /></span>
                        <span class="cap-claim-line" />
                        <span class="cap-claim-dot is-done"><Icon name="file" :size="16" /></span>
                        <span class="cap-claim-line" />
                        <span class="cap-claim-dot"><Icon name="claim" :size="16" /></span>
                    </template>
                    <template v-else-if="entry.variant === 'collect'">
                        <span class="cap-stack"><i /><i /><i /></span>
                        <span class="cap-stack-status"><Icon name="running" :size="20" /><span class="cap-stack-bar"><i /></span></span>
                    </template>
                    <template v-else>
                        <span class="cap-chart">
                            <i style="--h: 36%" /><i style="--h: 58%" /><i style="--h: 46%" /><i style="--h: 82%" /><i style="--h: 68%" />
                        </span>
                        <span class="cap-chart-line" />
                    </template>
                </span>
            </RouterLink>
        </section>

        <footer class="cap-foot">
            <span><Icon name="locked" :size="16" /> 检索与统计由服务返回，认领与工作台需要对应账号权限</span>
            <RouterLink to="/" class="cap-back">返回总览 <Icon name="forward" :size="16" /></RouterLink>
        </footer>
    </div>
</template>

<style scoped>
.cap {
    padding-top: clamp(var(--asp-space-3), 3vw, var(--asp-space-5));
    padding-bottom: var(--asp-space-6);
    min-height: 680px;
    display: grid;
    gap: var(--asp-space-3);
    animation: cap-enter var(--asp-dur-slow) var(--asp-ease) both;
}

.cap-hero {
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--asp-space-4);
    padding-bottom: var(--asp-space-2);
    border-bottom: 1px solid var(--asp-line-strong);
}

.cap-hero-main .eyebrow {
    color: var(--asp-coast);
}

.cap-slashes {
    color: var(--asp-signal);
    letter-spacing: -0.08em;
    font-weight: 900;
}

.cap-hero h1 {
    margin: 8px 0 4px;
    font-size: clamp(32px, 4vw, 54px);
    line-height: 1.15;
}

.cap-lead {
    margin: 0;
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-body);
}

.cap-dial {
    flex-shrink: 0;
    width: min(36vw, 320px);
    display: grid;
    justify-items: end;
    gap: 4px;
}

.cap-dial svg {
    width: 100%;
    height: auto;
    stroke: var(--asp-ink);
    stroke-width: 1.5;
    stroke-linecap: round;
    stroke-linejoin: round;
}

.cap-dial-node {
    fill: var(--asp-paper);
}

.cap-dial-node.is-signal {
    fill: var(--asp-signal);
    stroke: var(--asp-ink);
}

.cap-dial-label {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.cap-notices {
    display: flex;
    flex-wrap: wrap;
    gap: 8px 14px;
    margin: 0;
    padding: 0;
    list-style: none;
}

.cap-notices li {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    padding: 4px 10px 4px 8px;
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
    background: var(--asp-panel);
    font-size: var(--asp-fs-meta);
    color: var(--asp-ink-muted);
}

.cap-notices li :deep(.icon) {
    color: var(--asp-ink);
}

.cap-grid {
    display: grid;
    grid-template-columns: repeat(6, minmax(0, 1fr));
    gap: var(--asp-space-2);
}

.cap-card {
    position: relative;
    display: flex;
    flex-direction: column;
    gap: var(--asp-space-2);
    min-width: 0;
    min-height: 220px;
    padding: var(--asp-space-3);
    overflow: hidden;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-md);
    transition: border-color var(--asp-dur-fast) var(--asp-ease), transform var(--asp-dur-base) var(--asp-ease);
}

.cap-card::before {
    content: '';
    position: absolute;
    inset: 0 0 auto;
    height: 3px;
    background: var(--asp-signal);
    transform: scaleX(0);
    transform-origin: left;
    transition: transform var(--asp-dur-base) var(--asp-ease);
}

.cap-card:hover,
.cap-card:focus-visible {
    border-color: var(--asp-line-strong);
    transform: translateY(-3px);
}

.cap-card:hover::before,
.cap-card:focus-visible::before {
    transform: scaleX(1);
}

.cap-card:focus-visible {
    outline: var(--asp-focus-ring);
    outline-offset: 2px;
}

.cap-card.is-feature,
.cap-card.is-scholar {
    grid-column: span 3;
    min-height: 320px;
}

.cap-card.is-claim,
.cap-card.is-collect,
.cap-card.is-stats {
    grid-column: span 2;
}

.cap-card.is-feature {
    background-color: var(--asp-archive);
    background-image: var(--asp-dots);
    color: var(--asp-archive-ink);
    border-color: var(--asp-archive);
}

.cap-card.is-feature .cap-en,
.cap-card.is-feature .cap-chip,
.cap-card.is-feature .cap-action {
    color: var(--asp-archive-muted);
}

.cap-card.is-feature .cap-chip {
    border-color: var(--asp-archive-line);
}

.cap-card.is-feature .cap-icon {
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    border-color: var(--asp-signal);
}

.cap-card.is-feature .cap-no {
    color: var(--asp-signal);
}

.cap-card.is-feature .cap-card-arrow,
.cap-card.is-feature .cap-action :deep(.icon) {
    color: var(--asp-signal);
}

.cap-card-top {
    position: relative;
    z-index: 1;
    display: flex;
    align-items: center;
    gap: 10px;
}

.cap-no {
    font-size: var(--asp-fs-meta);
    font-weight: 700;
    letter-spacing: 0.08em;
    color: var(--asp-ink);
}

.cap-en {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.cap-icon {
    display: grid;
    place-items: center;
    width: 44px;
    height: 44px;
    margin-left: auto;
    background: var(--asp-panel);
    color: var(--asp-ink);
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-sm);
}

.cap-card-body {
    position: relative;
    z-index: 1;
    display: grid;
    gap: 10px;
    margin-top: auto;
}

.cap-card-title {
    display: flex;
    align-items: center;
    gap: 8px;
}

.cap-card-title h2 {
    margin: 0;
    font-size: clamp(20px, 1.8vw, 26px);
    line-height: 1.3;
}

.cap-card-arrow {
    margin-left: auto;
    flex-shrink: 0;
    transition: transform var(--asp-dur-fast) var(--asp-ease);
}

.cap-card:hover .cap-card-arrow {
    transform: translateX(4px);
}

.cap-chips {
    display: flex;
    flex-wrap: wrap;
    gap: 6px;
}

.cap-chip {
    padding: 2px 8px;
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-pill);
    font-size: var(--asp-fs-meta);
    line-height: 1.6;
    color: var(--asp-ink-muted);
    white-space: nowrap;
}

.cap-action {
    position: relative;
    z-index: 1;
    display: inline-flex;
    align-items: center;
    gap: 6px;
    align-self: flex-start;
    margin-top: auto;
    padding-bottom: 2px;
    border-bottom: 1px solid currentColor;
    font-size: var(--asp-fs-meta);
    font-weight: 600;
    line-height: 1.5;
    color: var(--asp-ink);
    transition: color var(--asp-dur-fast) var(--asp-ease), border-color var(--asp-dur-fast) var(--asp-ease);
}

.cap-art {
    position: absolute;
    z-index: 0;
    pointer-events: none;
}

/* 01 检索：镜头 + 环 + 条带 */
.is-feature .cap-art {
    top: 40px;
    right: 8px;
    width: 200px;
    height: 180px;
    opacity: 0.9;
}

.cap-lens {
    position: absolute;
    top: 24px;
    right: 48px;
    display: grid;
    place-items: center;
    width: 96px;
    height: 96px;
    border-radius: var(--asp-radius-circle);
    background: var(--asp-archive);
    color: var(--asp-signal);
    border: 1.5px solid var(--asp-signal);
}

.cap-lens-ring {
    position: absolute;
    border-radius: var(--asp-radius-circle);
    border: 1px dashed var(--asp-archive-muted);
    opacity: 0.45;
}

.cap-lens-ring.is-inner {
    top: 0;
    right: 24px;
    width: 144px;
    height: 144px;
    animation: cap-turn var(--asp-dur-ambient) linear infinite;
}

.cap-lens-ring.is-outer {
    top: -28px;
    right: -4px;
    width: 200px;
    height: 200px;
    opacity: 0.22;
}

.cap-bars {
    position: absolute;
    left: 4px;
    bottom: 12px;
    display: flex;
    align-items: flex-end;
    gap: 5px;
    height: 50px;
}

.cap-bars i {
    display: block;
    width: 8px;
    background: var(--asp-archive-muted);
    opacity: 0.45;
}

.cap-bars i:nth-child(1) { height: 40%; }
.cap-bars i:nth-child(2) { height: 78%; background: var(--asp-signal); opacity: 1; }
.cap-bars i:nth-child(3) { height: 54%; }
.cap-bars i:nth-child(4) { height: 92%; }
.cap-bars i:nth-child(5) { height: 62%; }

/* 02 学者：重叠缩写圈 + 机构 */
.is-scholar .cap-art {
    top: 26px;
    right: 26px;
    width: 180px;
    height: 120px;
    display: flex;
    align-items: center;
}

.cap-people {
    display: flex;
}

.cap-person {
    display: grid;
    place-items: center;
    width: 54px;
    height: 54px;
    margin-left: -14px;
    border-radius: var(--asp-radius-circle);
    border: 1.5px solid var(--asp-line-strong);
    background: var(--asp-paper);
    font-weight: 700;
    font-size: 18px;
}

.cap-person:first-child {
    margin-left: 0;
    background: var(--asp-ink);
    color: var(--asp-panel);
}

.cap-org {
    display: grid;
    place-items: center;
    width: 48px;
    height: 48px;
    margin-left: 14px;
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-sm);
    color: var(--asp-ink-muted);
    background: var(--asp-panel);
}

.cap-person-line {
    position: absolute;
    left: 0;
    right: 0;
    bottom: 8px;
    height: 1px;
    background: var(--asp-line);
}

/* 03 认领：三步时间轴 */
.is-claim .cap-art {
    top: 28px;
    right: 26px;
    display: flex;
    align-items: center;
}

.cap-claim-dot {
    display: grid;
    place-items: center;
    width: 30px;
    height: 30px;
    border-radius: var(--asp-radius-circle);
    border: 1px solid var(--asp-line);
    background: var(--asp-paper);
    color: var(--asp-ink-muted);
}

.cap-claim-dot.is-done {
    background: var(--asp-ink);
    border-color: var(--asp-ink);
    color: var(--asp-panel);
}

.cap-claim-line {
    width: 18px;
    height: 1px;
    background: var(--asp-line-strong);
}

/* 04 采集：三层堆栈 + 运行条 */
.is-collect .cap-art {
    top: 30px;
    right: 28px;
    display: flex;
    align-items: center;
    gap: 12px;
}

.cap-stack {
    display: grid;
    gap: 4px;
    width: 46px;
}

.cap-stack i {
    display: block;
    height: 8px;
    border: 1px solid var(--asp-line-strong);
    border-radius: 50%;
    background: var(--asp-paper);
}

.cap-stack i:nth-child(2) { background: var(--asp-signal); }

.cap-stack-status {
    display: flex;
    align-items: center;
    gap: 6px;
    color: var(--asp-ink);
}

.cap-stack-status :deep(.icon) {
    animation: cap-pulse 1.2s ease-in-out infinite;
}

.cap-stack-bar {
    display: block;
    width: 44px;
    height: 6px;
    background: var(--asp-sunken);
    overflow: hidden;
}

.cap-stack-bar i {
    display: block;
    width: 62%;
    height: 100%;
    background: var(--asp-ink);
}

/* 05 统计：小柱图与折线 */
.is-stats .cap-art {
    top: 30px;
    right: 26px;
    width: 110px;
    height: 60px;
    display: flex;
    align-items: flex-end;
    gap: 5px;
    border-bottom: 1px solid var(--asp-line-strong);
}

.cap-chart {
    display: flex;
    align-items: flex-end;
    gap: 5px;
    height: 100%;
    width: 100%;
}

.cap-chart i {
    flex: 1;
    height: var(--h);
    background: var(--asp-sunken);
}

.cap-chart i:nth-child(2),
.cap-chart i:nth-child(4) {
    background: var(--asp-ink);
}

.cap-chart-line {
    position: absolute;
    left: 6px;
    right: 4px;
    top: 6px;
    height: 1px;
    background: var(--asp-signal-deep);
    transform: rotate(-7deg);
    transform-origin: left;
}

.cap-foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--asp-space-2);
    padding-top: var(--asp-space-2);
    border-top: 1px solid var(--asp-line);
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-meta);
}

.cap-foot > span {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.cap-back {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    color: var(--asp-ink);
    font-weight: 600;
    white-space: nowrap;
}

@keyframes cap-enter {
    from { opacity: 0; transform: translateY(8px); }
    to { opacity: 1; transform: translateY(0); }
}

@keyframes cap-turn {
    to { transform: rotate(360deg); }
}

@keyframes cap-pulse {
    0%, 100% { opacity: 1; }
    50% { opacity: 0.35; }
}

@media (prefers-reduced-motion: reduce) {
    .cap,
    .cap-lens-ring.is-inner,
    .cap-stack-status :deep(.icon) {
        animation: none;
    }
}

@media (min-width: 1081px) {
    .cap-grid:not(:has(.is-collect)) .cap-card { grid-column: span 3; }
}

@media (max-width: 1080px) {
    .cap-grid {
        grid-template-columns: repeat(2, minmax(0, 1fr));
    }
    .cap-card.is-feature,
    .cap-card.is-scholar {
        grid-column: span 2;
    }
    .cap-card.is-claim,
    .cap-card.is-collect,
    .cap-card.is-stats {
        grid-column: span 1;
    }
    .cap-card.is-claim .cap-art,
    .cap-card.is-collect .cap-art,
    .cap-card.is-stats .cap-art {
        position: relative;
        top: auto;
        right: auto;
        align-self: flex-start;
        margin-top: var(--asp-space-1);
    }
}

@media (max-width: 720px) {
    .cap-hero {
        flex-direction: column;
        align-items: flex-start;
        gap: var(--asp-space-2);
    }
    .cap-dial {
        width: 100%;
        justify-items: start;
    }
    .cap-dial svg {
        width: min(100%, 260px);
    }
    .cap-grid {
        grid-template-columns: minmax(0, 1fr);
    }
    .cap-card.is-feature,
    .cap-card.is-scholar,
    .cap-card.is-claim,
    .cap-card.is-collect,
    .cap-card.is-stats {
        grid-column: span 1;
        min-height: 0;
        gap: 12px;
    }
    /* 移动端把大幅插画收成顶部横带，文字从插画下方开始，避免相互遮挡 */
    .cap-card.is-feature {
        padding-top: 150px;
    }
    .cap-card.is-scholar {
        padding-top: 126px;
    }
    .is-feature .cap-art,
    .is-scholar .cap-art {
        top: 50px;
        right: 6px;
        transform: scale(0.72);
        transform-origin: top right;
    }
    .is-feature .cap-art {
        width: 200px;
        height: 130px;
    }
    .is-scholar .cap-art {
        width: 180px;
        height: 96px;
    }
    .cap-card.is-claim .cap-art,
    .cap-card.is-collect .cap-art,
    .cap-card.is-stats .cap-art {
        order: 1;
        margin-top: 2px;
    }
    .cap-card.is-claim .cap-action,
    .cap-card.is-collect .cap-action,
    .cap-card.is-stats .cap-action {
        order: 2;
        margin-top: 2px;
    }
    .cap-foot {
        flex-direction: column;
        align-items: flex-start;
        gap: 8px;
    }
}
</style>