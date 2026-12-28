import { flushPromises, mount } from '@vue/test-utils'
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'
import { defineComponent, nextTick } from 'vue'

import AppFooter from '@/components/AppFooter.vue'
import AppHeader from '@/components/AppHeader.vue'
import { useTheme } from '@/composables/useTheme'

/** jsdom 未完整实现模态弹窗，这里补齐 open/showModal/close 以便验证真实交互路径。 */
beforeAll(() => {
    const proto = HTMLDialogElement.prototype as HTMLDialogElement & {
        showModal?: () => void
        close?: () => void
    }
    // 始终覆盖为同步语义，避免 jsdom 原生实现异步派发 close 事件影响断言稳定性。
    Object.defineProperty(proto, 'showModal', {
        configurable: true,
        writable: true,
        value(this: HTMLDialogElement) {
            this.setAttribute('open', '')
            this.open = true
        },
    })
    Object.defineProperty(proto, 'close', {
        configurable: true,
        writable: true,
        value(this: HTMLDialogElement) {
            this.removeAttribute('open')
            this.open = false
            this.dispatchEvent(new Event('close'))
        },
    })
})

const Host = defineComponent({
    components: { AppHeader, AppFooter },
    template: '<AppHeader /><main id="main-content">内容</main><AppFooter />',
})

async function memoryRouter(initial = '/') {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/', name: 'home', component: { template: '<div>home</div>' }, meta: { section: 'home' } },
            { path: '/archive/outputs', name: 'search', component: { template: '<div>search</div>' }, meta: { section: 'archive' } },
            { path: '/archive/scholars', name: 'scholars', component: { template: '<div>scholars</div>' }, meta: { section: 'archive' } },
            { path: '/stats', name: 'stats', component: { template: '<div>stats</div>' }, meta: { section: 'stats' } },
            { path: '/workbench', name: 'workbench', component: { template: '<div>workbench</div>' }, meta: { section: 'workbench' } },
            { path: '/workbench/claims', name: 'claim-status', component: { template: '<div>claims</div>' }, meta: { section: 'workbench' } },
            { path: '/workbench/profile', name: 'profile-manage', component: { template: '<div>profile</div>' }, meta: { section: 'workbench' } },
            { path: '/login', name: 'login', component: { template: '<div>login</div>' }, meta: { section: 'account' } },
            { path: '/docs', name: 'api-docs', component: { template: '<div>docs</div>' }, meta: { section: 'account' } },
        ],
    })
    await router.push(initial)
    await router.isReady()
    return router
}

async function mountHeader(initial = '/') {
    const router = await memoryRouter(initial)
    const wrapper = mount(AppHeader, {
        global: { plugins: [router] },
        attachTo: document.body,
    })
    await nextTick()
    return { wrapper, router }
}

async function mountHost(initial = '/') {
    const router = await memoryRouter(initial)
    const wrapper = mount(Host, {
        global: { plugins: [router] },
        attachTo: document.body,
    })
    await nextTick()
    return { wrapper, router }
}

function press(target: EventTarget, key: string, init: KeyboardEventInit = {}): KeyboardEvent {
    const event = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init })
    target.dispatchEvent(event)
    return event
}

beforeEach(() => {
    useTheme().setTheme('light')
    localStorage.clear()
    document.body.innerHTML = ''
    document.documentElement.removeAttribute('data-theme')
})

afterEach(() => {
    document.body.innerHTML = ''
    useTheme().setTheme('light')
})

afterAll(() => {
    document.body.innerHTML = ''
})

