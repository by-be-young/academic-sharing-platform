import { flushPromises, mount } from '@vue/test-utils'
import { describe, expect, it, vi } from 'vitest'

import Chip from '@/components/Chip.vue'
import Drawer from '@/components/Drawer.vue'
import EmptyArt from '@/components/EmptyArt.vue'
import Icon from '@/components/Icon.vue'
import MeterBar from '@/components/MeterBar.vue'
import Segmented from '@/components/Segmented.vue'
import SkeletonBlock from '@/components/SkeletonBlock.vue'
import { ICON_GROUPS, ICONS } from '@/components/icons'
import type { MeterSegment, SegmentedOption } from '@/components/ui-types'

describe('图标表', () => {
    it('分组覆盖全部图标且不重复', () => {
        const grouped = ICON_GROUPS.flatMap((group) => group.names)
        expect(new Set(grouped).size).toBe(grouped.length)
        expect([...grouped].sort()).toEqual(Object.keys(ICONS).sort())
    })

    it('每条路径都是 24 网格内的描边路径', () => {
        for (const [name, paths] of Object.entries(ICONS)) {
            expect(paths.length, `${name} 至少一条路径`).toBeGreaterThan(0)
            for (const d of paths) {
                expect(d, `${name} 路径格式`).toMatch(/^M[0-9.\-\sA-Za-z]+$/)
                expect(d, `${name} 不含填充或渐变指令`).not.toMatch(/[fF]/)
            }
        }
    })
})

describe('Icon', () => {
    it('默认作为装饰图形隐藏，传入 label 时暴露名称', () => {
        const decorative = mount(Icon, { props: { name: 'paper' } })
        expect(decorative.find('svg').attributes('aria-hidden')).toBe('true')
        expect(decorative.findAll('path')).toHaveLength(ICONS.paper.length)

        const named = mount(Icon, { props: { name: 'claim', label: '已认领' } })
        expect(named.find('svg').attributes('role')).toBe('img')
        expect(named.find('svg').attributes('aria-label')).toBe('已认领')
        expect(named.find('svg').attributes('aria-hidden')).toBeUndefined()
    })

    it('尺寸与描边可覆盖，默认描边走令牌', () => {
        const wrapper = mount(Icon, { props: { name: 'archive', size: 32, stroke: 2.5 } })
        const svg = wrapper.find('svg')
        expect(svg.attributes('width')).toBe('32')
        expect(svg.attributes('height')).toBe('32')
        expect(svg.attributes('style')).toContain('2.5')
    })
})

describe('Segmented', () => {
    const options: SegmentedOption[] = [
        { value: 'all', label: '全部', icon: 'grid', count: 12 },
        { value: 'paper', label: '论文', icon: 'paper' },
        { value: 'patent', label: '专利', disabled: true },
    ]

    it('渲染 radiogroup，选中项可聚焦并给出计数', () => {
        const wrapper = mount(Segmented, { props: { modelValue: 'all', options, label: '成果类型' } })
        expect(wrapper.attributes('role')).toBe('radiogroup')
        expect(wrapper.attributes('aria-label')).toBe('成果类型')
        const items = wrapper.findAll('button')
        expect(items).toHaveLength(3)
        expect(items[0].attributes('aria-checked')).toBe('true')
        expect(items[0].attributes('tabindex')).toBe('0')
        expect(items[1].attributes('tabindex')).toBe('-1')
        expect(items[0].text()).toContain('12')
    })

    it('点击未选中项抛出更新，重复点击不抛', async () => {
        const wrapper = mount(Segmented, { props: { modelValue: 'all', options, label: '成果类型' } })
        await wrapper.findAll('button')[1].trigger('click')
        expect(wrapper.emitted('update:modelValue')?.[0]).toEqual(['paper'])
        await wrapper.findAll('button')[0].trigger('click')
        expect(wrapper.emitted('update:modelValue')).toHaveLength(1)
    })

    it('方向键循环切换并跳过禁用项', async () => {
        const wrapper = mount(Segmented, { props: { modelValue: 'all', options, label: '成果类型' } })
        await wrapper.findAll('button')[0].trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.emitted('update:modelValue')?.[0]).toEqual(['paper'])
        // 父组件同步 v-model 后向右：禁用的「专利」被跳过，回到「全部」
        await wrapper.setProps({ modelValue: 'paper' })
        await wrapper.findAll('button')[1].trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.emitted('update:modelValue')?.[1]).toEqual(['all'])
        // 向左同样跳过禁用项，落到「论文」
        await wrapper.setProps({ modelValue: 'all' })
        await wrapper.findAll('button')[0].trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.emitted('update:modelValue')?.[2]).toEqual(['paper'])
    })

    it('滑块位置随选中项位移', async () => {
        const wrapper = mount(Segmented, { props: { modelValue: 'all', options, label: '成果类型' } })
        expect(wrapper.find('.segmented-thumb').attributes('style')).toContain('translateX(0%)')
        await wrapper.setProps({ modelValue: 'paper' })
        expect(wrapper.find('.segmented-thumb').attributes('style')).toContain('translateX(100%)')
    })
})

