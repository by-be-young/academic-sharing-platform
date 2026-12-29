import { flushPromises, mount } from '@vue/test-utils'
import { createMemoryHistory, createRouter } from 'vue-router'
import { afterEach, describe, expect, it, vi } from 'vitest'

import { configureForTest, resetForTest, session } from '@/api/client'
import type { Envelope, ScholarCard, ScholarPortal } from '@/api/contract'
import OutputView from '@/views/OutputView.vue'
import ScholarView from '@/views/ScholarView.vue'
import ScholarsView from '@/views/ScholarsView.vue'

function respond(handler: (url: string) => { status: number; body: unknown }): void {
    configureForTest({
        base: '',
        trace: () => 'trace-detail',
        fetch: (async (input: RequestInfo | URL) => {
            const { status, body } = handler(String(input))
            return new Response(JSON.stringify(body), {
                status,
                headers: { 'Content-Type': 'application/json' },
            })
        }) as typeof fetch,
    })
}

function envelope<T>(data: T): Envelope<T> {
    return { code: 0, message: 'ok', data, traceId: 'trace-detail' }
}

const portal: ScholarPortal = {
    scholar: { id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed', orcid: null },
    researchFields: null,
    outputCounts: { paper: 3, patent: 1, project: 0, award: 0 },
    panelStatus: {
        researchFields: { state: 'unavailable', dataAsOf: null },
        outputCounts: { state: 'ready', dataAsOf: '2026-12-07T10:00:00Z' },
    },
    version: 1,
}

/** 命名路由与正式路由一致；子页面跳转都走规范路径 /archive/*。 */
function routerAt(path: string) {
    const router = createRouter({
        history: createMemoryHistory(),
        routes: [
            { path: '/archive/scholars', name: 'scholars', component: ScholarsView },
            { path: '/archive/scholars/:id', name: 'scholar-detail', component: ScholarView },
            { path: '/archive/scholars/:id/claim', name: 'claim', component: { template: '<div />' } },
            { path: '/archive/outputs', name: 'search', component: { template: '<div />' } },
            { path: '/archive/outputs/:id', name: 'output-detail', component: OutputView },
            { path: '/workbench/profile', name: 'profile-manage', component: { template: '<div />' } },
            { path: '/login', name: 'login', component: { template: '<div />' } },
        ],
    })
    router.push(path)
    return router
}

async function settle(wrapper: ReturnType<typeof mount>): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, 0))
    await flushPromises()
    await wrapper.vm.$nextTick()
}

