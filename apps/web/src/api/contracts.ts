/** 聚合契约 scholaris.openapi.yaml 的 C1-07 读操作与认证类型。 */
export const outputTypes = [
    { value: 'paper', label: '论文', en: 'PAPER' },
    { value: 'patent', label: '专利', en: 'PATENT' },
    { value: 'project', label: '科研项目', en: 'PROJECT' },
    { value: 'award', label: '获奖', en: 'AWARD' },
] as const
export type OutputType = (typeof outputTypes)[number]['value']
export const typeName = (type: OutputType) => outputTypes.find((item) => item.value === type)?.label ?? type

export type ClaimState = 'unclaimed' | 'claimed'
export type OutputSort = 'relevance' | 'citations' | 'recency'
export type ScholarSort = 'relevance' | 'name'
export type RelatedDate = { value: string; precision: 'day' | 'month' | 'year' } | { value: null; precision: 'unknown' }
export interface ScholarCard { id: string; name: string; institutionNames: string[]; claimState: ClaimState }
export interface OutputSummary {
    id: string; type: OutputType; title: string; authors: ScholarCard[]
    relatedDate: RelatedDate; citationCount: number | null
}
export interface Page<T> { items: T[]; total: number; page: number | null; size: number; nextCursor: string | null }
export interface TimelinePage { items: OutputSummary[]; total: number; page: number; size: number }
export interface FacetBucket { value: string; count: number }
export type OutputFacet = 'type' | 'field' | 'year' | 'institutionId'
export type ScholarFacet = 'field' | 'institutionId'
export interface OutputSearch extends Page<OutputSummary> {
    effectiveSort: OutputSort
    facets: Record<OutputFacet, FacetBucket[]>
}
export interface ScholarSearch extends Page<ScholarCard> {
    facets: { name: ScholarFacet; buckets: { key: string; count: number }[] }[]
}
type OutputPagination = { cursor: string; page?: never } | { cursor?: never; page?: number }
export type OutputSearchQuery = OutputPagination & {
    q?: string; type?: OutputType[]; field?: string[]; institutionId?: string[]
    yearFrom?: number; yearTo?: number; sort?: string; size?: number; facets?: OutputFacet[]
}
export interface ScholarSearchQuery {
    q: string; field?: string[]; institutionId?: string[]
    sort?: ScholarSort; page?: number; size?: number; facets?: ScholarFacet[]
}
export interface Suggestion { text: string; entityType: 'output' | 'scholar'; entityId: string }
export interface PortalListQuery { type?: OutputType; page?: number; size?: number }
export type PanelStatus =
    | { state: 'ready' | 'stale'; dataAsOf: string }
    | { state: 'unavailable'; dataAsOf: string | null }
export interface ScholarPortal {
    scholar: ScholarCard & { orcid: string | null }
    researchFields: string[] | null
    outputCounts: Record<OutputType, number> | null
    panelStatus: { researchFields: PanelStatus; outputCounts: PanelStatus }
    version: number
}
export interface PortalCompleteness {
    missingItems: { kind: 'missingField' | 'unlinkedOutput' | 'missingSource'; field: string | null; targetId: string | null }[]
}
export interface Institution { id: string; name: string }
export interface Authorship {
    scholarId: string | null; name: string; authorOrder: number | null; role?: string | null; institutionIds: string[]
}
export interface SourceReference {
    sourceId: string; url: string; collectedAt: string; externalId?: string | null
    license?: string | null; attribution?: string | null
}
type PaperDetails = { type: 'paper'; doi: string | null; venue: string | null; citationCount?: number | null; keywords?: string[] }
type PatentDetails = { type: 'patent'; patentNumber: string | null; inventors?: string[]; applicants?: string[]; applicationDate?: RelatedDate; grantDate?: RelatedDate; legalStatus?: string | null }
type ProjectDetails = { type: 'project'; projectNumber: string | null; principal?: string | null; institution?: Institution | null; category?: string | null; startDate?: RelatedDate; endDate?: RelatedDate }
type AwardDetails = { type: 'award'; awardName: string | null; level?: string | null; awardYear?: number | null; recipients?: string[]; institution?: Institution | null; relatedOutputIds?: string[] }
export interface OutputDetail {
    summary: OutputSummary; abstract: string | null; sources: SourceReference[]
    typeDetails: PaperDetails | PatentDetails | ProjectDetails | AwardDetails
    authorships: Authorship[]; institutions: Institution[]; fields: string[]; keywords: string[]
    relatedOutputs: OutputSummary[]
}
export interface RelatedOutputs { items: OutputSummary[]; basis: 'publicTitleAndKeywords' }
export interface OutputSupplement {
    questions: string[]; contributions: string[]
    links: { kind: 'code' | 'dataset' | 'source'; url: string }[]
    generated: boolean
}
export interface SourceCompleteness {
    sourceCount: number; registeredSourceCount: number; missingFields: string[]; ruleVersion: string
}
export interface CurrentIdentity { accountId: string; username: string; permissions: string[]; scholarId: string | null }
export interface AuthSession { accessToken: string; expiresIn: number; csrfToken: string; identity: CurrentIdentity }
