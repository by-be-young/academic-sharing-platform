import { readonly, ref } from 'vue'

export type ThemeName = 'light' | 'dark'

const STORAGE_KEY = 'asp.theme'

const theme = ref<ThemeName>('light')

function apply(next: ThemeName): void {
    theme.value = next
    document.documentElement.setAttribute('data-theme', next)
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