describe('页面 03 门户：局部失败', () => {
    afterEach(() => resetForTest())

    it('同名学者按机构区分，点击第二张卡进入对应门户', async () => {
        const items = ['样本机构11', '样本机构12'].map((name, i) =>
            ({ id: String(i + 1), name: '林一', institutionNames: [name], claimState: i ? 'unclaimed' : 'claimed' }))
        respond(url => ({ status: 200, body: envelope({
            items: new URL(url, 'https://gateway.invalid').searchParams.get('q') === '林一' ? items : [],
            total: 2, page: 1, size: 20,
        }) }))
        const router = routerAt('/archive/scholars')
        await router.isReady()
        const wrapper = mount(ScholarsView, { global: { plugins: [router] } })
        await wrapper.get('#scholar-query').setValue('林一')
        await wrapper.get('form').trigger('submit')
        await settle(wrapper)
        const cards = wrapper.findAll('.arc-scholar')
        expect(cards).toHaveLength(2)
        expect(cards[0]!.text()).toContain('样本机构11')
        expect(cards[1]!.text()).toContain('样本机构12')
        expect(cards[0]!.text()).toContain('已认领')
        expect(cards[1]!.text()).toContain('未认领')
        await cards[1]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.path).toBe('/archive/scholars/2')
    })

    it('学者目录无关键词时只展示最近成果作者速览，不自动填入默认姓名发起检索', async () => {
        const requested: string[] = []
        respond(url => {
            requested.push(url)
            const parsed = new URL(url, 'https://gateway.invalid')
            if (parsed.pathname === '/api/v1/search/outputs') {
                return {
                    status: 200,
                    body: envelope({
                        items: [{
                            id: 'o1',
                            type: 'paper',
                            title: '样本成果',
                            authors: [
                                { id: 's1', name: '甲作者', institutionNames: [], claimState: 'unclaimed' },
                                { id: 's2', name: '乙作者', institutionNames: [], claimState: 'claimed' },
                            ],
                            relatedDate: { value: null, precision: 'unknown' },
                            citationCount: null,
                        }],
                        total: 1, page: 1, size: 8,
                    }),
                }
            }
            return {
                status: 200,
                body: envelope({
                    items: [{ id: 's1', name: '甲作者', institutionNames: ['样本机构'], claimState: 'unclaimed' }],
                    total: 1, page: 1, size: 20,
                }),
            }
        })
        const router = routerAt('/archive/scholars')
        await router.isReady()
        const wrapper = mount(ScholarsView, { global: { plugins: [router] } })
        await settle(wrapper)
        await settle(wrapper)

        expect(router.currentRoute.value.query.q).toBeUndefined()
        expect(wrapper.findAll('.arc-author-chip')).toHaveLength(2)
        expect(wrapper.get('.arc-author-strip').text()).toContain('乙作者')
        expect(requested.some(url => url.includes('/search/scholars') && url.includes('q='))).toBe(false)
        expect(wrapper.get<HTMLInputElement>('#scholar-query').element.value).toBe('')
        await wrapper.findAll('.arc-author-chip')[0]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query.q).toBe('甲作者')
        expect(wrapper.findAll('.arc-scholar')).toHaveLength(1)
    })

    it('研究领域不可用时仅该板块降级，成果计数照常展示', async () => {
        respond(url => url.includes('/timeline')
            ? { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            : ({ status: 200, body: envelope(portal) }))
        const router = routerAt('/archive/scholars/900001')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('林一')
        expect(wrapper.text()).toContain('该板块暂时不可用')
        expect(wrapper.text()).toContain('成果计数')
        expect(wrapper.text()).toContain('3')
        expect(wrapper.text()).not.toContain('门户暂时不可用')
        expect(wrapper.find('.ring-gauge').exists()).toBe(true)
        expect(wrapper.find('.arc-profile-fields').exists()).toBe(false)
    })

    it('研究领域按中文名展示，链接仍传原始学科编码', async () => {
        respond(url => url.includes('/timeline')
            ? { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            : {
                status: 200,
                body: envelope({
                    ...portal,
                    researchFields: ['OA-F17', 'OA-SOC', 'SYN-F03'],
                    panelStatus: {
                        ...portal.panelStatus,
                        researchFields: { state: 'ready', dataAsOf: '2026-12-16T00:00:00Z' },
                    },
                }),
            })
        const router = routerAt('/archive/scholars/900001')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        const chips = wrapper.findAll('.arc-profile-fields .arc-profile-chip')
        expect(chips).toHaveLength(3)
        expect(chips[0]!.text()).toContain('计算机科学')
        expect(chips[0]!.attributes('title')).toBe('计算机科学 · OA-F17')
        expect(chips[0]!.attributes('href')).toContain('field=OA-F17')
        expect(chips[1]!.text()).toContain('社会科学（大类）')
        expect(chips[2]!.text()).toContain('学科方向 03')
        expect(wrapper.text()).not.toContain('OA-F17')
    })

    it('门户不存在时显示未找到，不显示空壳档案', async () => {
        respond(() => ({ status: 404, body: { code: 40401, message: 'Scholar not found', details: [], traceId: 'trace-404' } }))
        const router = routerAt('/archive/scholars/9999')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('未找到该学者档案')
    })

    it('合作者分段按需读取，满页时可加载更多并去重', async () => {
        const requests: string[] = []
        const people: ScholarCard[] = Array.from({ length: 21 }, (_, index) => ({
            id: `c${index + 1}`,
            name: `合作者${index + 1}`,
            institutionNames: ['样本大学'],
            claimState: index % 2 ? 'unclaimed' : 'claimed',
        }))
        respond(url => {
            requests.push(url)
            if (url.includes('/coauthors')) {
                const page = Number(new URL(url, 'https://gateway.invalid').searchParams.get('page'))
                const items = page === 1 ? people.slice(0, 20) : [people[20]!, people[0]!]
                return { status: 200, body: envelope(items) }
            }
            if (url.includes('/timeline')) return { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            return { status: 200, body: envelope(portal) }
        })
        const router = routerAt('/archive/scholars/900001?tab=coauthors')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.findAll('.arc-coauthor')).toHaveLength(20)
        expect(requests.some((url) => url.includes('/timeline'))).toBe(false)
        await wrapper.findAll('button').find((button) => button.text().includes('加载更多'))!.trigger('click')
        await settle(wrapper)
        const list = wrapper.findAll('.arc-coauthor')
        expect(list).toHaveLength(21)
        expect(wrapper.text()).toContain('合作者21')
        expect(wrapper.findAll('button').some((button) => button.text().includes('加载更多'))).toBe(false)
    })

    it('管理员未获当前学者授权时隐藏维护和完善度，即使 URL 指定完善度也不请求', async () => {
        session.set('token', 'csrf', { accountId: '1', username: 'admin', scholarId: '2', permissions: ['data:govern'] })
        const calls: string[] = []
        respond(url => {
            calls.push(url)
            if (url.includes('/timeline')) return { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            return { status: 200, body: envelope(portal) }
        })
        const router = routerAt('/archive/scholars/900001?tab=completeness')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)
        expect(wrapper.find('.arc-profile-tabs').exists()).toBe(true)
        expect(wrapper.text()).not.toContain('维护门户')
        expect(wrapper.text()).not.toContain('完善度')
        expect(calls.some(url => url.includes('/completeness'))).toBe(false)
        wrapper.unmount()
    })

    it('完善度分段：登录后可查看，缺失项以时间轴展示', async () => {
        session.set('token', 'csrf', { accountId: '1', username: 'owner', scholarId: '900001', permissions: [] })
        respond(url => {
            if (url.includes('/completeness')) {
                return {
                    status: 200,
                    body: envelope({
                        scholarId: '900001',
                        missingItems: [
                            { kind: 'missingField', field: 'orcid', targetId: null },
                            { kind: 'unlinkedOutput', field: null, targetId: '900002' },
                            { kind: 'missingSource', field: null, targetId: '900003' },
                        ],
                    }),
                }
            }
            if (url.includes('/timeline')) return { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            return { status: 200, body: envelope(portal) }
        })
        const router = routerAt('/archive/scholars/900001?tab=completeness')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('维护门户')
        const tiles = wrapper.get('.arc-completeness-tiles')
        expect(tiles.text()).toContain('缺失字段')
        expect(tiles.text()).toContain('未关联成果')
        expect(tiles.findAll('strong').map((node) => node.text())).toEqual(['1', '1', '1'])
        expect(wrapper.text()).toContain('ORCID')
        expect(wrapper.text()).toContain('成果 #900002')
        expect(wrapper.find('.timeline-rail').exists()).toBe(true)
    })

    it('完善度分段：未登录时显示登录入口', async () => {
        respond(url => {
            if (url.includes('/completeness')) {
                return { status: 401, body: { code: 40101, message: 'Unauthorized', details: [], traceId: 'trace-401' } }
            }
            if (url.includes('/timeline')) return { status: 200, body: envelope({ items: [], page: 1, size: 20, total: 0 }) }
            return { status: 200, body: envelope(portal) }
        })
        const router = routerAt('/archive/scholars/900001?tab=completeness')
        await router.isReady()
        const wrapper = mount(ScholarView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('登录后可查看完善度')
        const login = wrapper.findAll('a').find((anchor) => anchor.text().includes('登录账号'))
        expect(login?.attributes('href')).toBe('/login')
    })
})

describe('页面 04 成果详情：权限与局部失败', () => {
    afterEach(() => resetForTest())

    it('非公开成果返回 403 时整页无权限，不渲染正文', async () => {
        respond(() => ({ status: 403, body: { code: 40301, message: 'Output access denied', details: [], traceId: 'trace-403' } }))
        const router = routerAt('/archive/outputs/900005')
        await router.isReady()
        const wrapper = mount(OutputView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('无权查看这项成果')
        expect(wrapper.text()).not.toContain('来源追溯')
    })

    it('关键词链接带检索范围 keyword，点击后按关键词/摘要检索', async () => {
        respond((url) => {
            if (url.includes('/related')) return { status: 200, body: envelope({ items: [], total: 0 }) }
            if (url.includes('/source-completeness')) {
                return { status: 200, body: envelope({ sourceCount: 0, registeredSourceCount: 0, missingFields: [], ruleVersion: 'SRC-COMP-1' }) }
            }
            if (url.includes('/supplement')) {
                return { status: 200, body: envelope({ generated: false, questions: [], contributions: [], links: [] }) }
            }
            return {
                status: 200,
                body: envelope({
                    summary: {
                        id: '900002', type: 'paper', title: 'SYNTHETIC 关键词跳转样例',
                        authors: [{ id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
                        relatedDate: { value: '2024', precision: 'year' }, citationCount: 1,
                    },
                    abstract: '关键词跳转样例摘要。',
                    sources: [{ sourceId: '900402', url: 'https://example.org/2', collectedAt: '2026-11-12T02:00:00Z' }],
                    typeDetails: { type: 'paper', doi: null, venue: null, keywords: ['digital activism', '自由表达'], citationCount: 1 },
                    authorships: [{ scholarId: '900001', name: '林一', authorOrder: 1, role: null, institutionIds: ['900101'] }],
                    institutions: [{ id: '900101', name: '示例大学' }],
                    fields: ['0812'],
                    keywords: ['digital activism', '自由表达'],
                    relatedOutputs: [],
                }),
            }
        })
        const router = routerAt('/archive/outputs/900002')
        await router.isReady()
        const wrapper = mount(OutputView, { global: { plugins: [router] } })
        await settle(wrapper)

        const anchors = wrapper.findAll('a.arc-keyword')
        expect(anchors).toHaveLength(2)
        const target = new URL(anchors[0]!.attributes('href')!, 'https://example.invalid')
        expect(target.pathname).toBe('/archive/outputs')
        expect(target.searchParams.get('q')).toBe('digital activism')
        expect(target.searchParams.get('searchIn')).toBe('keyword')
        await anchors[0]!.trigger('click')
        await settle(wrapper)
        expect(router.currentRoute.value.query).toMatchObject({ q: 'digital activism', searchIn: 'keyword' })
    })

    it.each(['成功', '空字段', '失败'])('补充信息%s时正文、引用及来源独立可用', async (scenario) => {
        const writeText = vi.fn().mockResolvedValueOnce(undefined).mockRejectedValueOnce(new Error('denied'))
        vi.spyOn(window, 'navigator', 'get').mockReturnValue(
            Object.assign(Object.create(navigator), { clipboard: { writeText } }),
        )
        respond((url) => {
            if (url === '/api/v1/outputs/900001/supplement') {
                if (scenario === '失败') return { status: 500, body: { code: 50001, message: 'failed' } }
                const generated = scenario === '成功'
                return { status: 200, body: envelope({ generated, questions: [],
                    contributions: generated ? ['方法说明'] : [],
                    links: generated ? [{ kind: 'source', url: 'https://example.org/source' },
                        { kind: 'code', url: 'javascript:alert(1)' }] : [] }) }
            }
            if (url.includes('/related')) {
                return { status: 500, body: { code: 50001, message: 'related failed', details: [], traceId: 'trace-500' } }
            }
            if (url.includes('/source-completeness')) {
                return { status: 200, body: envelope({ sourceCount: 1, registeredSourceCount: 0, missingFields: [], ruleVersion: 'SRC-COMP-1' }) }
            }
            return {
                status: 200,
                body: envelope({
                    summary: {
                        id: '900001', type: 'paper', title: 'SYNTHETIC 学术成果平台的数据治理方法研究',
                        authors: [{ id: '900001', name: '林一', institutionNames: ['示例大学'], claimState: 'claimed' }],
                        relatedDate: { value: '2024', precision: 'year' }, citationCount: 12,
                    },
                    abstract: '提出一套可追溯治理方法。',
                    sources: [{ sourceId: '900401', url: 'https://example.org/1', collectedAt: '2026-11-12T02:00:00Z' }],
                    typeDetails: { type: 'paper', doi: null, venue: null, keywords: [], citationCount: 12 },
                    authorships: [{ scholarId: '900001', name: '林一', authorOrder: 1, role: null, institutionIds: ['900101'] }],
                    institutions: [{ id: '900101', name: '示例大学' }],
                    fields: ['0812'],
                    keywords: [],
                    relatedOutputs: [],
                }),
            }
        })
        const router = routerAt('/archive/outputs/900001')
        await router.isReady()
        const wrapper = mount(OutputView, { global: { plugins: [router] } })
        await settle(wrapper)

        expect(wrapper.text()).toContain('学术成果平台的数据治理方法研究')
        expect(wrapper.text()).toContain('计算机科学与技术')
        expect(wrapper.text()).not.toContain('0812')
        expect(wrapper.text()).toContain('来源追溯')
        expect(wrapper.find('.arc-record-panel.dark-panel').exists()).toBe(true)
        expect(wrapper.findAll('.arc-fold').length).toBeGreaterThanOrEqual(5)
        const notice = wrapper.get('.notice').text().replace(/\s+/g, '')
        for (const label of ['已挂接1条来源', '已准入0条', '缺失字段：无', 'SRC-COMP-1', '不是学术质量评分']) {
            expect(notice).toContain(label)
        }
        expect(wrapper.text()).toContain('相关成果暂时无法读取')
        const panel = wrapper.get('.supplement')
        if (scenario === '成功') {
            expect(panel.text()).toContain('自动生成')
            expect(panel.text()).toContain('方法说明')
            expect(panel.findAll('a')).toHaveLength(1)
            expect(panel.get('a').attributes('href')).toBe('https://example.org/source')
        } else {
            expect(panel.text()).toContain(scenario === '失败' ? '暂时无法读取' : '暂无补充信息')
            expect(panel.text()).not.toContain('自动生成')
        }
        const copy = wrapper.get('.record-body button')
        await copy.trigger('click')
        await settle(wrapper)
        expect(writeText).toHaveBeenCalledWith(expect.stringMatching(/合成样例.*林一.*数据治理方法研究.*2024.*900001/))
        expect(wrapper.text()).toContain('引用已复制')
        await copy.trigger('click')
        await settle(wrapper)
        expect(wrapper.text()).toContain('复制失败')
    })
})