/**
 * 浮层打开时锁定页面滚动并补偿滚动条宽度，关闭后恢复，避免整页横向抖动。
 * 根元素滚动锁定由样式 `html:has(dialog[open])` 承担，这里只补足宽度补偿。
 * 引用计数支持多个浮层叠加；返回的释放函数幂等，同一浮层重复关闭不会误解锁其他浮层。
 */
let depth = 0
let restore: { overflow: string; paddingRight: string } | null = null

export function lockPageScroll(): () => void {
    if (depth === 0) {
        const gap = window.innerWidth - document.documentElement.clientWidth
        restore = {
            overflow: document.body.style.overflow,
            paddingRight: document.body.style.paddingRight,
        }
        document.body.style.overflow = 'hidden'
        if (gap > 0) document.body.style.paddingRight = `${gap}px`
    }
    depth += 1
    let released = false
    return () => {
        if (released) return
        released = true
        depth = Math.max(0, depth - 1)
        if (depth > 0 || !restore) return
        document.body.style.overflow = restore.overflow
        document.body.style.paddingRight = restore.paddingRight
        restore = null
    }
}
