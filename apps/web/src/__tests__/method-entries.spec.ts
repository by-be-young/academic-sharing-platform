import { mount, RouterLinkStub } from '@vue/test-utils'
import { nextTick } from 'vue'
import { afterEach, describe, expect, it } from 'vitest'
import { resetForTest, session } from '@/api/client'
import AppFooter from '@/components/AppFooter.vue'
import MethodHelp from '@/components/MethodHelp.vue'
import DocsView from '@/views/DocsView.vue'
import { methods } from '@/data/methods'

afterEach(resetForTest)

describe('算法说明与跨页入口', () => {
    it('公开页脚和能力目录按同一会话即时更新', async () => {
        const global = { stubs: { RouterLink: RouterLinkStub } }
        const footer = mount(AppFooter, { global })
        const docs = mount(DocsView, { global })
        const account = { username: 'test', accountId: '1', permissions: ['collection:manage'], scholarId: null }
        expect(docs.text()).not.toContain('采集任务')
        session.set('token', 'csrf', account)
        await nextTick()
        expect(docs.text()).toContain('采集任务')
        expect(footer.text()).not.toContain('门户维护')
        session.set('token', 'csrf', { ...account, permissions: [], scholarId: '23' })
        await nextTick()
        expect(docs.text()).not.toContain('采集任务')
        const link = footer.findAllComponents(RouterLinkStub).find(item => item.text().includes('门户维护'))
        expect(link?.props('to')).toEqual({ name: 'profile-manage', query: { scholar: '23' } })
        docs.unmount()
        footer.unmount()
    })

    it('问号具有可读名称，说明保留权重、阈值和预测门槛', () => {
        const wrapper = mount(MethodHelp, { props: { topic: 'search' }, global: { stubs: { teleport: true } } })
        const button = wrapper.get('button')
        expect(button.attributes('type')).toBe('button')
        expect(button.attributes('aria-label')).toBe(methods.search.title)
        expect(button.attributes('aria-haspopup')).toBe('dialog')
        expect(wrapper.get('dialog').attributes('aria-labelledby')).toBe(wrapper.get('h2').attributes('id'))
        for (const term of ['60%', '30%', '10%', '47,418', '180']) expect(wrapper.text()).toContain(term)
        expect(methods.governance.steps.flat().join('')).toContain('0.85')
        expect(methods.forecast.steps.flat().join('')).toContain('MAE 高于基线')
        wrapper.unmount()
    })
})
