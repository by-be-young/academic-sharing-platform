import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'

import ResultCard from '@/components/ResultCard.vue'
import type { OutputItem } from '@/data/search'

/** 固定测试数据：字段与 contracts/openapi 的 Output 契约同形。 */
const item: OutputItem = {
    id: 'out-0001',
    type: 'paper',
    title: '图神经网络在学术画像中的应用',
    year: 2024,
    authors: [
        {
            scholarId: 'sch-0001',
            name: '张一',
            claimed: true,
            institutions: [{ id: 'inst-1', name: '示例大学' }],
            authorOrder: 1,
            role: 'author',
        },
    ],
    fields: [{ id: 'field-1', name: '计算机科学' }],
    citationCount: 12,
    abstract: null,
    sourceUrls: [],
}

describe('ResultCard 冒烟', () => {
    it('渲染编号、标题、作者机构、类型与著录完整度', () => {
        const wrapper = mount(ResultCard, { props: { item, index: 0 } })
        const text = wrapper.text()
        expect(text).toContain('#0001')
        expect(text).toContain('图神经网络在学术画像中的应用')
        expect(text).toContain('张一')
        expect(text).toContain('示例大学')
        expect(text).toContain('论文')
        expect(text).toContain('被引 12')
        expect(text).toMatch(/\d+%/)
    })

    it('编号按 index 递增，点击卡片抛出 open 事件', async () => {
        const wrapper = mount(ResultCard, { props: { item, index: 3 } })
        expect(wrapper.text()).toContain('#0004')

        await wrapper.trigger('click')
        expect(wrapper.emitted('open')?.[0]).toEqual(['out-0001'])
    })

    it('缺少年份与被引时不伪造数据', () => {
        const wrapper = mount(ResultCard, {
            props: { item: { ...item, year: null, citationCount: null }, index: 0 },
        })
        expect(wrapper.text()).toContain('被引 —')
        expect(wrapper.text()).not.toContain('2024')
    })
})
