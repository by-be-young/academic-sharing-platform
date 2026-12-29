package com.asp.stats.domain;

import java.util.List;
import java.util.Map;

/** 统计接口的对外结构，字段与 stats.openapi.yaml v1.0 对齐。 */
public final class StatsView {
    private StatsView() {}

    public record Scope(Integer yearFrom, Integer yearTo, String field, String institutionId) {}

    public record Meta(String snapshotId, String metricVersion, String dataAsOf, String generatedAt,
                       Scope scope, boolean isMock) {}

    public record OverviewResult(long effectiveOutputs, long scholars, long institutions,
                                 Map<String, Long> outputsByType, long unknownYearOutputs,
                                 long unknownInstitutionOutputs) {}

    public record OverviewSnapshot(Meta meta, String dataStatus, OverviewResult result) {}

    public record Overview(String state, OverviewSnapshot snapshot) {}

    public record RankingRow(String institutionId, String name, int rank, long outputCount,
                             long claimedOutputCount) {}

    public record RankingsSnapshot(Meta meta, String dataStatus, List<RankingRow> result,
                                   int page, int size, long total) {}

    public record Rankings(String state, RankingsSnapshot snapshot) {}

    public record NetworkNode(String id, String name, double degreeCentrality) {}

    public record NetworkEdge(String source, String target, long sharedOutputCount) {}

    public record NetworkResult(List<NetworkNode> nodes, List<NetworkEdge> edges,
                                int calculationNodeCount) {}

    public record NetworkSnapshot(Meta meta, String dataStatus, NetworkResult result) {}

    public record Network(String state, NetworkSnapshot snapshot) {}

    public record TrendPoint(int year, long outputCount, Double yearOnYear, String comparisonStatus) {}

    public record TrendsSnapshot(Meta meta, String dataStatus, List<TrendPoint> result) {}

    public record Trends(String state, TrendsSnapshot snapshot) {}

    public record PathResult(String state, String snapshotId, List<String> scholarIds) {}

    public record CentralityResult(String state, String snapshotId, Double degreeCentrality) {}

    public record ForecastPoint(String period, double value) {}

    public record ForecastHorizon(String period, int steps, String kind, Double value, String method,
                                  String bestModel, Double mae, Double baselineMae, List<Integer> validationYears,
                                  String reason) {}

    public record ForecastResult(String state, String snapshotId, List<ForecastPoint> history,
                                 List<ForecastPoint> forecast, String method,
                                 Double mae, Double baselineMae, String methodVersion,
                                 List<ForecastHorizon> horizons) {}
}
