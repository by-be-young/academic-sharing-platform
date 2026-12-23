package com.asp.stats.application;

import static com.asp.stats.domain.StatsView.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.ForecastAudit;
import com.asp.stats.domain.ForecastEvaluator;
import com.asp.stats.domain.ScholarGraph;
import com.asp.stats.domain.StatsFactStore;
import com.asp.stats.domain.StatsUnavailable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Service;

/** 统计口径计算：所有结果从同一份只读事实集派生，并绑定同一个快照标识。 */
@Service
public class StatsService {
    private static final Duration CACHE_TTL = Duration.ofSeconds(30);
    private static final String FORECAST_METHOD = "moving_average_3";

    private final StatsFactStore store;
    private final ForecastAudit forecastAudit;
    private final AnalysisSnapshots snapshots;
    private volatile Cached cached;

    public StatsService(StatsFactStore store, ForecastAudit forecastAudit, AnalysisSnapshots snapshots) {
        this.store = store;
        this.forecastAudit = forecastAudit;
        this.snapshots = snapshots;
    }

    public Network network(Scope scope, String scholarId) {
        return network(scope, scholarId, null);
    }

    public Network network(Scope scope, String scholarId, String snapshotId) {
        var filtered = analysis(scope, snapshotId);
        if (!filtered.dataset().publishedSnapshot()) {
            return new Network("not_generated", null);
        }
        var graph = graph(filtered);
        if (!graph.contains(scholarId)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        return new Network("ready", new NetworkSnapshot(meta(filtered, scope), status(filtered),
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
            return new PathResult("not_generated", null, List.of());
        }
        var graph = graph(filtered);
        String start = scholarId;
        String target = targetScholarId;
        if (!graph.contains(start) || !graph.contains(target)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        List<String> path = graph.shortestPath(start, target);
        String state = path.isEmpty() ? "no_path" : "ready";
        return new PathResult(state, snapshotId(filtered, scope), path);
    }

    public CentralityResult centrality(Scope scope, String scholarId) {
        return centrality(scope, scholarId, null);
    }

    public CentralityResult centrality(Scope scope, String scholarId, String snapshotId) {
        var filtered = analysis(scope, snapshotId);
        if (!filtered.dataset().publishedSnapshot()) {
            return new CentralityResult("not_generated", null, null);
        }
        var graph = graph(filtered);
        String id = scholarId;
        if (!graph.contains(id)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        return new CentralityResult("ready", snapshotId(filtered, scope), graph.degreeCentrality(id));
    }

    public ForecastResult forecast(String fieldCode, Integer yearFrom, Integer yearTo) {
        return forecast(fieldCode, yearFrom, yearTo, null);
    }

    public ForecastResult forecast(String fieldCode, Integer yearFrom, Integer yearTo, String snapshotId) {
        var scope = new Scope(yearFrom, yearTo, fieldCode, null);
        var filtered = analysis(scope, snapshotId);
        String actualId = filtered.dataset().publishedSnapshot() ? snapshotId(filtered, scope) : null;
        Scope actualScope = filtered.pinnedMeta() == null ? scope : filtered.pinnedMeta().scope();
        var periods = filtered.dataset().publishedSnapshot() ? forecastPeriods(filtered)
                : List.<ForecastEvaluator.Period>of();
        var evaluation = new ForecastEvaluator().evaluate(periods);
        try {
            forecastAudit.save(new ForecastAudit.Run(actualId, "metric-v1", FORECAST_METHOD + "-v1",
                    actualScope, filtered.dataset().dataAsOf(), Instant.now(), evaluation));
        } catch (StatsUnavailable failure) {
            throw new ApiException(503, "预测评估记录暂不可用");
        }
        var history = periods.stream().map(point ->
                new ForecastPoint(Integer.toString(point.year()), point.value())).toList();
        if (evaluation.state() == ForecastEvaluator.State.INSUFFICIENT_DATA) {
            return new ForecastResult("insufficient_data", actualId, history, List.of(), null, null, null);
        }
        if (evaluation.state() == ForecastEvaluator.State.UNAVAILABLE) {
            return new ForecastResult("prediction_unavailable", actualId, history, List.of(), FORECAST_METHOD,
                    evaluation.mae(), evaluation.baselineMae());
        }
        var forecast = evaluation.forecast().stream().map(point ->
                new ForecastPoint(Integer.toString(point.year()), point.value())).toList();
        return new ForecastResult("ready", actualId, history, forecast, FORECAST_METHOD,
                evaluation.mae(), evaluation.baselineMae());
    }

    private ScholarGraph graph(Filtered filtered) {
        try {
            return ScholarGraph.fromOutputs(filtered.outputs().stream()
                    .map(output -> new ScholarGraph.Output(output.id(), output.authors())).toList());
        } catch (ScholarGraph.GraphTooLargeException failure) {
            throw new ApiException(422, "网络规模超过 500 节点或 5000 边，请缩小筛选范围");
        }
    }

    private Filtered filtered(Scope scope) {
        StatsDataset dataset = dataset();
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
        return new Filtered(dataset, List.copyOf(outputs), names, null);
    }

    /** 指定快照时直接读取已封存输入，避免事实缓存刷新或重启后静默换图。 */
    private Filtered analysis(Scope requested, String snapshotId) {
        try {
            AnalysisSnapshots.Snapshot snapshot;
            if (snapshotId != null) {
                snapshot = snapshots.find(snapshotId)
                        .orElseThrow(() -> new ApiException(400, "指定快照不可用，请重新查询网络"));
                Scope saved = snapshot.meta().scope();
                if (conflicts(requested.yearFrom(), saved.yearFrom())
                        || conflicts(requested.yearTo(), saved.yearTo())
                        || conflicts(requested.field(), saved.field())
                        || conflicts(requested.institutionId(), saved.institutionId())) {
                    throw new ApiException(400, "指定快照与筛选范围不一致");
                }
            } else {
                var current = filtered(requested);
                if (!current.dataset().publishedSnapshot()) {
                    return current;
                }
                Set<Long> ids = current.outputs().stream().map(ScopedOutput::id)
                        .collect(java.util.stream.Collectors.toSet());
                var source = current.dataset();
                var facts = new StatsDataset(source.outputs().stream()
                        .filter(output -> ids.contains(output.id())).toList(), source.institutions(),
                        source.fieldCodes(), source.claimedScholarIds(), source.dataAsOf(), source.mock(), true);
                snapshot = snapshots.save(new AnalysisSnapshots.Snapshot(meta(current, requested), facts));
            }
            var source = snapshot.facts();
            var outputs = source.outputs().stream().map(output -> new ScopedOutput(output.id(),
                    output.type(), output.year(), output.authorships())).toList();
            return new Filtered(source, outputs, Map.of(), snapshot.meta());
        } catch (StatsUnavailable failure) {
            throw new ApiException(503, "分析快照暂不可用");
        }
    }

    private static boolean conflicts(Object requested, Object saved) {
        return requested != null && !requested.equals(saved);
    }

    private StatsDataset dataset() {
        Cached current = cached;
        if (current != null && current.loadedAt().plus(CACHE_TTL).isAfter(Instant.now())) {
            return current.dataset();
        }
        synchronized (this) {
            current = cached;
            if (current != null && current.loadedAt().plus(CACHE_TTL).isAfter(Instant.now())) {
                return current.dataset();
            }
            try {
                StatsDataset loaded = store.load();
                cached = new Cached(loaded, Instant.now());
                return loaded;
            } catch (StatsUnavailable failure) {
                throw new ApiException(503, "统计事实暂不可用");
            }
        }
    }

    private Meta meta(Filtered filtered, Scope scope) {
        if (filtered.pinnedMeta() != null) {
            return filtered.pinnedMeta();
        }
        return new Meta(snapshotId(filtered, scope), "metric-v1",
                filtered.dataset().dataAsOf().toString(), Instant.now().toString(), scope,
                filtered.dataset().mock());
    }

    private String snapshotId(Filtered filtered, Scope scope) {
        if (filtered.pinnedMeta() != null) {
            return filtered.pinnedMeta().snapshotId();
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            appendFingerprintPart(digest, "metric-v1");
            appendFingerprintPart(digest, filtered.dataset().mock());
            appendFingerprintPart(digest, filtered.dataset().dataAsOf());
            appendFingerprintPart(digest, scope.yearFrom());
            appendFingerprintPart(digest, scope.yearTo());
            appendFingerprintPart(digest, scope.field());
            appendFingerprintPart(digest, scope.institutionId());
            appendFingerprintPart(digest, filtered.outputs().size());
            filtered.outputs().stream().sorted(Comparator.comparingLong(ScopedOutput::id)).forEach(output -> {
                appendFingerprintPart(digest, output.id());
                appendFingerprintPart(digest, output.type());
                appendFingerprintPart(digest, output.year());
                appendFingerprintPart(digest, output.authors().size());
                output.authors().stream().sorted(Comparator.comparingLong(StatsDataset.Authorship::scholarId))
                        .forEach(author -> {
                            appendFingerprintPart(digest, author.scholarId());
                            appendFingerprintPart(digest, author.scholarName());
                            appendFingerprintPart(digest, author.institutionIds().size());
                            author.institutionIds().stream().sorted()
                                    .forEach(id -> appendFingerprintPart(digest, id));
                        });
            });
            byte[] hash = digest.digest();
            // 公共 Id 最长 64 字符；保留 224 位摘要，连同前缀共 61 字符。
            return "snap-" + java.util.HexFormat.of().formatHex(hash, 0, 28);
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException("JDK 缺少 SHA-256", failure);
        }
    }

    private static void appendFingerprintPart(MessageDigest digest, Object value) {
        digest.update((byte) (value == null ? 0 : 1));
        if (value == null) {
            return;
        }
        String text = value.toString();
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        int length = bytes.length;
        digest.update((byte) (length >>> 24));
        digest.update((byte) (length >>> 16));
        digest.update((byte) (length >>> 8));
        digest.update((byte) length);
        digest.update(bytes);
    }

    private static String status(Filtered filtered) {
        return filtered.outputs().isEmpty() ? "no_data" : "available";
    }

    private List<ForecastEvaluator.Period> forecastPeriods(Filtered filtered) {
        Map<Integer, Long> counts = new HashMap<>();
        filtered.outputs().stream().filter(output -> output.year() != null)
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

    private record Cached(StatsDataset dataset, Instant loadedAt) {}

    private record Filtered(StatsDataset dataset, List<ScopedOutput> outputs, Map<Long, String> institutionNames, Meta pinnedMeta) {}

    private record ScopedOutput(long id, String type, Integer year,
                                List<StatsDataset.Authorship> authors) {}

}