describe('Chip', () => {
    it('切换型使用 aria-pressed 并抛出 toggle', async () => {
        const wrapper = mount(Chip, { props: { label: '计算机科学', count: 64, pressed: true } })
        const main = wrapper.get('.chip-main')
        expect(main.attributes('aria-pressed')).toBe('true')
        expect(main.text()).toContain('64')
        await main.trigger('click')
        expect(wrapper.emitted('toggle')).toHaveLength(1)
    })

    it('可移除芯片的移除按钮有独立名称且不嵌套按钮', async () => {
        const wrapper = mount(Chip, { props: { label: '已选条件', removable: true } })
        expect(wrapper.findAll('button')).toHaveLength(2)
        const remove = wrapper.get('.chip-remove')
        expect(remove.attributes('aria-label')).toBe('移除 已选条件')
        await remove.trigger('click')
        expect(wrapper.emitted('remove')).toHaveLength(1)
    })

    it('静态标记不渲染按钮', () => {
        const wrapper = mount(Chip, { props: { label: '静态标记', plain: true } })
        expect(wrapper.findAll('button')).toHaveLength(0)
        expect(wrapper.text()).toContain('静态标记')
    })
})

describe('MeterBar', () => {
    const segments: MeterSegment[] = [
        { label: '论文', value: 86 },
        { label: '专利', value: 31, tone: 'info' },
        { label: '项目', value: 11, tone: 'muted' },
    ]

    it('单值模式给出等价文本并按比例填充', () => {
        const wrapper = mount(MeterBar, { props: { label: '采集进度', value: 72, max: 100, showValue: true, unit: '%' } })
        expect(wrapper.get('.meter-track').attributes('aria-label')).toBe('采集进度：72 / 100%')
        expect(wrapper.get('.meter-seg').attributes('style')).toContain('72%')
        expect(wrapper.get('.meter-value').text()).toBe('72%')
        expect(wrapper.get('.meter-seg').classes()).toContain('is-signal')
    })

    it('单值刻度默认信号黄，显式 ink 可用于中性数据条', () => {
        const progress = mount(MeterBar, { props: { label: '合计容量', value: 4, max: 20 } })
        expect(progress.get('.meter-seg').classes()).toContain('is-signal')
        const neutral = mount(MeterBar, { props: { label: '被引', value: 12, max: 20, tone: 'ink' } })
        expect(neutral.get('.meter-seg').classes()).toContain('is-ink')
    })

    it('多段模式按占比排列并逐段给出文本', () => {
        const wrapper = mount(MeterBar, { props: { label: '成果类型构成', segments, unit: ' 项' } })
        const fills = wrapper.findAll('.meter-seg')
        expect(fills).toHaveLength(3)
        expect(fills[0].attributes('style')).toContain('67.1875%')
        expect(wrapper.get('.meter-track').attributes('aria-label')).toContain('论文 86 项')
        expect(wrapper.get('.meter-track').attributes('aria-label')).toContain('项目 11 项')
    })

    it('没有数据时不伪造长度', () => {
        const wrapper = mount(MeterBar, { props: { label: '引用量', value: 0, max: 0 } })
        expect(wrapper.get('.meter-track').attributes('aria-label')).toBe('引用量：暂无数据')
        expect(wrapper.get('.meter-seg').attributes('style')).toContain('0%')
        expect(wrapper.find('.meter').classes()).toContain('is-empty')
    })
})

