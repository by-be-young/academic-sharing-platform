/**
 * 成果检索页静态样例数据与类型定义。
 *
 * **状态说明（C1-07）**：页面 01～04 已改为消费 `src/api/contract.ts`（口径为 `contracts/openapi/*.yaml`），
 * 本文件只服务于尚未接入接口的静态演示页（05～10），不得再作为页面 01～04 的字段依据。
 *
 * **字段口径以契约为唯一事实源**：
 *   `contracts/schemas/api-common.schema.json` @ 83c452d（$defs: Output / Author / EntityRef /
 *   FacetBucket / PageMeta / SearchResult / SearchResultResponse）。
 *
 * 契约硬约束（`additionalProperties: false`，多一个字段即违约）：
 *   - `Output` 只有：id、type、title、year、authors[]、fields[]、citationCount、abstract、sourceUrls；
 *     **没有** venue / keywords / doi / 顶层 institutions / isUnread / sourceCode。
 *   - `authors` 是对象数组（Author），机构挂在 `authors[].institutions`（EntityRef）。
 *   - `facets` 四个数组，元素是 `FacetBucket{value,count}`（value 为字符串，year 亦然）。
 *   - `SearchResult.effectiveSort` 必填：服务端回执实际生效排序（非法 sort 回退后以它为准）。
 *   - `PageMeta.page` 在游标模式下为 null。
 *
 * 数据为**带「［样例］」前缀**的静态样例，契约尚未合入主干（apps/AGENTS 允许明确标注的静态样例）。
 */

/** 成果类型枚举（契约 enum） */
export type OutputType = 'paper' | 'patent' | 'project' | 'award'

export const TYPE_LABEL: Record<OutputType, string> = {
    paper: '论文',
    patent: '专利',
    project: '项目',
    award: '获奖',
}

export const TYPE_GLYPH: Record<OutputType, string> = {
    paper: '论',
    patent: '专',
    project: '项',
    award: '奖',
}

export type SortMode = 'relevance' | 'citations' | 'recency'
export type ViewMode = 'grid' | 'list'

/** EntityRef：不透明 ASCII 标识 + 名称（D-01：客户端不解析 id 结构） */
export interface EntityRef {
    id: string
    name: string
}

/** Author：契约 required = scholarId、name、claimed、institutions */
export interface Author {
    scholarId: string
    name: string
    claimed: boolean
    institutions: EntityRef[]
    authorOrder?: number | null
    role?: 'author' | 'inventor' | 'leader' | 'winner'
    affiliationRaw?: string | null
}

/** Output：严格对齐契约，不得增删字段 */
export interface OutputItem {
    id: string
    type: OutputType
    title: string
    year: number | null
    authors: Author[]
    fields: EntityRef[]
    citationCount: number | null
    abstract: string | null
    sourceUrls: string[]
}

/** FacetBucket：契约 v1.5 只有 value + count，不含显示名；名称由结果集反查补偿。 */
export interface FacetBucket {
    value: string
    count: number
}

export interface Facets {
    type: FacetBucket[]
    field: FacetBucket[]
    year: FacetBucket[]
    institution: FacetBucket[]
}

/** PageMeta：page 在游标模式为 null；size 上限 100 */
export interface PageMeta {
    page: number | null
    size: number
    total: number
    nextCursor: string | null
}

export interface SearchResult {
    items: OutputItem[]
    pagination: PageMeta
    effectiveSort: SortMode
    facets: Facets
}

export interface SearchResponse {
    code: number
    message: string
    data: SearchResult
    traceId: string
}

/**
 * 著录完整度（D5=A 裁决）：6 项必填元数据中已填项占比。
 *
 * 口径按契约可用字段落定：标题、作者、机构（authors[].institutions）、年份、类型、来源链接。
 * 纯前端计算，不依赖接口新增字段。
 */
export function buildCompleteness(item: OutputItem): number {
    const hasAuthors = item.authors.length > 0
    const hasInstitutions = item.authors.some((a) => a.institutions.length > 0)
    const checks: boolean[] = [
        item.title !== '',
        hasAuthors,
        hasInstitutions,
        item.year !== null,
        item.type !== undefined,
        item.sourceUrls.length > 0,
    ]
    const filled = checks.filter(Boolean).length
    return Math.round((filled / checks.length) * 100)
}

/** 作者名列表（卡片/行副标题用） */
export function authorNames(item: OutputItem): string[] {
    return item.authors.map((a) => a.name)
}

/** 首个署名机构名（契约中机构在作者下，非成果顶层） */
export function primaryInstitution(item: OutputItem): string | null {
    for (const author of item.authors) {
        if (author.institutions.length > 0) return author.institutions[0].name
    }
    return null
}

const SAMPLE_PREFIX = '［样例］'

function author(name: string, instId: string, instName: string, claimed = false): Author {
    return { scholarId: `sch-${instId}-${name}`, name, claimed, institutions: [{ id: instId, name: instName }] }
}

