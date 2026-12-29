<script setup lang="ts">
/**
 * 图形与许可：以站内版式呈现 NOTICE.txt 的来源与许可声明。
 * 正文运行时读取 /NOTICE.txt，页面不复制一份文案，保证与仓库及纯文本入口同源。
 */
import { computed, onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'

import Icon from '@/components/Icon.vue'

type NoticeEntry =
    | { kind: 'text'; text: string }
    | { kind: 'link'; text: string; href: string }

const state = ref<'loading' | 'ready' | 'error'>('loading')
const raw = ref('')

/** 首行按「品牌 · 版本 · 日期」拆出页签信息。 */
const heading = computed(() => {
    const line = raw.value.replace(/\r\n?/g, '\n').split('\n').find((item) => item.trim()) ?? ''
    const [brand = '格物志 SCHOLARIS', version = 'Web', date = ''] = line.split('·').map((part) => part.trim())
    return { brand, version, date }
})

/** 首行之后每个非空行是一条声明，纯链接行渲染为外链。 */
const entries = computed<NoticeEntry[]>(() => {
    const lines = raw.value.replace(/\r\n?/g, '\n').split('\n').map((line) => line.trim()).filter(Boolean)
    return lines.slice(1).map((line) => /^https?:\/\//.test(line)
        ? { kind: 'link' as const, text: line, href: line }
        : { kind: 'text' as const, text: line })
})

/** 读取站点根目录的纯文本声明；失败时由模板展示原始文本入口。 */
async function load(): Promise<void> {
    state.value = 'loading'
    try {
        const response = await fetch('/NOTICE.txt', { cache: 'no-cache' })
        if (!response.ok) throw new Error(`HTTP ${response.status}`)
        raw.value = await response.text()
        state.value = raw.value.trim() ? 'ready' : 'error'
    } catch {
        state.value = 'error'
    }
}

onMounted(() => {
    void load()
})
</script>

<template>
    <div class="notice wrap">
        <header class="notice-hero">
            <div class="notice-hero-main">
                <span class="eyebrow"><span class="notice-slashes" aria-hidden="true">///</span> NOTICE / GRAPHICS &amp; LICENSES</span>
                <h1>图形与许可</h1>
                <p class="notice-lead">本站图形、字体与参考项目的来源说明。</p>
            </div>
            <div class="notice-seal" aria-hidden="true">
                <img src="/mark.svg" alt="" width="40" height="40" />
                <span class="notice-seal-text">
                    <strong class="mono">NOTICE</strong>
                    <small class="mono">SCHOLARIS / ARCHIVE</small>
                </span>
            </div>
        </header>

        <section class="notice-sheet" aria-labelledby="notice-doc-title">
            <aside class="notice-index">
                <span class="notice-tag mono">DOCUMENT</span>
                <h2 id="notice-doc-title" class="notice-doc-title">{{ heading.brand }}</h2>
                <dl class="notice-meta">
                    <div>
                        <dt class="mono">VERSION</dt>
                        <dd class="mono">{{ heading.version }}</dd>
                    </div>
                    <div>
                        <dt class="mono">UPDATED</dt>
                        <dd class="mono">{{ heading.date }}</dd>
                    </div>
                    <div>
                        <dt class="mono">ENTRIES</dt>
                        <dd class="mono">{{ String(entries.length).padStart(2, '0') }}</dd>
                    </div>
                </dl>
                <p class="notice-index-note">
                    本页读取站点根目录 <code class="mono">/NOTICE.txt</code>，与仓库许可清单同源。
                </p>
            </aside>

            <div class="notice-body">
                <p v-if="state === 'loading'" class="notice-state" role="status">正在读取许可声明…</p>
                <div v-else-if="state === 'error'" class="notice-state" role="alert">
                    <p>暂时无法读取许可声明，可直接查看原始文本。</p>
                    <a class="notice-raw" href="/NOTICE.txt" target="_blank" rel="noopener noreferrer">
                        <span>打开原始文本</span><Icon name="external" :size="16" />
                    </a>
                </div>
                <ol v-else class="notice-list">
                    <li
                        v-for="(entry, index) in entries"
                        :key="`${index}-${entry.text.slice(0, 12)}`"
                        class="notice-item"
                        :class="{ 'is-link': entry.kind === 'link' }"
                    >
                        <span class="notice-no mono" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
                        <a
                            v-if="entry.kind === 'link'"
                            class="notice-link"
                            :href="entry.href"
                            target="_blank"
                            rel="noopener noreferrer"
                        >
                            <span>{{ entry.text }}</span><Icon name="external" :size="16" />
                        </a>
                        <p v-else class="notice-text">{{ entry.text }}</p>
                    </li>
                </ol>
            </div>
        </section>

        <footer class="notice-foot">
            <span><Icon name="file" :size="16" /> 声明与仓库 apps/web/public/NOTICE.txt 同源</span>
            <span class="notice-foot-links">
                <a class="notice-raw" href="/NOTICE.txt" target="_blank" rel="noopener noreferrer">
                    <span>原始文本</span><Icon name="external" :size="16" />
                </a>
                <RouterLink to="/" class="notice-back">
                    <span>返回总览</span><Icon name="forward" :size="16" />
                </RouterLink>
            </span>
        </footer>
    </div>
</template>

<style scoped>
.notice {
    padding-top: clamp(var(--asp-space-3), 3vw, var(--asp-space-5));
    padding-bottom: var(--asp-space-6);
    min-height: 680px;
    display: grid;
    gap: var(--asp-space-3);
    animation: notice-enter var(--asp-dur-slow) var(--asp-ease) both;
}

.notice-hero {
    display: flex;
    align-items: flex-end;
    justify-content: space-between;
    gap: var(--asp-space-4);
    padding-bottom: var(--asp-space-2);
    border-bottom: 1px solid var(--asp-line-strong);
}

.notice-hero-main .eyebrow {
    color: var(--asp-coast);
}

.notice-slashes {
    color: var(--asp-signal);
    letter-spacing: -0.08em;
    font-weight: 900;
}

.notice-hero h1 {
    margin: 8px 0 4px;
    font-size: clamp(32px, 4vw, 54px);
    line-height: 1.15;
}

.notice-lead {
    margin: 0;
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-body);
}