describe('页脚快捷键与顶栏联动攻击性用例', () => {
    it('页脚三个按钮具备完整无障碍说明，分别派发 dial / search / help 自定义事件', async () => {
        const router = await memoryRouter('/')
        const wrapper = mount(AppFooter, { global: { plugins: [router] } })
        const heard: string[] = []
        const listener = (event: Event) => heard.push((event as CustomEvent<string>).detail)
        window.addEventListener('scholaris:shortcut', listener)

        const buttons = wrapper.findAll('.footer-shortcut')
        expect(buttons).toHaveLength(3)
        expect(buttons.map((button) => button.text())).toEqual(['G分区导航', '/检索', '?帮助'])
        expect(buttons[0]!.attributes('title')).toContain('分区导航')
        expect(buttons[1]!.attributes('title')).toContain('检索')
        expect(buttons[2]!.attributes('title')).toContain('帮助')

        for (const button of buttons) await button.trigger('click')
        expect(heard).toEqual(['dial', 'search', 'help'])
        window.removeEventListener('scholaris:shortcut', listener)
        wrapper.unmount()
    })

    it('页脚事件在未挂载顶栏时安全无副作用，不抛异常', async () => {
        const router = await memoryRouter('/')
        const wrapper = mount(AppFooter, { global: { plugins: [router] } })
        await expect(wrapper.get('.footer-shortcut').trigger('click')).resolves.toBeUndefined()
        wrapper.unmount()
    })

    it('页脚「分区导航」打开顶栏分区盘并定位当前分区，「帮助」打开帮助弹窗', async () => {
        const { wrapper } = await mountHost('/stats')
        const footerDial = wrapper.findAll('.footer-shortcut').find((button) => button.text().includes('分区导航'))!
        await footerDial.trigger('click')
        await nextTick()

        const dial = wrapper.get('dialog.dial').element as HTMLDialogElement
        expect(dial.open).toBe(true)
        expect(wrapper.get('.dial a.selected').text()).toContain('统计')
        expect(wrapper.get('.dial-arm').attributes('style')).toContain('rotate: 180deg')

        await wrapper.get('.dial button[aria-label="关闭分区导航"]').trigger('click')
        await nextTick()
        expect(dial.open).toBe(false)

        const footerHelp = wrapper.findAll('.footer-shortcut').find((button) => button.text().includes('帮助'))!
        await footerHelp.trigger('click')
        await nextTick()
        const helpDialog = wrapper.findAll('dialog.shortcut-help').find((dialog) => !dialog.classes().includes('dial'))!
        expect((helpDialog.element as HTMLDialogElement).open).toBe(true)
        wrapper.unmount()
    })

    it('页脚「检索」从其他页面跳回成果检索并聚焦输入框，在首页直接聚焦首页搜索框', async () => {
        const { wrapper, router } = await mountHost('/stats')
        const archiveInput = document.createElement('input')
        archiveInput.id = 'archive-query'
        document.body.appendChild(archiveInput)
        const homeInput = document.createElement('input')
        homeInput.id = 'home-query'
        document.body.appendChild(homeInput)

        const footerSearch = wrapper.findAll('.footer-shortcut').find((button) => button.text().includes('检索'))!
        await footerSearch.trigger('click')
        await flushPromises()
        await nextTick()

        expect(router.currentRoute.value.path).toBe('/archive/outputs')
        expect(document.activeElement).toBe(archiveInput)
        wrapper.unmount()

        archiveInput.remove()
        const home = await mountHost('/')
        const homeSearch = home.wrapper.findAll('.footer-shortcut').find((button) => button.text().includes('检索'))!
        await homeSearch.trigger('click')
        await flushPromises()
        await nextTick()
        expect(home.router.currentRoute.value.path).toBe('/')
        expect(document.activeElement).toBe(homeInput)
        home.wrapper.unmount()
    })
})

