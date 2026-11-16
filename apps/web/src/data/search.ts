/**
 * 成果检索页静态样例数据与类型定义。
 *
 * 用途：契约 `contracts/openapi/search.openapi.json` 尚未合入本分支，
 *       按 apps/AGENTS.md「契约与生成客户端落地前保留明确静态样例，不假造接口」，
 *       本文件提供**带明显样例标记**的数据，字段名严格按契约 c1 口径（camelCase）。
 *
 * 契约口径来源：对接记录 §1（type=paper/patent/project/award、year、citationCount、
 *   fields[].id+name、nextCursor、data.facets）与视觉规范 v2.0。
 */

/** 成果类型枚举（契约口径；中文名见 TYPE_LABEL） */
export type OutputType = 'paper' | 'patent' | 'project' | 'award'

export const TYPE_LABEL: Record<OutputType, string> = {
    paper: '论文',
    patent: '专利',
    project: '项目',
    award: '获奖',
}

/** 单字方块（v2.0 §7.3 分类项） */
export const TYPE_GLYPH: Record<OutputType, string> = {
    paper: '论',
    patent: '专',
    project: '项',
    award: '奖',
}

export type SortMode = 'relevance' | 'citations' | 'recency'
export type ViewMode = 'grid' | 'list'

/** 检索结果条目（列表/卡片共用；`any` 一律禁止） */
export interface OutputItem {
    id: string
    title: string
    type: OutputType
    year: number | null
    /** 作者名（按署名顺序） */
    authors: string[]
    /** 作者所属机构 {id,name}，与学者当前机构不同概念（对接记录 §1 第 2 条） */
    institutions: Array<{ id: string; name: string }>
    /** 学科领域 {id,name}；不默认 id 等同学科代码 */
    fields: Array<{ id: string; name: string }>
    venue: string | null
    citationCount: number | null
    /** 来源追溯（结构化字段；缺失即为空） */
    sourceCode: string | null
    sourceUrl: string | null
    fetchedAt: string | null
    /** 未查看状态（NEW 角标依据；接口字段待确认，样例中为 true/false） */
    isUnread: boolean
}

/** 分面计数（`data.facets`） */
export interface Facets {
    type: Record<OutputType, number>
    field: Array<{ id: string; name: string; count: number }>
    institution: Array<{ id: string; name: string; count: number }>
    year: Array<{ year: number; count: number }>
}

/** 统一响应体（仅取本页所需字段；`traceId` 用于失败态展示） */
export interface SearchResponse {
    code: number
    message: string
    traceId: string
    data: {
        items: OutputItem[]
        pagination: { total: number; page: number; size: number; nextCursor: string | null }
        facets: Facets
    }
}

/** 著录完整度所需的 6 项必填元数据（D5=A 裁决口径） */
const COMPLETENESS_KEYS = ['title', 'authors', 'institutions', 'year', 'type', 'sourceCode'] as const

/**
 * 计算著录完整度（D5=A）：6 项必填元数据中已填项占比。
 * 纯前端计算，不依赖接口新增字段。
 */
export function buildCompleteness(item: OutputItem): number {
    const filled = COMPLETENESS_KEYS.filter((key) => {
        const value = item[key]
        if (Array.isArray(value)) return value.length > 0
        return value !== null && value !== ''
    }).length
    return Math.round((filled / COMPLETENESS_KEYS.length) * 100)
}

/** 样例标记：所有样例标题统一前缀，便于肉眼与机器识别（避免误入正式数据判定） */
const SAMPLE_PREFIX = '［样例］'

function makeItem(seed: Omit<OutputItem, 'title' | 'isUnread'> & { title: string; isUnread?: boolean }): OutputItem {
    return { ...seed, title: SAMPLE_PREFIX + seed.title, isUnread: seed.isUnread ?? false }
}