.notice-seal {
    flex-shrink: 0;
    display: inline-flex;
    align-items: center;
    gap: 12px;
    padding: 12px 20px 12px 12px;
    background: var(--asp-panel);
    border: 1px solid var(--asp-line-strong);
    clip-path: var(--asp-cut);
}

.notice-seal img {
    display: block;
}

.notice-seal-text {
    display: grid;
    gap: 2px;
}

.notice-seal-text strong {
    font-size: var(--asp-fs-h3);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink);
}

.notice-seal-text small {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-ink-muted);
}

.notice-sheet {
    display: grid;
    grid-template-columns: minmax(220px, 300px) minmax(0, 1fr);
    background: var(--asp-panel);
    border: 1px solid var(--asp-line);
    border-top: 3px solid var(--asp-signal);
    border-radius: var(--asp-radius-md);
    overflow: hidden;
}

.notice-index {
    display: flex;
    flex-direction: column;
    gap: var(--asp-space-2);
    padding: var(--asp-space-4) var(--asp-space-3);
    background-color: var(--asp-archive);
    background-image: var(--asp-dots);
    color: var(--asp-archive-ink);
}

.notice-tag {
    align-self: flex-start;
    padding: 2px 8px;
    background: var(--asp-signal);
    color: var(--asp-signal-ink);
    border-radius: var(--asp-radius-sm);
    font-size: var(--asp-fs-nano);
    font-weight: 700;
    letter-spacing: var(--asp-tracking-latin);
    line-height: 1.6;
}

.notice-doc-title {
    margin: 0;
    font-size: var(--asp-fs-h2);
    line-height: 1.35;
    color: var(--asp-archive-ink);
}

.notice-meta {
    margin: 0;
    display: grid;
    gap: 10px;
}

.notice-meta div {
    display: flex;
    align-items: baseline;
    justify-content: space-between;
    gap: 12px;
    padding-bottom: 8px;
    border-bottom: 1px solid var(--asp-archive-line);
}

.notice-meta dt {
    font-size: var(--asp-fs-nano);
    letter-spacing: var(--asp-tracking-latin);
    color: var(--asp-archive-muted);
}

.notice-meta dd {
    margin: 0;
    font-size: var(--asp-fs-meta);
    color: var(--asp-archive-ink);
}