describe('分区导航指针与焦点攻击性用例', () => {
    it('点击罗盘打开分区盘，当前为总览时指针为 0° 且首项被选中', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        await nextTick()

        const dial = wrapper.get('dialog.dial').element as HTMLDialogElement
        expect(dial.open).toBe(true)
        expect(wrapper.get('.dial a.selected').text()).toContain('总览')
        expect(wrapper.get('.dial-arm').attributes('style')).toContain('rotate: 0deg')
        expect(document.activeElement).toBe(wrapper.get('.dial a.selected').element)
        wrapper.unmount()
    })

    it('方向键切换分区始终走最短弧：连续左移累计 -90°、-180°、-270°，右移回退到 -180°', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        const dial = wrapper.get('dialog.dial')
        const arm = () => wrapper.get('.dial-arm').attributes('style') ?? ''

        await dial.trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.get('.dial a.selected').text()).toContain('工作台')
        expect(arm()).toContain('-90deg')

        await dial.trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.get('.dial a.selected').text()).toContain('统计')
        expect(arm()).toContain('-180deg')

        await dial.trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.get('.dial a.selected').text()).toContain('档案')
        expect(arm()).toContain('-270deg')

        await dial.trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.get('.dial a.selected').text()).toContain('统计')
        expect(arm()).toContain('-180deg')
        wrapper.unmount()
    })

    it('从总览右移到档案只旋转 +90°，对向跳转两格为 180° 而非绕圈', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        const dial = wrapper.get('dialog.dial')
        const arm = () => wrapper.get('.dial-arm').attributes('style') ?? ''

        await dial.trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.get('.dial a.selected').text()).toContain('档案')
        expect(arm()).toContain('90deg')

        await dial.trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.get('.dial a.selected').text()).toContain('统计')
        expect(arm()).toContain('180deg')

        await dial.trigger('keydown', { key: 'ArrowLeft' })
        await dial.trigger('keydown', { key: 'ArrowLeft' })
        expect(wrapper.get('.dial a.selected').text()).toContain('总览')
        expect(arm()).toContain('0deg')
        wrapper.unmount()
    })

    it('直接聚焦任意分区入口时按最短弧校准指针，不出现 270° 绕行', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        const links = wrapper.findAll('.dial a')

        await links[3]!.trigger('focus')
        expect(wrapper.get('.dial a.selected').text()).toContain('工作台')
        expect(wrapper.get('.dial-arm').attributes('style')).toContain('-90deg')

        await links[0]!.trigger('focus')
        expect(wrapper.get('.dial a.selected').text()).toContain('总览')
        expect(wrapper.get('.dial-arm').attributes('style')).toContain('0deg')
        wrapper.unmount()
    })

    it('点击分区入口后关闭弹窗并完成路由跳转，路由变化也会收起残留弹窗', async () => {
        const { wrapper, router } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        await nextTick()
        const target = wrapper.findAll('.dial a').find((link) => link.text().includes('工作台'))!
        await target.trigger('click')
        await flushPromises()

        expect(router.currentRoute.value.path).toBe('/workbench')
        expect((wrapper.get('dialog.dial').element as HTMLDialogElement).open).toBe(false)

        await wrapper.get('.compass-trigger').trigger('click')
        await router.push('/stats')
        await nextTick()
        expect((wrapper.get('dialog.dial').element as HTMLDialogElement).open).toBe(false)
        wrapper.unmount()
    })
})