/** 静态样例条目（8 条）：'paper 5 / patent 1 / project 1 / award 1' */
export const SAMPLE_ITEMS: OutputItem[] = [
    {
        id: 'out-0001',
        type: 'paper',
        title: `${SAMPLE_PREFIX}低维材料界面电荷转移机制研究`,
        year: 2026,
        authors: [author('张某某', 'inst-buaa', '北京航空航天大学', true), author('李某某', 'inst-buaa', '北京航空航天大学')],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        citationCount: 128,
        abstract: '样例摘要：界面电荷转移的测量与建模。',
        sourceUrls: ['https://example.org/out-0001'],
    },
    {
        id: 'out-0002',
        type: 'paper',
        title: `${SAMPLE_PREFIX}城市热岛效应的多尺度观测方法`,
        year: 2026,
        authors: [author('王某某', 'inst-buaa', '北京航空航天大学')],
        fields: [{ id: 'f-0813', name: '建筑学' }],
        citationCount: 87,
        abstract: '样例摘要：多尺度观测与校正。',
        sourceUrls: ['https://example.org/out-0002'],
    },
    {
        id: 'out-0003',
        type: 'patent',
        title: `${SAMPLE_PREFIX}一种面向异构数据的索引构建装置`,
        year: 2025,
        authors: [{ ...author('赵某某', 'inst-tsinghua', '清华大学'), role: 'inventor' }],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        citationCount: null,
        abstract: null,
        sourceUrls: [],
    },
    {
        id: 'out-0004',
        type: 'project',
        title: `${SAMPLE_PREFIX}面向科研数据共享的分布式协议研究`,
        year: 2026,
        authors: [
            { ...author('陈某某', 'inst-buaa', '北京航空航天大学'), role: 'leader' },
            author('刘某某', 'inst-buaa', '北京航空航天大学'),
        ],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        citationCount: null,
        abstract: '样例摘要：分布式共享协议设计。',
        sourceUrls: ['https://example.org/out-0004'],
    },
    {
        id: 'out-0005',
        type: 'paper',
        title: `${SAMPLE_PREFIX}区域创新投入与产出效率评估`,
        year: 2025,
        authors: [author('孙某某', 'inst-tsinghua', '清华大学')],
        fields: [{ id: 'f-1201', name: '管理科学与工程' }],
        citationCount: 42,
        abstract: '样例摘要：投入产出效率测算。',
        sourceUrls: ['https://example.org/out-0005'],
    },
    {
        id: 'out-0006',
        type: 'paper',
        title: `${SAMPLE_PREFIX}高性能计算平台资源调度优化方法`,
        year: 2024,
        authors: [
            author('周某某', 'inst-buaa', '北京航空航天大学'),
            author('吴某某', 'inst-buaa', '北京航空航天大学'),
            author('郑某某', 'inst-buaa', '北京航空航天大学'),
        ],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        citationCount: 231,
        abstract: '样例摘要：调度策略与实测结果。',
        sourceUrls: ['https://example.org/out-0006'],
    },
    {
        id: 'out-0007',
        type: 'award',
        title: `${SAMPLE_PREFIX}面向材料基因工程的数据库关键技术`,
        year: 2025,
        authors: [{ ...author('钱某某', 'inst-cas', '中国科学院'), role: 'winner' }],
        fields: [{ id: 'f-0805', name: '材料科学与工程' }],
        citationCount: null,
        abstract: null,
        sourceUrls: [],
    },
    {
        id: 'out-0008',
        type: 'paper',
        title: `${SAMPLE_PREFIX}多源学术成果去重与消歧算法`,
        year: 2026,
        authors: [author('冯某某', 'inst-buaa', '北京航空航天大学')],
        fields: [{ id: 'f-0812', name: '计算机科学与技术' }],
        citationCount: 15,
        abstract: null,
        sourceUrls: [],
    },
]

/**
 * 由样例条目实时统计分面（契约要求计数与结果集一致，故不写死常量）。
 *
 * ⚠️ 契约 v1.5 的 `FacetBucket` 只有 value/count，没有显示名，而 value 是不透明 ID，
 * 故界面只能靠结果集反查名称；该补偿逻辑保留到契约新增 name 字段为止。
 */
export function buildFacetsFrom(items: OutputItem[]): Facets {
    const typeMap = new Map<string, number>()
    const fieldMap = new Map<string, number>()
    const instMap = new Map<string, number>()
    const yearMap = new Map<string, number>()

    for (const item of items) {
        typeMap.set(item.type, (typeMap.get(item.type) ?? 0) + 1)
        for (const f of item.fields) fieldMap.set(f.id, (fieldMap.get(f.id) ?? 0) + 1)
        for (const a of item.authors) {
            for (const i of a.institutions) instMap.set(i.id, (instMap.get(i.id) ?? 0) + 1)
        }
        if (item.year !== null) yearMap.set(String(item.year), (yearMap.get(String(item.year)) ?? 0) + 1)
    }

    const toBuckets = (map: Map<string, number>): FacetBucket[] =>
        [...map.entries()].map(([value, count]) => ({ value, count })).sort((a, b) => b.count - a.count)

    return {
        type: toBuckets(typeMap),
        field: toBuckets(fieldMap),
        institution: toBuckets(instMap),
        year: [...yearMap.entries()].map(([value, count]) => ({ value, count })).sort((a, b) => Number(b.value) - Number(a.value)),
    }
}

/** 样例分面：由 SAMPLE_ITEMS 实时统计 */
export const SAMPLE_FACETS: Facets = buildFacetsFrom(SAMPLE_ITEMS)

/** 由结果集建立「不透明 ID → 显示名」映射，补偿 FacetBucket 无 name */
export function buildNameIndex(items: OutputItem[]): Map<string, string> {
    const index = new Map<string, string>()
    for (const item of items) {
        for (const f of item.fields) index.set(f.id, f.name)
        for (const a of item.authors) {
            for (const i of a.institutions) index.set(i.id, i.name)
        }
    }
    return index
}