.notice-index-note {
    margin: auto 0 0;
    padding-top: var(--asp-space-2);
    font-size: var(--asp-fs-meta);
    line-height: 1.8;
    color: var(--asp-archive-muted);
}

.notice-index-note code {
    padding: 1px 4px;
    border: 1px solid var(--asp-archive-line);
    border-radius: var(--asp-radius-sm);
    color: var(--asp-signal);
    font-size: var(--asp-fs-nano);
}

.notice-body {
    min-width: 0;
    padding: var(--asp-space-4) clamp(var(--asp-space-3), 4vw, var(--asp-space-5));
}

.notice-state {
    margin: 0;
    display: grid;
    gap: 12px;
    justify-items: start;
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-body);
}

.notice-state p {
    margin: 0;
}

.notice-list {
    margin: 0;
    padding: 0;
    list-style: none;
    display: grid;
}

.notice-item {
    display: grid;
    grid-template-columns: 36px minmax(0, 1fr);
    gap: var(--asp-space-2);
    align-items: start;
    padding: var(--asp-space-3) 0;
    border-bottom: 1px solid var(--asp-line);
}

.notice-item:first-child {
    padding-top: 0;
}

.notice-item:last-child {
    padding-bottom: 0;
    border-bottom: 0;
}

.notice-no {
    display: inline-grid;
    place-items: center;
    width: 32px;
    height: 24px;
    margin-top: 4px;
    border: 1px solid var(--asp-line);
    border-radius: var(--asp-radius-sm);
    font-size: var(--asp-fs-nano);
    font-weight: 700;
    letter-spacing: var(--asp-tracking-meta);
    color: var(--asp-ink-muted);
}

.notice-item.is-link .notice-no {
    border-color: var(--asp-line-strong);
    color: var(--asp-ink);
}

.notice-text {
    margin: 0;
    max-width: 72ch;
    font-size: var(--asp-fs-body);
    line-height: 1.9;
    color: var(--asp-ink);
    text-wrap: pretty;
    overflow-wrap: anywhere;
}

.notice-link {
    display: inline-flex;
    align-items: flex-start;
    gap: 8px;
    max-width: 100%;
    font-family: var(--asp-font-mono);
    font-size: var(--asp-fs-meta);
    line-height: 1.8;
    color: var(--asp-info);
    overflow-wrap: anywhere;
}

.notice-link :deep(.icon) {
    flex-shrink: 0;
    margin-top: 4px;
}

.notice-link:hover {
    text-decoration: underline;
    text-underline-offset: 3px;
}

.notice-foot {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: var(--asp-space-2);
    padding-top: var(--asp-space-2);
    border-top: 1px solid var(--asp-line);
    color: var(--asp-ink-muted);
    font-size: var(--asp-fs-meta);
}

.notice-foot > span {
    display: inline-flex;
    align-items: center;
    gap: 6px;
}

.notice-foot-links {
    flex-wrap: wrap;
    gap: var(--asp-space-2);
}

.notice-raw,
.notice-back {
    display: inline-flex;
    align-items: center;
    gap: 4px;
    color: var(--asp-ink);
    font-weight: 600;
    white-space: nowrap;
}

.notice-raw:hover,
.notice-back:hover {
    text-decoration: underline;
    text-underline-offset: 3px;
}

@keyframes notice-enter {
    from { opacity: 0; transform: translateY(8px); }
    to { opacity: 1; transform: translateY(0); }
}

@media (prefers-reduced-motion: reduce) {
    .notice {
        animation: none;
    }
}

@media (max-width: 860px) {
    .notice-sheet {
        grid-template-columns: minmax(0, 1fr);
    }

    .notice-index {
        padding: var(--asp-space-3);
    }

    .notice-meta {
        grid-template-columns: repeat(3, minmax(0, 1fr));
        gap: var(--asp-space-1);
    }

    .notice-meta div {
        flex-direction: column;
        gap: 2px;
        padding-bottom: 0;
        border-bottom: 0;
    }
}

@media (max-width: 720px) {
    .notice-hero {
        flex-direction: column;
        align-items: flex-start;
        gap: var(--asp-space-2);
    }

    .notice-seal {
        padding: 10px 16px 10px 10px;
    }

    .notice-body {
        padding: var(--asp-space-3);
    }

    .notice-foot {
        flex-direction: column;
        align-items: flex-start;
        gap: 8px;
    }
}
</style>