describe('全局快捷键与帮助/菜单边界用例', () => {
    it('G / ? / T / / 分别打开分区盘、帮助、切换主题与聚焦检索', async () => {
        const router = await memoryRouter('/')
        const wrapper = mount(AppHeader, { global: { plugins: [router] }, attachTo: document.body })
        await nextTick()
        const homeInput = document.createElement('input')
        homeInput.id = 'home-query'
        document.body.appendChild(homeInput)

        press(document.body, 'g')
        await nextTick()
        expect((wrapper.get('dialog.dial').element as HTMLDialogElement).open).toBe(true)
        await wrapper.get('.dial button[aria-label="关闭分区导航"]').trigger('click')
        await nextTick()

        press(document.body, '?')
        await nextTick()
        const helpDialog = wrapper.findAll('dialog.shortcut-help').find((dialog) => !dialog.classes().includes('dial'))!
        expect((helpDialog.element as HTMLDialogElement).open).toBe(true)
        await helpDialog.get('.atlas-link').trigger('click')
        await nextTick()

        expect(wrapper.get('.theme-button').attributes('aria-label')).toBe('切换暗色模式')
        press(document.body, 't')
        await nextTick()
        expect(document.documentElement.getAttribute('data-theme')).toBe('dark')
        expect(wrapper.get('.theme-button').attributes('aria-label')).toBe('切换亮色模式')

        press(document.body, '/')
        await flushPromises()
        await nextTick()
        expect(document.activeElement).toBe(homeInput)
        wrapper.unmount()
    })

    it('输入框内、可编辑区域、弹窗内、组合键、重复按键、组合输入状态均不触发快捷键', async () => {
        const { wrapper } = await mountHeader('/')
        const input = document.createElement('input')
        const editable = document.createElement('div')
        editable.setAttribute('contenteditable', 'true')
        Object.defineProperty(editable, 'isContentEditable', { configurable: true, value: true })
        const textbox = document.createElement('div')
        textbox.setAttribute('role', 'textbox')
        document.body.append(input, editable, textbox)

        for (const target of [input, editable, textbox]) {
            press(target, 'g')
            press(target, '?')
            press(target, '/')
        }
        press(document.body, 'g', { ctrlKey: true })
        press(document.body, 'g', { metaKey: true })
        press(document.body, 'g', { altKey: true })
        press(document.body, 'g', { repeat: true })
        press(document.body, 'g', { isComposing: true })
        await nextTick()
        await flushPromises()

        expect((wrapper.get('dialog.dial').element as HTMLDialogElement).open).toBe(false)
        expect(wrapper.findAll('dialog.shortcut-help').every((dialog) => !(dialog.element as HTMLDialogElement).open)).toBe(true)
        expect(document.activeElement).not.toBe(input)

        press(document.body, 'g')
        await nextTick()
        const dial = wrapper.get('dialog.dial')
        expect((dial.element as HTMLDialogElement).open).toBe(true)
        press(dial.element, 'g')
        await nextTick()
        // 已在分区盘内时再次按键由弹窗接管，不重复打开帮助或报错
        expect(wrapper.findAll('dialog.shortcut-help').filter((dialog) => (dialog.element as HTMLDialogElement).open)).toHaveLength(1)
        wrapper.unmount()
    })

    it('键盘 / 在非首页会先跳转成果检索再聚焦检索框；在首页不产生额外导航', async () => {
        const { wrapper, router } = await mountHeader('/stats')
        const archiveInput = document.createElement('input')
        archiveInput.id = 'archive-query'
        document.body.appendChild(archiveInput)

        const pushSpy = vi.spyOn(router, 'push')
        press(document.body, '/')
        await flushPromises()
        await nextTick()

        expect(router.currentRoute.value.path).toBe('/archive/outputs')
        expect(pushSpy).toHaveBeenCalledTimes(1)
        expect(document.activeElement).toBe(archiveInput)
        wrapper.unmount()
    })

    it('窄屏菜单打开后焦点进入首个导航项，点击外部或按 Esc 关闭', async () => {
        const { wrapper } = await mountHeader('/')
        const menuButton = wrapper.get('.menu-button')
        await menuButton.trigger('click')
        await nextTick()

        expect(wrapper.get('.primary-nav').classes()).toContain('is-open')
        expect(menuButton.attributes('aria-expanded')).toBe('true')
        expect(document.activeElement?.textContent).toContain('总览')

        document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }))
        await nextTick()
        expect(wrapper.get('.primary-nav').classes()).not.toContain('is-open')
        expect(menuButton.attributes('aria-expanded')).toBe('false')

        await menuButton.trigger('click')
        await nextTick()
        await wrapper.get('.site-header').trigger('keydown', { key: 'Escape' })
        await nextTick()
        expect(wrapper.get('.primary-nav').classes()).not.toContain('is-open')
        expect(document.activeElement).toBe(menuButton.element)
        wrapper.unmount()
    })

    it('帮助弹窗点击遮罩或关闭按钮可关闭，重复关闭不抛异常且恢复页面滚动', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('button[aria-label="键盘与手势帮助"]').trigger('click')
        await nextTick()
        const help = wrapper.findAll('dialog.shortcut-help').find((dialog) => !dialog.classes().includes('dial'))!
        const el = help.element as HTMLDialogElement
        expect(el.open).toBe(true)
        expect(document.body.style.overflow).toBe('hidden')

        await help.trigger('click')
        await nextTick()
        expect(el.open).toBe(false)
        expect(document.body.style.overflow).not.toBe('hidden')

        await wrapper.get('button[aria-label="键盘与手势帮助"]').trigger('click')
        await nextTick()
        expect(el.open).toBe(true)
        await help.get('.atlas-link').trigger('click')
        await help.get('.atlas-link').trigger('click')
        await nextTick()
        expect(el.open).toBe(false)
        expect(document.body.style.overflow).not.toBe('hidden')
        wrapper.unmount()
    })

    it('重复按 G 不会对已打开的分区盘再次调用 showModal 导致异常', async () => {
        const { wrapper } = await mountHeader('/')
        await wrapper.get('.compass-trigger').trigger('click')
        await nextTick()
        const dial = wrapper.get('dialog.dial').element as HTMLDialogElement
        expect(dial.open).toBe(true)

        expect(() => press(document.body, 'g')).not.toThrow()
        await nextTick()
        expect(dial.open).toBe(true)
        expect(wrapper.findAll('dialog.dial')).toHaveLength(1)
        wrapper.unmount()
    })
})