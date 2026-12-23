<script setup lang="ts">
/**
 * 快捷键与手势操作说明面板：由全局 `?` 键或顶栏帮助按钮打开，支持 Esc 与遮罩关闭。
 */
import { nextTick, ref, watch } from 'vue'
import { SHORTCUT_LIST, useShortcutOverlay } from '@/composables/useShortcuts'

const { helpOpen, closeHelp } = useShortcutOverlay()
const closeBtnRef = ref<HTMLButtonElement | null>(null)
let lastFocused: HTMLElement | null = null

watch(helpOpen, async (open) => {
    if (open) {
        lastFocused = document.activeElement as HTMLElement | null
        await nextTick()
        closeBtnRef.value?.focus()
    } else if (lastFocused && typeof lastFocused.focus === 'function') {
        lastFocused.focus()
        lastFocused = null
    }
})
</script>

<template>
    <Teleport to="body">
        <div
            v-if="helpOpen"
            class="shortcut-backdrop"
            role="presentation"
            @click.self="closeHelp"
        >
            <section
                class="shortcut-dialog"
                role="dialog"
                aria-modal="true"
                aria-labelledby="shortcut-dialog-title"
            >
                <header class="shortcut-dialog-head">
                    <div>
                        <span class="eyebrow">FIELD TERMINAL / KEYMAP</span>
                        <h2 id="shortcut-dialog-title">键盘快捷键与手势说明</h2>
                    </div>
                    <button
                        ref="closeBtnRef"
                        type="button"
                        class="icon-button"
                        aria-label="关闭快捷键说明"
                        @click="closeHelp"
                    >
                        ×
                    </button>
                </header>

                <dl class="shortcut-grid">
                    <div v-for="item in SHORTCUT_LIST" :key="item.key" class="shortcut-row">
                        <dt><kbd class="mono">{{ item.key }}</kbd></dt>
                        <dd>
                            <strong>{{ item.label }}</strong>
                            <span>{{ item.description }}</span>
                        </dd>
                    </div>
                </dl>

                <footer class="shortcut-dialog-foot">
                    <p class="fine-print">
                        触控手势：在非表格与非输入区域左右滑动（位移 &gt; 72px），可在当前分区相邻页面间切换；系统开启“减弱动效”时所有过渡自动降为瞬时切换。
                    </p>
                </footer>
            </section>
        </div>
    </Teleport>
</template>