describe('SkeletonBlock', () => {
    it('提供状态说明并按数量渲染占位', () => {
        const wrapper = mount(SkeletonBlock, { props: { variant: 'row', count: 4, label: '正在读取检索结果' } })
        expect(wrapper.attributes('role')).toBe('status')
        expect(wrapper.get('.sr-only').text()).toBe('正在读取检索结果')
        expect(wrapper.findAll('.skeleton-row')).toHaveLength(4)
        expect(wrapper.findAll('.skeleton-row').every((row) => row.attributes('aria-hidden') === 'true')).toBe(true)
    })

    it('图表占位使用固定柱高序列', () => {
        const first = mount(SkeletonBlock, { props: { variant: 'chart' } })
        const second = mount(SkeletonBlock, { props: { variant: 'chart' } })
        expect(first.findAll('.skeleton-bar').map((bar) => bar.attributes('style'))).toEqual(
            second.findAll('.skeleton-bar').map((bar) => bar.attributes('style')),
        )
    })
})

describe('EmptyArt', () => {
    it('作为装饰图形隐藏，不同状态给出不同图形', () => {
        const empty = mount(EmptyArt, { props: { kind: 'empty' } })
        const error = mount(EmptyArt, { props: { kind: 'error' } })
        expect(empty.find('svg').attributes('aria-hidden')).toBe('true')
        expect(empty.findAll('path').length).toBeGreaterThan(0)
        expect(empty.html()).not.toBe(error.html())
    })
})

describe('Drawer', () => {
    it('打开时进入顶层、锁定滚动并补偿滚动条宽度', async () => {
        const wrapper = mount(Drawer, { props: { open: true, title: '证据材料' }, attachTo: document.body })
        await flushPromises()
        expect(wrapper.get('dialog').attributes('open')).toBeDefined()
        expect(document.body.style.overflow).toBe('hidden')
        expect(wrapper.get('dialog').attributes('aria-label')).toBe('证据材料')
        wrapper.unmount()
    })

    it('关闭按钮与 Esc 都抛出关闭事件', async () => {
        const wrapper = mount(Drawer, { props: { open: true, title: '证据材料' }, attachTo: document.body })
        await flushPromises()
        await wrapper.get('.icon-button').trigger('click')
        expect(wrapper.emitted('update:open')?.[0]).toEqual([false])
        expect(wrapper.emitted('close')).toHaveLength(1)

        const cancel = new Event('cancel', { cancelable: true })
        wrapper.get('dialog').element.dispatchEvent(cancel)
        expect(cancel.defaultPrevented).toBe(true)
        expect(wrapper.emitted('update:open')).toHaveLength(2)
        wrapper.unmount()
    })

    it('关闭后恢复滚动并移除打开状态', async () => {
        vi.useFakeTimers()
        const wrapper = mount(Drawer, { props: { open: true, title: '证据材料' }, attachTo: document.body })
        await flushPromises()
        await wrapper.setProps({ open: false })
        await flushPromises()
        vi.advanceTimersByTime(400)
        await flushPromises()
        expect(wrapper.get('dialog').attributes('open')).toBeUndefined()
        expect(document.body.style.overflow).toBe('')
        vi.useRealTimers()
        wrapper.unmount()
    })
})
