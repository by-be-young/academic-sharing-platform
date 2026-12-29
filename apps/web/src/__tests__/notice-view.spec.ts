import { afterEach, describe, expect, it, vi } from 'vitest'

import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'

import NoticeView from '@/views/NoticeView.vue'

function memoryRouter() {
    return createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/', component: { template: '<div />' } },
            { path: '/notice', component: NoticeView },
        ],
    })
}

async function mountNotice(response: () => Promise<Response>) {
    vi.stubGlobal('fetch', vi.fn(response))
    const router = memoryRouter()
    await router.push('/notice')
    await router.isReady()
    const wrapper = mount(NoticeView, { global: { plugins: [router] } })
    await flushPromises()
    return wrapper
}

describe('图形与许可页面', () => {
    afterEach(() => vi.unstubAllGlobals())

    it('读取 /NOTICE.txt 并按条展示声明、版本信息与外链', async () => {
        const text = '格物志 SCHOLARIS · Web v3.4 · 2026-12-29\n\n第一条声明。\nhttps://example.org/license\n第二条声明。\n'
        const wrapper = await mountNotice(async () => new Response(text, { status: 200 }))

        expect(wrapper.get('h1').text()).toBe('图形与许可')
        expect(wrapper.get('.notice-index h2').text()).toBe('格物志 SCHOLARIS')
        expect(wrapper.get('.notice-meta').text()).toContain('Web v3.4')
        expect(wrapper.get('.notice-meta').text()).toContain('2026-12-29')
        expect(wrapper.findAll('.notice-item')).toHaveLength(3)
        expect(wrapper.get('a.notice-link').attributes('href')).toBe('https://example.org/license')
        expect(wrapper.text()).toContain('第二条声明。')
        wrapper.unmount()
    })

    it('读取失败时保留原始文本与返回总览入口', async () => {
        const wrapper = await mountNotice(async () => new Response('', { status: 502 }))

        expect(wrapper.get('[role="alert"]').text()).toContain('暂时无法读取许可声明')
        expect(wrapper.get('[role="alert"] a').attributes('href')).toBe('/NOTICE.txt')
        expect(wrapper.get('a.notice-back').attributes('href')).toBe('/')
        wrapper.unmount()
    })
})