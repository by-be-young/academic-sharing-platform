import { mount } from '@vue/test-utils'
import { describe, expect, it } from 'vitest'
import PlotFrame from '@/components/PlotFrame.vue'

function plot() {
    return mount(PlotFrame, { props: { title: '学科', labels: ['数学', '材料', '计算机'] } })
}

describe('地形和统计图的共用操作', () => {
    it('拖动图内角度尺只调整视角，保留当前学科', async () => {
        const wrapper = mount(PlotFrame, {
            props: { title: '地形', labels: ['数学', '材料'] },
            slots: { default: '<input type="range" aria-label="角度" />' },
        })
        const slider = wrapper.get('input')
        await slider.trigger('touchstart', { touches: [{ identifier: 1, clientX: 105, clientY: 60 }] })
        await slider.trigger('touchend', { changedTouches: [{ identifier: 1, clientX: 5, clientY: 60 }] })
        expect(wrapper.get('figcaption').text()).toContain('数学')
    })

    it('方向键循环选择，数据换批后复位，空数据隐藏操作', async () => {
        const wrapper = plot()
        await wrapper.trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.text()).toContain('计算机')
        await wrapper.get('[aria-label="下一项"]').trigger('click')
        expect(wrapper.text()).toContain('数学')
        await wrapper.trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.text()).toContain('材料')
        await wrapper.setProps({ labels: ['新快照'] })
        expect(wrapper.text()).toContain('新快照')
        await wrapper.setProps({ labels: [] })
        expect(wrapper.get('[role="status"]').text()).toContain('暂无学科数据')
        expect(wrapper.find('button').exists()).toBe(false)
    })

    it('纵滑、轻触、多指及取消手势均不切换，单指横滑切换', async () => {
        const wrapper = plot()
        const surface = wrapper.get('.plot-surface')
        const start = { identifier: 1, clientX: 120, clientY: 20 }
        for (const [clientX, clientY] of [[60, 110], [80, 20]]) {
            await surface.trigger('touchstart', { touches: [start] })
            await surface.trigger('touchend', { changedTouches: [{ identifier: 1, clientX, clientY }] })
        }
        const end = { changedTouches: [{ ...start, clientX: 10 }] }
        await surface.trigger('touchstart', { touches: [start, start] })
        await surface.trigger('touchend', end)
        await surface.trigger('touchstart', { touches: [start] })
        await surface.trigger('touchcancel')
        await surface.trigger('touchend', end)
        expect(wrapper.text()).toContain('数学')
        await surface.trigger('touchstart', { touches: [start] })
        await surface.trigger('touchend', end)
        expect(wrapper.text()).toContain('材料')
    })
})
