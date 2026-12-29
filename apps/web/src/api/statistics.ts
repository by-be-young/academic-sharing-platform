/** stats.openapi.yaml 的七项只读操作。快照翻页及网络派生查询显式传递 snapshotId。 */
import { request } from './client'
import type { OutputType } from './contract'

export interface Scope {
    field: string
    yearFrom?: number
    yearTo?: number
    institutionId?: string
}
export interface Snapshot<T> {
    state: 'ready' | 'not_generated' | 'refreshing' | 'refresh_failed'
    snapshot: null | {
        meta: { snapshotId: string; metricVersion: string; dataAsOf: string; generatedAt: string; isMock: boolean; scope: { [K in keyof Scope]-?: Exclude<Scope[K], undefined> | null } }
        dataStatus: 'available' | 'no_data'
        result: T
    }
}
export interface Overview {
    effectiveOutputs: number
    scholars: number
    institutions: number
    outputsByType: Record<OutputType, number>
    unknownYearOutputs: number
    unknownInstitutionOutputs: number
}
export interface Ranking {
    institutionId: string
    name: string
    rank: number
    outputCount: number
    claimedOutputCount: number
}
export type Rankings = Snapshot<Ranking[]> & { snapshot: null | { page: number; size: number; total: number } }
export interface Trend {
    year: number
    outputCount: number
    yearOnYear: number | null
    comparisonStatus: 'comparable' | 'no_base_period'
}
export interface Network {
    nodes: { id: string; name: string; degreeCentrality: number }[]
    edges: { source: string; target: string; sharedOutputCount: number }[]
    calculationNodeCount: number
}
interface Analytics {
    state: 'ready' | 'not_generated' | 'refresh_failed'
    snapshotId: string | null
}
export interface Point { period: string; value: number }
export interface ForecastHorizon {
    period: string
    steps: number
    kind: 'model' | 'baseline' | 'insufficient_data'
    value: number | null
    method: string | null
    bestModel: string | null
    mae: number | null
    baselineMae: number | null
    validationYears: number[]
    reason: 'lowest_mae_within_baseline' | 'all_models_worse_than_baseline' | 'insufficient_history'
}

export interface Forecast {
    methodVersion?: string
    horizons?: ForecastHorizon[]
    state: 'ready' | 'insufficient_data' | 'prediction_unavailable'
    snapshotId: string | null
    history: Point[]
    forecast: Point[]
    method: string | null
    mae: number | null
    baselineMae: number | null
}

const root = '/api/v1/stats'
const network = (id: string) => root + '/network/' + encodeURIComponent(id)
export const statistics = {
    getStatsOverview: (scope: Scope) => request<Snapshot<Overview>>(root + '/overview', { query: { ...scope } }),
    getInstitutionRankings: (scope: Scope, page: number, type?: OutputType, snapshotId?: string) =>
        request<Rankings>(root + '/rankings', { query: { ...scope, type, page, size: 20, snapshotId } }),
    getFieldTrends: (scope: Scope) => request<Snapshot<Trend[]>>(root + '/trends', { query: { ...scope } }),
    getScholarNetwork: (id: string, scope: Scope) => request<Snapshot<Network>>(network(id), { query: { ...scope } }),
    getNetworkCentrality: (id: string, snapshotId: string) =>
        request<Analytics & { degreeCentrality: number | null }>(network(id) + '/centrality', { query: { snapshotId } }),
    getNetworkPath: (id: string, targetScholarId: string, snapshotId: string) =>
        request<{ state: Analytics['state'] | 'no_path'; snapshotId: string | null; scholarIds: string[] }>(
            network(id) + '/path', { query: { targetScholarId, snapshotId } }),
    getFieldForecast: ({ field, yearFrom, yearTo }: Scope, snapshotId?: string) =>
        request<Forecast>(root + '/fields/' + encodeURIComponent(field) + '/forecast', { query: { yearFrom, yearTo, snapshotId } }),
}
