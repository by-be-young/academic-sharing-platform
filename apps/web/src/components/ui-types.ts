import type { LocationQueryRaw } from 'vue-router'

import type { IconName } from './icons'

/** 分段控件选项：图标、标签与可选计数，计数用等宽数字排布 */
export interface SegmentedOption {
    value: string
    label: string
    icon?: IconName
    count?: number | string
    disabled?: boolean
}

/** 刻度条分段：数值决定宽度，tone 决定填充语义色 */
export interface MeterSegment {
    label: string
    value: number
    tone?: 'ink' | 'signal' | 'muted' | 'info' | 'success' | 'danger'
}

/** 占比环分段：灰阶四档表达构成，不引入新的系列色 */
export interface RingSegment {
    label: string
    value: number
    tone?: 'ink' | 'coast' | 'muted' | 'soft'
}

/** 状态徽章语义：neutral 中性，success 通过，danger 驳回，info 信息，signal 主信号 */
export type StatusTone = 'neutral' | 'success' | 'danger' | 'info' | 'signal'

/** 时间轴条目：marker 图标可省略，具体内容可由插槽覆盖 */
export interface TimelineEntry {
    key: string
    title: string
    meta?: string
    icon?: IconName
    tone?: 'ink' | 'signal' | 'muted' | 'success' | 'danger' | 'info'
}

/** 步骤条项：icon 省略时显示序号 */
export interface StepItem {
    key: string
    label: string
    icon?: IconName
}

/**
 * 子页面导航项：按路由名跳转，可携带查询参数（统计域跨子页保持范围）；
 * match 覆盖该分区下的全部子页面。
 */
export interface SubNavItem {
    label: string
    to: { name: string; query?: LocationQueryRaw; hash?: string }
    icon?: IconName
    match?: readonly string[]
}
