package com.asp.stats.application;

import static com.asp.stats.domain.StatsView.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.ForecastAudit;
import com.asp.stats.domain.ForecastEvaluator;
import com.asp.stats.domain.Publication;
import com.asp.stats.domain.PublicationStore;
import com.asp.stats.domain.ScholarGraph;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.StatsUnavailable;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/** 统计口径计算：所有结果从同一份只读事实集派生，并绑定同一个统计发布快照标识。 */
@Service
public class StatsService {

    private final PublicationStore publications;
    private final ForecastAudit forecastAudit;
    private final AnalysisSnapshots scopes;

    private final Clock clock;

    @Autowired
    public StatsService(PublicationStore publications, ForecastAudit forecastAudit, AnalysisSnapshots scopes) {
        this(publications, forecastAudit, scopes, Clock.systemUTC());
    }

    public StatsService(PublicationStore publications, ForecastAudit forecastAudit, AnalysisSnapshots scopes,
                        Clock clock) {
        this.clock = clock;
        this.publications = publications;
        this.forecastAudit = forecastAudit;
        this.scopes = scopes;
    }

    public Network network(Scope scope, String scholarId) {
        return network(scope, scholarId, null);
    }

    public Network network(Scope scope, String scholarId, String snapshotId) {
        var filtered = analysis(scope, snapshotId);
        if (!filtered.dataset().publishedSnapshot()) {
            return new Network(filtered.publication().state(), null);
        }
        var graph = graph(filtered);
        if (graph.nodeCount() == 0) {
            return new Network(filtered.publication().state(), new NetworkSnapshot(meta(filtered, scope),
                    "no_data", new NetworkResult(List.of(), List.of(), 0)));
        }
        if (!graph.contains(scholarId)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        return new Network(filtered.publication().state(), new NetworkSnapshot(meta(filtered, scope), "available",
                new NetworkResult(graph.nodes().stream()
                        .map(node -> new NetworkNode(node.id(), node.name(), node.degreeCentrality())).toList(),
                        graph.edges().stream().map(edge -> new NetworkEdge(edge.source(), edge.target(),
                                edge.sharedOutputCount())).toList(), graph.nodeCount())));
    }

    public PathResult path(Scope scope, String scholarId, String targetScholarId) {
        return path(scope, scholarId, targetScholarId, null);
    }

    public PathResult path(Scope scope, String scholarId, String targetScholarId, String snapshotId) {
        var filtered = analysis(scope, snapshotId);
        if (!filtered.dataset().publishedSnapshot()) {
            return new PathResult(missingState(filtered), null, List.of());
        }
        var graph = graph(filtered);
        String start = scholarId;
        String target = targetScholarId;
        if (!graph.contains(start) || !graph.contains(target)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        List<String> path = graph.shortestPath(start, target);
        String state = path.isEmpty() ? "no_path" : "ready";
        return new PathResult(state, meta(filtered, scope).snapshotId(), path);
    }

    public CentralityResult centrality(Scope scope, String scholarId) {
        return centrality(scope, scholarId, null);
    }

    public CentralityResult centrality(Scope scope, String scholarId, String snapshotId) {
        var filtered = analysis(scope, snapshotId);
        if (!filtered.dataset().publishedSnapshot()) {
            return new CentralityResult(missingState(filtered), null, null);
        }
        var graph = graph(filtered);
        String id = scholarId;
        if (!graph.contains(id)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        return new CentralityResult("ready", meta(filtered, scope).snapshotId(), graph.degreeCentrality(id));
    }

    public ForecastResult forecast(String fieldCode, Integer yearFrom, Integer yearTo) {
        return forecast(fieldCode, yearFrom, yearTo, null);
    }

    public ForecastResult forecast(String fieldCode, Integer yearFrom, Integer yearTo, String snapshotId) {
        Instant now = clock.instant();
        int currentYear = now.atZone(ZoneOffset.UTC).getYear();
        var scope = new Scope(yearFrom, yearTo, fieldCode, null);
        var filtered = analysis(scope, snapshotId);
        String actualId = filtered.dataset().publishedSnapshot() ? meta(filtered, scope).snapshotId() : null;
        Scope actualScope = filtered.pinnedMeta() == null ? scope : filtered.pinnedMeta().scope();
        var periods = filtered.dataset().publishedSnapshot() ? forecastPeriods(filtered, currentYear)
                : List.<ForecastEvaluator.Period>of();
        var evaluation = new ForecastEvaluator().evaluate(periods, currentYear);
        try {
            forecastAudit.save(new ForecastAudit.Run(actualId, filtered.publication().metricVersion(), ForecastEvaluator.VERSION,
                    actualScope, filtered.dataset().dataAsOf(), now, evaluation));
        } catch (StatsUnavailable failure) {
            throw new ApiException(503, "预测评估记录暂不可用");
        }
        var history = periods.stream().map(point ->
                new ForecastPoint(Integer.toString(point.year()), point.value())).toList();
        var horizons = evaluation.horizons().stream().map(target -> {
            String reason = switch (target.kind()) {
                case MODEL -> "lowest_mae_within_baseline";
                case BASELINE -> "all_models_worse_than_baseline";
                case INSUFFICIENT_DATA -> "insufficient_history";
            };
            return new ForecastHorizon(Integer.toString(target.year()), target.steps(),
                    target.kind().name().toLowerCase(java.util.Locale.ROOT), target.value(), target.method(),
                    target.best() == null ? null : target.best().method(),
                    target.best() == null ? null : target.best().mae(), target.baselineMae(),
                    target.validation().stream().map(ForecastEvaluator.Period::year).toList(), reason);
        }).toList();
        var forecast = horizons.stream().filter(target -> target.kind().equals("model"))
                .map(target -> new ForecastPoint(target.period(), target.value())).toList();
        // 顶层字段兼容旧页面，逐目标结果由 horizons 提供。
        var summary = horizons.stream().filter(target -> target.kind().equals("model")).findFirst()
                .orElseGet(() -> horizons.stream().filter(target -> target.mae() != null).findFirst().orElse(null));
        String state = !forecast.isEmpty() ? "ready"
                : summary == null ? "insufficient_data" : "prediction_unavailable";
        return new ForecastResult(state, actualId, history, forecast,
                summary == null ? null : summary.bestModel(), summary == null ? null : summary.mae(),
                summary == null ? null : summary.baselineMae(), ForecastEvaluator.VERSION, horizons);
    }

    private ScholarGraph graph(Filtered filtered) {
        try {
            return ScholarGraph.fromOutputs(filtered.outputs().stream()
                    .map(output -> new ScholarGraph.Output(output.id(), output.authors())).toList());
        } catch (ScholarGraph.GraphTooLargeException failure) {
            throw new ApiException(422, "网络规模超过 500 节点或 5000 边，请缩小筛选范围");
        }
    }

    private Filtered analysis(Scope requested, String snapshotId) {
        try {
            if (snapshotId != null) {
                if (!snapshotId.matches(SnapshotIds.FORMAT)) {
                    throw new ApiException(400, "指定快照不可用，请重新查询网络");
                }
                Meta saved = scopes.find(snapshotId)
                        .orElseThrow(() -> new ApiException(400, "指定快照不可用，请重新查询网络"));
                Scope savedScope = saved.scope();
                if (conflicts(requested.yearFrom(), savedScope.yearFrom())
                        || conflicts(requested.yearTo(), savedScope.yearTo())
                        || conflicts(requested.field(), savedScope.field())
                        || conflicts(requested.institutionId(), savedScope.institutionId())) {
                    throw new ApiException(400, "指定快照与筛选范围不一致");
                }
                Publication publication = publications.read(snapshotId.substring(0, 43));
                if (!publication.facts().publishedSnapshot() || !publication.key().isEmpty()
                        && !snapshotId.startsWith(publication.key())) {
                    throw new ApiException(400, "指定快照不可用，请重新查询网络");
                }
                return filter(publication, savedScope, saved);
            }
            Publication publication = publications.read(null);
            if (!publication.facts().publishedSnapshot()) {
                return new Filtered(publication, List.of(), Map.of(), null);
            }
            Meta meta = new Meta(SnapshotIds.of(publication, requested, null, 20),
                    publication.metricVersion(), publication.facts().dataAsOf().toString(),
                    publication.generatedAt().toString(), requested, publication.facts().mock());
            scopes.save(meta);
            return filter(publication, requested, meta);
        } catch (StatsUnavailable failure) {
            throw new ApiException(503, "分析快照暂不可用");
        }
    }

    private Filtered filter(Publication publication, Scope scope, Meta meta) {
        StatsDataset dataset = publication.facts();
        Map<String, Long> codeToId = new HashMap<>();
        dataset.fieldCodes().forEach((id, code) -> codeToId.put(code, id));
        Long fieldId = scope.field() == null ? null : codeToId.get(scope.field());
        boolean fieldUnknown = scope.field() != null && fieldId == null;
        Map<Long, String> names = new HashMap<>();
        dataset.institutions().forEach(inst -> names.put(inst.id(), inst.name()));

        List<ScopedOutput> outputs = new ArrayList<>();
        for (var output : dataset.outputs()) {
            if (scope.yearFrom() != null && (output.year() == null || output.year() < scope.yearFrom())) {
                continue;
            }
            if (scope.yearTo() != null && (output.year() == null || output.year() > scope.yearTo())) {
                continue;
            }
            if (fieldUnknown || (fieldId != null && !output.fieldIds().contains(fieldId))) {
                continue;
            }
            if (scope.institutionId() != null && output.authorships().stream()
                    .noneMatch(author -> author.institutionIds().stream()
                            .anyMatch(id -> scope.institutionId().equals(Long.toString(id))))) {
                continue;
            }
            outputs.add(new ScopedOutput(output.id(), output.type(), output.year(), output.authorships()));
        }
        return new Filtered(publication, List.copyOf(outputs), names, meta);
    }

    private static boolean conflicts(Object requested, Object saved) {
        return requested != null && !requested.equals(saved);
    }

    private Meta meta(Filtered filtered, Scope scope) {
        if (filtered.pinnedMeta() != null) {
            return filtered.pinnedMeta();
        }
        Publication publication = filtered.publication();
        return new Meta(SnapshotIds.of(publication, scope, null, 20), publication.metricVersion(),
                filtered.dataset().dataAsOf().toString(), publication.generatedAt().toString(), scope,
                filtered.dataset().mock());
    }

    // 路径、中心度契约仅区分首次发布前和刷新失败，刷新时优先读取可用代。
    private static String missingState(Filtered filtered) {
        return "refresh_failed".equals(filtered.publication().state()) ? "refresh_failed" : "not_generated";
    }

    private List<ForecastEvaluator.Period> forecastPeriods(Filtered filtered, int currentYear) {
        Map<Integer, Long> counts = new HashMap<>();
        filtered.outputs().stream().filter(output -> output.year() != null && output.year() < currentYear)
                .forEach(output -> counts.merge(output.year(), 1L, Long::sum));
        if (counts.isEmpty()) {
            return List.of();
        }
        int firstYear = counts.keySet().stream().min(Integer::compareTo).orElseThrow();
        int lastYear = counts.keySet().stream().max(Integer::compareTo).orElseThrow();
        List<ForecastEvaluator.Period> periods = new ArrayList<>();
        for (int year = firstYear; ; year++) {
            periods.add(new ForecastEvaluator.Period(year, counts.getOrDefault(year, 0L)));
            if (year == lastYear) {
                break;
            }
        }
        return List.copyOf(periods);
    }

    private record Filtered(Publication publication, List<ScopedOutput> outputs,
                            Map<Long, String> institutionNames, Meta pinnedMeta) {
        StatsDataset dataset() {
            return publication.facts();
        }
    }

    private record ScopedOutput(long id, String type, Integer year,
                                List<StatsDataset.Authorship> authors) {}

}