/** 静态样例条目（8 条，覆盖 4 类型与不同完整度） */
export const SAMPLE_ITEMS: OutputItem[] = [
    makeItem({
        id: 'out-0001',
        title: '低维材料界面电荷转移机制研究',
        type: 'paper',
        year: 2026,
        authors: ['张某某', '李某某'],
        institutions: [{ id: 'inst-buaa', name: '北京航空航天大学' }],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        venue: '物理学报',
        citationCount: 128,
        sourceCode: 'openalex',
        sourceUrl: 'https://example.org/out-0001',
        fetchedAt: '2026-10-20T03:12:00Z',
        isUnread: true,
    }),
    makeItem({
        id: 'out-0002',
        title: '城市热岛效应的多尺度观测方法',
        type: 'paper',
        year: 2026,
        authors: ['王某某'],
        institutions: [{ id: 'inst-buaa', name: '北京航空航天大学' }],
        fields: [{ id: 'f-0813', name: '建筑学' }],
        venue: '城市规划学刊',
        citationCount: 87,
        sourceCode: 'crossref',
        sourceUrl: 'https://example.org/out-0002',
        fetchedAt: '2026-10-21T05:00:00Z',
        isUnread: true,
    }),
    makeItem({
        id: 'out-0003',
        title: '一种面向异构数据的索引构建装置',
        type: 'patent',
        year: 2025,
        authors: ['赵某某'],
        institutions: [{ id: 'inst-tsinghua', name: '清华大学' }],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        venue: null,
        citationCount: null,
        sourceCode: 'patent-office',
        sourceUrl: null,
        fetchedAt: '2026-09-11T02:30:00Z',
        isUnread: false,
    }),
    makeItem({
        id: 'out-0004',
        title: '面向科研数据共享的分布式协议研究',
        type: 'project',
        year: 2026,
        authors: ['陈某某', '刘某某'],
        institutions: [{ id: 'inst-buaa', name: '北京航空航天大学' }],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        venue: null,
        citationCount: null,
        sourceCode: 'nsfc',
        sourceUrl: 'https://example.org/out-0004',
        fetchedAt: '2026-10-02T08:45:00Z',
        isUnread: true,
    }),
    makeItem({
        id: 'out-0005',
        title: '区域创新投入与产出效率评估',
        type: 'paper',
        year: 2025,
        authors: ['孙某某'],
        institutions: [{ id: 'inst-tsinghua', name: '清华大学' }],
        fields: [{ id: 'f-1201', name: '管理科学与工程' }],
        venue: '科研管理',
        citationCount: 42,
        sourceCode: 'openalex',
        sourceUrl: 'https://example.org/out-0005',
        fetchedAt: '2026-08-30T11:20:00Z',
        isUnread: false,
    }),
    makeItem({
        id: 'out-0006',
        title: '高性能计算平台资源调度优化方法',
        type: 'paper',
        year: 2024,
        authors: ['周某某', '吴某某', '郑某某'],
        institutions: [{ id: 'inst-buaa', name: '北京航空航天大学' }],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        venue: '计算机学报',
        citationCount: 231,
        sourceCode: 'dblp',
        sourceUrl: 'https://example.org/out-0006',
        fetchedAt: '2026-07-15T09:00:00Z',
        isUnread: false,
    }),
    makeItem({
        id: 'out-0007',
        title: '面向材料基因工程的数据库关键技术',
        type: 'award',
        year: 2025,
        authors: ['钱某某'],
        institutions: [{ id: 'inst-cas', name: '中国科学院' }],
        fields: [{ id: 'f-0805', name: '材料科学与工程' }],
        venue: null,
        citationCount: null,
        sourceCode: null,
        sourceUrl: null,
        fetchedAt: null,
        isUnread: false,
    }),
    makeItem({
        id: 'out-0008',
        title: '多源学术成果去重与消歧算法',
        type: 'paper',
        year: 2026,
        authors: ['冯某某'],
        institutions: [],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        venue: null,
        citationCount: 15,
        sourceCode: null,
        sourceUrl: null,
        fetchedAt: null,
        isUnread: true,
    }),
]

/**
 * 由样例条目即时统计分面计数。
 *
 * 为什么不再写死：写死的计数与条目必然漂移（曾出现「论文 4 条、实际 5 条」与
 * 「全部 7 条、实际 8 条」）。契约要求分面计数与结果集一致（SPEC-SRCH-002 §2.2 C），
 * 故样例侧也按条目实时统计。
 */
function buildFacetsFrom(items: OutputItem[]): Facets {
    const type: Record<OutputType, number> = { paper: 0, patent: 0, project: 0, award: 0 }
    const fieldMap = new Map<string, { id: string; name: string; count: number }>()
    const instMap = new Map<string, { id: string; name: string; count: number }>()
    const yearMap = new Map<number, number>()

    for (const item of items) {
        type[item.type] += 1
        for (const f of item.fields) {
            const hit = fieldMap.get(f.id) ?? { id: f.id, name: f.name, count: 0 }
            hit.count += 1
            fieldMap.set(f.id, hit)
        }
        for (const i of item.institutions) {
            const hit = instMap.get(i.id) ?? { id: i.id, name: i.name, count: 0 }
            hit.count += 1
            instMap.set(i.id, hit)
        }
        if (item.year !== null) yearMap.set(item.year, (yearMap.get(item.year) ?? 0) + 1)
    }

    return {
        type,
        field: [...fieldMap.values()].sort((a, b) => b.count - a.count),
        institution: [...instMap.values()].sort((a, b) => b.count - a.count),
        year: [...yearMap.entries()].map(([year, count]) => ({ year, count })).sort((a, b) => b.year - a.year),
    }
}

/** 样例分面计数：由 `SAMPLE_ITEMS` 实时统计，保证与结果集一致 */
export const SAMPLE_FACETS: Facets = buildFacetsFrom(SAMPLE_ITEMS)
