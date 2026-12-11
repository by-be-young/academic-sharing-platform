import { describe, expect, it } from 'vitest'
import { nextOutputPage, outputSelection, scholarSelection } from '../../src/api/searchQuery'
import { localReturn, publicExternalUrl } from '../../src/api/display'

describe('检索 URL 与分页', () => {
    it('恢复成果筛选、排序和分页，并保留真实的多选含义', () => {
        expect(outputSelection({ q: '成果', type: ['paper', 'award', 'paper'], field: ['0812', '0802'],
            inst: ['11', '12'], sort: 'recency', yearFrom: '2024', yearTo: '2026', page: '2' }))
            .toMatchObject({ state: 'ready', query: { q: '成果', type: ['paper', 'award'], field: ['0812', '0802'],
                institutionId: ['11', '12'], page: 2, yearFrom: 2024, yearTo: 2026, sort: 'recency' } })
    })

    it('区分初始页、非法区间与游标模式', () => {
        expect(outputSelection({})).toEqual({ state: 'idle' })
        expect(outputSelection({ yearFrom: '2025', yearTo: '2024' })).toEqual({ state: 'invalid' })
        expect(outputSelection({ q: '成果', page: '2', cursor: 'opaque' })).toEqual({ state: 'invalid' })
        expect(outputSelection({ q: '成果', cursor: 'opaque' })).toMatchObject({ state: 'ready', query: { cursor: 'opaque' } })
        expect(outputSelection({ q: '成果', institutionId: '11', sort: 'unknown' }))
            .toMatchObject({ state: 'ready', query: { institutionId: ['11'], sort: 'unknown' } })
    })

    it('根据实际返回页与窗口决定何时切换游标', () => {
        const response = { items: [], total: 12000, page: 499, size: 20, nextCursor: 'next',
            effectiveSort: 'relevance' as const, facets: { type: [], year: [], field: [], institutionId: [] } }
        expect(nextOutputPage(response)).toEqual({ page: '500' })
        expect(nextOutputPage({ ...response, page: 500 })).toEqual({ cursor: 'next' })
        expect(nextOutputPage({ ...response, page: null, nextCursor: null })).toBeUndefined()
    })

    it('学者检索使用姓名和页码，不把响应游标变成请求参数', () => {
        expect(scholarSelection({ q: '', field: '08' })).toEqual({ state: 'idle' })
        expect(scholarSelection({ q: '陈', inst: ['11', '12'], sort: 'name', page: '2', cursor: 'old' }))
            .toEqual({ state: 'ready', query: { q: '陈', institutionId: ['11', '12'], field: [], sort: 'name',
                page: 2, size: 20, facets: ['field', 'institutionId'] } })
    })

    it('站内返回与可打开的来源链接使用各自约束', () => {
        expect(localReturn('/search?q=原条件&page=2', '/')).toBe('/search?q=原条件&page=2')
        expect(localReturn('//other.invalid/path', '/')).toBe('/')
        expect(publicExternalUrl('javascript:alert(1)')).toBeNull()
        expect(publicExternalUrl('https://example.org/archive')).toBe('https://example.org/archive')
    })
})
