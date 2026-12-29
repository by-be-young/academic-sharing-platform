import { onBeforeUnmount, ref } from 'vue'
import { api } from '@/api/client'
import type { Suggestion } from '@/api/contract'

/**
 * 检索联想：输入防抖 220ms、请求可中止、过期响应丢弃；失败时不打断主检索。
 * 键盘上下选择，Enter 仅在候选高亮时接管，否则仍由表单提交当前关键词。
 */
export function useSuggest(options: {
    debounceMs?: number
    limit?: number
    filter?: (item: Suggestion) => boolean
    includeMock?: () => boolean
} = {}) {
    const items = ref<Suggestion[]>([])
    const open = ref(false)
    const loading = ref(false)
    const activeIndex = ref(-1)
    const debounceMs = options.debounceMs ?? 220
    const limit = options.limit ?? 10
    let timer: ReturnType<typeof setTimeout> | null = null
    let controller: AbortController | null = null
    let sequence = 0

    function cancelPending(): void {
        if (timer) clearTimeout(timer)
        timer = null
        controller?.abort()
        controller = null
    }

    function close(): void {
        cancelPending()
        open.value = false
        activeIndex.value = -1
        items.value = []
        loading.value = false
    }

    function query(raw: string): void {
        cancelPending()
        const prefix = raw.trim()
        const current = ++sequence
        if (!prefix) {
            close()
            return
        }
        timer = setTimeout(async () => {
            timer = null
            controller = new AbortController()
            loading.value = true
            try {
                const data = await api.suggestSearch(prefix, limit, controller.signal, options.includeMock?.())
                if (current !== sequence) return
                // 网关返回异常条目（null、缺字段、非法实体类型）时直接丢弃，避免渲染键或模板访问崩溃。
                const list = (Array.isArray(data) ? data : []).filter(
                    (item): item is Suggestion =>
                        !!item &&
                        typeof item.text === 'string' &&
                        typeof item.entityId === 'string' &&
                        (item.entityType === 'output' || item.entityType === 'scholar'),
                )
                const filtered = options.filter ? list.filter(options.filter) : list
                items.value = filtered
                activeIndex.value = -1
                open.value = filtered.length > 0
            } catch {
                if (current !== sequence) return
                items.value = []
                activeIndex.value = -1
                open.value = false
            } finally {
                if (current === sequence) loading.value = false
            }
        }, debounceMs)
    }

    function move(delta: number): void {
        const length = items.value.length
        if (!length) return
        open.value = true
        activeIndex.value = activeIndex.value < 0
            ? (delta > 0 ? 0 : length - 1)
            : (activeIndex.value + delta + length) % length
    }

    /** 返回被选中的候选项；未接管按键时返回 null。 */
    function onKeydown(event: KeyboardEvent): Suggestion | null {
        if (event.isComposing) return null
        if (event.key === 'ArrowDown') {
            event.preventDefault()
            move(1)
            return null
        }
        if (event.key === 'ArrowUp') {
            event.preventDefault()
            move(-1)
            return null
        }
        if (event.key === 'Escape') {
            if (open.value) {
                event.preventDefault()
                close()
            }
            return null
        }
        if (event.key === 'Enter' && open.value && activeIndex.value >= 0) {
            const item = items.value[activeIndex.value]
            if (item) {
                event.preventDefault()
                close()
                return item
            }
        }
        return null
    }

    onBeforeUnmount(() => {
        sequence += 1
        cancelPending()
    })

    return { items, open, loading, activeIndex, query, close, onKeydown }
}