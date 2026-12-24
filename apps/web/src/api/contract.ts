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

/** 统计快照口径元信息：来自 contracts/openapi/common.openapi.yaml 的 SnapshotMeta。 */
export interface SnapshotMeta {
    snapshotId: string
    metricVersion: string
    dataAsOf: string
    generatedAt: string
    scope: {
        yearFrom: number | null
        yearTo: number | null
        field: string | null
        institutionId: string | null
    }
    isMock: boolean
}

export type StatsState = 'not_generated' | 'refreshing' | 'ready' | 'refresh_failed'

export type StatsDataStatus = 'available' | 'no_data'

export interface StatsOverviewResult {
    effectiveOutputs: number
    scholars: number
    institutions: number
    outputsByType: OutputCounts
    unknownYearOutputs: number
    unknownInstitutionOutputs: number
}

export interface StatsOverview {
    state: StatsState
    snapshot: {
        meta: SnapshotMeta
        dataStatus: StatsDataStatus
        result: StatsOverviewResult
    } | null
}

export interface InstitutionRanking {
    institutionId: string
    name: string
    rank: number
    outputCount: number
    claimedOutputCount: number
}

export interface Rankings {
    state: StatsState
    snapshot: {
        meta: SnapshotMeta
        dataStatus: StatsDataStatus
        result: InstitutionRanking[]
        page: number
        size: number
        total: number
    } | null
}

export interface FieldTrend {
    year: number
    outputCount: number
    yearOnYear: number | null
    comparisonStatus: 'comparable' | 'no_base_period'
}

export interface Trends {
    state: StatsState
    snapshot: {
        meta: SnapshotMeta
        dataStatus: StatsDataStatus
        result: FieldTrend[]
    } | null
}

export interface NetworkNode {
    id: string
    name: string
    degreeCentrality: number
}

export interface NetworkEdge {
    source: string
    target: string
    sharedOutputCount: number
}

export interface Network {
    state: StatsState
    snapshot: {
        meta: SnapshotMeta
        dataStatus: StatsDataStatus
        result: {
            nodes: NetworkNode[]
            edges: NetworkEdge[]
            calculationNodeCount: number
        }
    } | null
}

export interface NetworkPath {
    state: 'ready' | 'no_path' | 'not_generated' | 'refresh_failed'
    snapshotId: string | null
    scholarIds: string[]
}

export interface NetworkCentrality {
    state: 'ready' | 'not_generated' | 'refresh_failed'
    snapshotId: string | null
    degreeCentrality: number | null
}

export interface ForecastPoint {
    period: string
    value: number
}

export interface FieldForecast {
    state: 'ready' | 'insufficient_data' | 'prediction_unavailable'
    snapshotId: string | null
    history: ForecastPoint[]
    forecast: ForecastPoint[]
    method: string | null
    mae: number | null
    baselineMae: number | null
}

export interface OutputPage {
    items: OutputSummary[]
    total: number
    page: number | null
    size: number
    nextCursor: string | null
}

export interface TimelinePage {
    items: OutputSummary[]
    total: number
    page: number
    size: number
}

export type ClaimStatus =
    | 'submitted'
    | 'verifying'
    | 'pending_conditions'
    | 'pending_review'
    | 'approved'
    | 'rejected'
    | 'expired'

export type QueueState = 'normal' | 'held'

export interface Claim {
    id: string
    scholarId: string
    status: ClaimStatus
    queueState: QueueState
    missingConditions: string[]
    reviewReason: string | null
    version: number
    submittedAt: string
    reviewedAt: string | null
}

export interface Evidence {
    id: string
    mediaType: 'application/pdf' | 'image/jpeg' | 'image/png'
    sizeBytes: number
}

export interface ClaimDetail extends Claim {
    applicantId: string
    evidence: Evidence[]
    previousApplicationId: string | null
    applicantName: string
    institution: string | null
    contactEmail: string
    statement: string
    selectedOutputIds: string[]
}

export interface ClaimPage {
    items: Claim[]
    total: number
    page: number
    size: number
}

export type CompletenessKind = 'missingField' | 'unlinkedOutput' | 'missingSource'

export interface CompletenessItem {
    kind: CompletenessKind
    field: string | null
    targetId: string | null
}

