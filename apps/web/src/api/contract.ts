/**
 * 前端类型化客户端契约层。
 *
 * 字段口径以 `contracts/openapi/{common,search,scholar,output}.openapi.yaml` 为唯一事实源：
 *  - 列表与详情统一使用 OutputSummary（`relatedDate` 保留来源精度，作者为 ScholarCard）；
 *  - 信封固定 `code / message / data / traceId`，错误为 `code / message / details / traceId`；
 *  - 分面键名与查询参数由 search.openapi.yaml 固定，客户端不做别名映射。
 *
 * 本文件只做类型声明，不含运行时逻辑，便于按契约回归。
 */

export type OutputType = 'paper' | 'patent' | 'project' | 'award'

export type DatePrecision = 'year' | 'month' | 'day' | 'unknown'

export type SortMode = 'relevance' | 'citations' | 'recency'

/** 关键词检索范围，与 search.openapi.yaml 的 searchIn 枚举一致。 */
export type SearchIn = 'all' | 'title' | 'author' | 'keyword' | 'institution'

export interface RelatedDate {
    value: string | null
    precision: DatePrecision
}

export interface ScholarCard {
    id: string
    name: string
    institutionNames: string[]
    claimState: 'claimed' | 'unclaimed'
}

export interface OutputSummary {
    id: string
    type: OutputType
    title: string
    authors: ScholarCard[]
    relatedDate: RelatedDate
    citationCount: number | null
}

export interface FacetBucket {
    value: string
    count: number
}

export interface SearchFacets {
    type: FacetBucket[]
    field: FacetBucket[]
    year: FacetBucket[]
    institutionId: FacetBucket[]
}

export interface SearchResult {
    items: OutputSummary[]
    total: number
    page: number | null
    size: number
    nextCursor: string | null
    effectiveSort: SortMode
    facets: SearchFacets
}

export interface Suggestion {
    text: string
    entityType: 'output' | 'scholar'
    entityId: string
}

export interface ScholarFacet {
    name: 'field' | 'institutionId'
    buckets: FacetBucket[]
}

export interface ScholarSearch {
    items: ScholarCard[]
    total: number
    page: number | null
    size: number
    nextCursor: string | null
    facets?: ScholarFacet[]
}

export type PanelStateValue = 'ready' | 'stale' | 'unavailable'

export interface PanelState {
    state: PanelStateValue
    dataAsOf: string | null
}

export interface PortalScholar {
    id: string
    name: string
    institutionNames: string[]
    claimState: 'claimed' | 'unclaimed'
    orcid: string | null
}

export interface OutputCounts {
    paper: number
    patent: number
    project: number
    award: number
}

export interface ScholarPortal {
    scholar: PortalScholar
    researchFields: string[] | null
    outputCounts: OutputCounts | null
    panelStatus: { researchFields: PanelState; outputCounts: PanelState }
    version: number
}

export interface SourceReference {
    sourceId: string
    url: string
    collectedAt: string
    externalId?: string | null
    license?: string | null
    attribution?: string | null
}

export interface OutputAuthor {
    scholarId: string
    name: string
    authorOrder: number | null
    role: string | null
    institutionIds: string[]
}

export interface OutputInstitution {
    id: string
    name: string
}

export interface PaperDetails {
    type: 'paper'
    doi: string | null
    venue: string | null
    keywords: string[]
    citationCount: number | null
}

export interface PatentDetails {
    type: 'patent'
    patentNumber: string | null
    inventors: string[]
    applicants: string[]
    applicationDate: RelatedDate
    grantDate: RelatedDate
    legalStatus: string | null
}

export interface ProjectDetails {
    type: 'project'
    projectNumber: string | null
    principal: string | null
    institution: OutputInstitution | null
    category: string | null
    startDate: RelatedDate
    endDate: RelatedDate
}

export interface AwardDetails {
    type: 'award'
    awardName: string | null
    level: string | null
    awardYear: number | null
    recipients: string[]
    institution: OutputInstitution | null
    relatedOutputIds: string[]
}

export type TypeDetails = PaperDetails | PatentDetails | ProjectDetails | AwardDetails

export interface OutputDetail {
    summary: OutputSummary
    abstract: string | null
    sources: SourceReference[]
    typeDetails: TypeDetails
    authorships: OutputAuthor[]
    institutions: OutputInstitution[]
    fields: string[]
    keywords: string[]
    relatedOutputs: OutputSummary[]
}

export interface OutputSupplement {
    questions: string[]
    contributions: string[]
    links: { kind: 'code' | 'dataset' | 'source'; url: string }[]
    generated: boolean
}

export interface RelatedResults {
    items: OutputSummary[]
    basis: 'publicTitleAndKeywords'
}

export interface SourceCompleteness {
    sourceCount: number
    registeredSourceCount: number
    missingFields: string[]
    ruleVersion: string
}

export interface Envelope<T> {
    code: number
    message: string
    data: T
    traceId: string
}

export interface ErrorDetail {
    field: string
    reason: string
}

export interface ErrorEnvelope {
    code: number
    message: string
    details: ErrorDetail[]
    traceId: string
}

/** 契约错误码：与 common.openapi.yaml 的 responses 保持同构。 */
export const ERROR_CODES = {
    badRequest: 40001,
    unauthorized: 40101,
    forbidden: 40301,
    notFound: 40401,
    conflict: 40901,
    server: 50001,
    unavailable: 50301,
} as const

/** 页面 03 维护回执和可跳转的完善清单，字段与 scholar 契约一致。 */
export interface ChangeReceipt {
    id: string
    version: number
}
export interface PortalUpdate {
    version: number
    name?: string
    orcid?: string | null
    researchFields?: string[]
}
export interface PortalVisibility {
    version: number
    portalInformation: 'public' | 'restricted'
    claimEvidence: 'authorized_only'
}
export interface PortalCompleteness {
    missingItems: {
        kind: 'missingField' | 'unlinkedOutput' | 'missingSource'
        field: string | null
        targetId: string | null
    }[]
}
