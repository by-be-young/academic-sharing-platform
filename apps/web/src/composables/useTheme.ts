import { readonly, ref } from 'vue'

export type ThemeName = 'light' | 'dark'

const STORAGE_KEY = 'asp.theme'

const theme = ref<ThemeName>('light')

/** 系统开启「减少动效」时跳过圆环动画，直接切换 */
function apply(next: ThemeName): void {
    if (theme.value === next) {
        return
    }
    theme.value = next

    const swap = (): void => document.documentElement.setAttribute('data-theme', next)

    if (typeof document.startViewTransition === 'function' && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
        // 鼠标与键盘均以主题开关为圆心，首屏初始化不参与过渡。
        const box = document.querySelector('.theme-button')?.getBoundingClientRect()
        if (box) {
            document.documentElement.style.setProperty('--theme-x', box.left + box.width / 2 + 'px')
            document.documentElement.style.setProperty('--theme-y', box.top + box.height / 2 + 'px')
        }
        document.startViewTransition(swap)
    } else {
        swap()
    }

    try {
        localStorage.setItem(STORAGE_KEY, next)
    } catch {
        /* 隐私模式 / 禁用存储时忽略 */
    }
}

/** 在应用挂载前调用：读取本地偏好，否则跟随系统 */
export function initTheme(): void {
    let saved: string | null = null
    try {
        saved = localStorage.getItem(STORAGE_KEY)
    } catch {
        saved = null
    }

    const initial: ThemeName =
        saved === 'light' || saved === 'dark'
            ? saved
            : window.matchMedia('(prefers-color-scheme: dark)').matches
                ? 'dark'
                : 'light'

    theme.value = initial
    document.documentElement.setAttribute('data-theme', initial)
}

export function useTheme() {
    return {
        theme: readonly(theme),
        setTheme: apply,
        toggleTheme: () => apply(theme.value === 'dark' ? 'light' : 'dark'),
    }
}