export interface PortalCompleteness {
    missingItems: CompletenessItem[]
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

export interface ChangeReceipt {
    id: string
    version: number
}

export interface ScholarOutputCreate {
    type: OutputType
    title: string
    abstract?: string | null
    keywords?: string[]
    relatedDate: RelatedDate
    typeDetails: TypeDetails
    sourceReferences: string[]
}

export interface ScholarOutputUpdate {
    version: number
    title?: string
    relatedDate?: RelatedDate
    abstract?: string | null
    keywords?: string[]
    sourceReferences?: string[]
    typeDetails?: TypeDetails
}

export interface ClaimRequest {
    scholarId: string
    evidenceIds: string[]
    previousApplicationId: string | null
    applicantName: string
    institution: string | null
    contactEmail: string
    statement: string
    selectedOutputIds: string[]
}

export interface ClaimReview {
    decision: 'approve' | 'reject'
    reason: string
    version: number
    checkClear: boolean
    checkValid: boolean
    checkConsistent: boolean
}

export interface ClaimEvidenceSupplement {
    version: number
    evidenceIds: string[]
}

export type ClaimAppealStatus = 'pending_review' | 'approved' | 'rejected'

export interface ClaimAppeal {
    id: string
    claimId: string
    status: ClaimAppealStatus
    reason: string
    evidenceIds: string[]
    version: number
    submittedAt: string
    reviewReason: string | null
}

export interface ClaimAppealRequest {
    version: number
    reason: string
    evidenceIds: string[]
}

export interface ClaimAppealPage {
    items: ClaimAppeal[]
    total: number
    page: number
    size: number
}

export type CollectionStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED' | 'RETRYING' | 'STOPPED'

export type DownstreamState = 'pending' | 'processing' | 'ready' | 'failed'

export interface CollectionTaskOperation {
    action: 'stop' | 'reopen'
    state: 'accepted' | 'processing' | 'completed'
}

export interface CollectionTask {
    id: string
    status: CollectionStatus
    resultStatus: 'complete' | 'partial_success' | null
    processed: number
    total: number | null
    fetched: number
    failed: number
    progressUpdatedAt: string
    downstream: { indexState: DownstreamState; statsState: DownstreamState }
    failureReasons: string[]
    version: number
    statusUrl: string
    attempt: number
    operation: CollectionTaskOperation | null
}

export interface CollectionTaskPage {
    items: CollectionTask[]
    total: number
    page: number
    size: number
}

export interface CollectionTaskRequest {
    sourceId: string
    mode: 'full' | 'incremental'
    windowStart: string | null
    windowEnd: string | null
}

export interface CollectionTaskAction {
    action: 'stop' | 'reopen'
    version: number
    reason: string
}

export interface SourceRegistration {
    id: string
    name: string
    robotsAllowed: boolean | null
    license: string | null
    rateLimit: number | null
    configVersion: string
    status: 'active' | 'inactive' | 'degraded'
    permissionStatus: 'pending' | 'approved' | 'rejected'
}

export interface SourceRegistrationPage {
    items: SourceRegistration[]
    total: number
    page: number
    size: number
}

export interface SourceValidation {
    sourceId: string
    configVersion: string
    eligible: boolean
    reasons: string[]
}

export interface GovernanceEvidence {
    kind: 'source_record' | 'correction' | 'snapshot'
    referenceId: string
    summary: string
}

export type GovernanceItemStatus = 'pending' | 'applied' | 'rejected'

export interface GovernanceItem {
    id: string
    kind: string
    status: GovernanceItemStatus
    objectId: string
    version: number
    evidence: GovernanceEvidence | null
}

export interface GovernanceItemPage {
    items: GovernanceItem[]
    total: number
    page: number
    size: number
}

export interface GovernanceChange {
    version: number
    action: 'merge' | 'correct' | 'restore'
    reason: string
    targetId?: string | null
}

export interface GovernancePreview {
    previewId: string
    version: number
    affectedOutputs: number
    affectedScholars: number
    affectedSearch: number
    affectedIds: string[]
}

export interface GovernanceExecution {
    id: string
    version: number
    auditId: string
    affectedIds: string[]
}

export interface GovernanceExecuteRequest {
    previewId: string
    version: number
}

export interface AuditEvent {
    id: string
    traceId: string
    actorType: string
    actorId: string | null
    action: string
    objectType: string
    objectId: string
    detail: string | null
    beforeValue: unknown
    afterValue: unknown
    result: string
    createdAt: string
}

export interface AuditEventPage {
    items: AuditEvent[]
    total: number
    page: number
    size: number
}

export type AdminPermission = 'collection:manage' | 'claim:review' | 'data:govern' | 'permission:configure'

export interface PermissionChange {
    permission: AdminPermission
    reason: string
}

export interface PermissionReceipt {
    accountId: string
    permission: AdminPermission
    granted: boolean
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
