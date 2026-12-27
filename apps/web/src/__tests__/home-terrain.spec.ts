import { flushPromises, mount } from '@vue/test-utils'
import { afterEach, describe, expect, it } from 'vitest'
import { createMemoryHistory, createRouter } from 'vue-router'

import { configureForTest, resetForTest } from '@/api/client'
import type { Envelope, SearchResult } from '@/api/contract'
import { fieldLabel } from '@/api/format'
import TerrainMap from '@/components/TerrainMap.vue'
import { router as appRouter } from '@/router'
import HomeView from '@/views/HomeView.vue'

describe('线上学科中文名与首屏地形', () => {
    afterEach(() => resetForTest())

    it('OpenAlex 26 个学科字段与 4 个大类均有中文名，未知编码仍回退原编码', () => {
        for (let id = 11; id <= 36; id += 1) {
            const code = `OA-F${id}`
            const name = fieldLabel(code)
            expect(name, code).not.toBe(code)
            expect(name.length, code).toBeGreaterThan(1)
        }
        expect(fieldLabel('OA-F11')).toBe('农业与生物科学')
        expect(fieldLabel('OA-F13')).toBe('生物化学、遗传学与分子生物学')
        expect(fieldLabel('OA-F17')).toBe('计算机科学')
        expect(fieldLabel('oa-f20')).toBe('经济学、计量经济学与金融')
        expect(fieldLabel('OA-F30')).toBe('药理学、毒理学与药剂学')
        expect(fieldLabel('OA-F33')).toBe('社会科学')
        expect(fieldLabel('OA-F36')).toBe('健康职业')
        expect(fieldLabel('OA-LIFE')).toBe('生命科学（大类）')
        expect(fieldLabel('OA-PHYS')).toBe('物理科学（大类）')
        expect(fieldLabel('OA-HEALTH')).toBe('健康科学（大类）')
        expect(fieldLabel('OA-SOC')).toBe('社会科学（大类）')
        expect(fieldLabel('OA-SOCIAL')).toBe('社会科学（大类）')
        expect(fieldLabel('0812')).toBe('计算机科学与技术')
        expect(fieldLabel('SYN-F07')).toBe('学科方向 07')
        expect(fieldLabel('UNCLASSIFIED')).toBe('未分类')
        expect(fieldLabel('OA-NEW')).toBe('OA-NEW')
    })

    it('首屏地形按线上分面数据展示中文名与编码，可切换且不再出现演示学科', async () => {
        const wrapper = mount(TerrainMap, {
            props: {
                fields: [
                    { code: 'OA-SOC', name: '社会科学（大类）', count: 41118 },
                    { code: 'OA-PHYS', name: '物理科学（大类）', count: 28583 },
                    { code: 'OA-F33', name: '社会科学', count: 18336 },
                ],
                state: 'ready',
            },
            global: {
                stubs: {
                    TerrainScene: true,
                    RouterLink: { template: '<a class="atlas-link"><slot /></a>' },
                },
            },
        })
        const ruler = wrapper.findAll('.site-ruler button')
        expect(ruler).toHaveLength(3)
        expect(ruler[0]!.text()).toContain('社会科学（大类）')
        expect(ruler[0]!.text()).toContain('OA-SOC')
        expect(ruler[0]!.attributes('title')).toBe('社会科学（大类） · OA-SOC')
        expect(wrapper.get('figcaption').text()).toContain('社会科学（大类）')
        expect(wrapper.text()).not.toContain('计算机科学与技术')

        await ruler[1]!.trigger('click')
        expect(wrapper.get('figcaption').text()).toContain('物理科学（大类）')
        await wrapper.trigger('keydown', { key: 'ArrowRight' })
        expect(wrapper.get('figcaption').text()).toContain('社会科学')
        wrapper.unmount()
    })

    it('加载与失败态使用固定高度占位，不闪现演示学科名', async () => {
        const wrapper = mount(TerrainMap, {
            props: { fields: [], state: 'loading' },
            global: {
                stubs: {
                    TerrainScene: true,
                    RouterLink: { template: '<a class="atlas-link"><slot /></a>' },
                },
            },
        })
        expect(wrapper.find('.terrain--pending').exists()).toBe(true)
        expect(wrapper.text()).toContain('正在读取线上学科')
        expect(wrapper.find('.atlas-link').text()).toContain('检索全部成果')
        expect(wrapper.text()).not.toContain('计算机科学与技术')
        expect(wrapper.text()).not.toContain('数学')
        expect(wrapper.findAll('.terrain-pending-ruler span')).toHaveLength(3)

        await wrapper.setProps({ state: 'error' })
        expect(wrapper.text()).toContain('学科地形暂时读取失败')
        expect(wrapper.text()).toContain('检索全部成果')
        wrapper.unmount()
    })

    it('首页首屏与学科卡取同一份按成果数降序的线上分面，并展示中文名与前 3/前 8 截断', async () => {
        const liveResult: SearchResult = {
            items: [],
            total: 1000,
            page: 1,
            size: 3,
            nextCursor: null,
            effectiveSort: 'recency',
            facets: {
                type: [],
                field: [
                    { value: 'OA-F11', count: 10 },
                    { value: 'UNCLASSIFIED', count: 500 },
                    { value: 'OA-SOC', count: 5000 },
                    { value: 'OA-F33', count: 800 },
                    { value: 'OA-F17', count: 2000 },
                    { value: 'OA-PHYS', count: 3000 },
                ],
                year: [],
                institutionId: [],
            },
        }
        configureForTest({
            base: '',
            trace: () => 'trace-home-fields-sorted',
            fetch: (async () => new Response(JSON.stringify({
                code: 0,
                message: 'ok',
                data: liveResult,
                traceId: 'trace-home-fields-sorted',
            } satisfies Envelope<SearchResult>), {
                status: 200,
                headers: { 'Content-Type': 'application/json' },
            })) as typeof fetch,
        })
        const memory = createRouter({ history: createMemoryHistory(), routes: appRouter.options.routes })
        const home = mount(HomeView, {
            global: {
                plugins: [memory],
                stubs: {
                    TerrainMap: {
                        props: ['fields', 'state'],
                        template: '<div class="terrain-stub">{{ fields.map((f) => `${f.name}:${f.code}`).join("|") }}</div>',
                    },
                },
            },
        })
        await flushPromises()

        expect(home.get('.terrain-stub').text()).toBe(
            '社会科学（大类）:OA-SOC|物理科学（大类）:OA-PHYS|计算机科学:OA-F17',
        )
        expect(home.findAll('.hm-field-bars li')).toHaveLength(5)
        expect(home.text()).not.toContain('UNCLASSIFIED')
        const cards = home.findAll('.discipline-grid a.discipline-card')
        expect(cards).toHaveLength(5)
        expect(cards[0]!.text()).toContain('社会科学（大类）')
        expect(cards[0]!.attributes('href')).toContain('field=OA-SOC')
        expect(cards[1]!.text()).toContain('物理科学（大类）')
        expect(home.findAll('.hm-metric-link')[1]!.text()).toContain('5')
        home.unmount()
    })
})