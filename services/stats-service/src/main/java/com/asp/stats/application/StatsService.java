package com.asp.stats.application;

import static com.asp.stats.domain.StatsView.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.Publication;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** 统计口径计算：所有结果从同一份只读事实集派生，并绑定同一个快照标识。 */
@Service
public class StatsService {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(StatsService.class);
    private static final int MAX_NODES = 500;
    private static final int MAX_EDGES = 5000;

    private final Publication.Reader reader;

    public StatsService(Publication.Reader reader) {
        this.reader = reader;
    }

    public Overview overview(Scope scope) {
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new Overview(filtered.publication().state(), null);
        }
        var result = new OverviewResult(filtered.outputs().size(), scholarCount(filtered),
                institutionCount(filtered), byType(filtered), unknownYears(filtered),
                unknownInstitutions(filtered));
        return new Overview(filtered.publication().state(), new OverviewSnapshot(meta(filtered, scope),
                status(filtered), result));
    }

    public Rankings rankings(Scope scope, String type, int page, int size, String snapshotId) {
        if (page < 1 || size < 1) {
            throw new ApiException(400, "page 与 size 必须大于或等于 1");
        }
        if (page > 1 && (snapshotId == null || snapshotId.isBlank())) {
            throw new ApiException(400, "第 2 页及以后必须携带 snapshotId");
        }
        if (type != null && !Set.of("paper", "patent", "project", "award").contains(type)) {
            throw new ApiException(400, "成果类型无效");
        }
        var filtered = filtered(scope, type);
        int effectiveSize = Math.min(100, size);
        String key = snapshotId(filtered, scope, type, effectiveSize);
        if (snapshotId != null && (filtered.dataset() == null || !snapshotId.equals(key))) {
            throw new ApiException(400, "快照或筛选条件已变化，请重新查询第一页");
        }
        if (filtered.dataset() == null) {
            return new Rankings(filtered.publication().state(), null);
        }
        var rows = rank(filtered);
        long offset = (long) (page - 1) * effectiveSize;
        if (page > 1 && offset >= rows.size()) {
            throw new ApiException(400, "页码超出榜单范围");
        }
        int from = (int) offset;
        int to = Math.min(rows.size(), from + effectiveSize);
        var snapshot = new RankingsSnapshot(meta(filtered, scope, key), rows.isEmpty() ? "no_data" : "available",
                List.copyOf(rows.subList(from, to)), page, effectiveSize, rows.size());
        return new Rankings(filtered.publication().state(), snapshot);
    }

    public Network network(Scope scope, long scholarId) {
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new Network(filtered.publication().state(), null);
        }
        var graph = graph(filtered);
        if (!graph.neighbors().containsKey(Long.toString(scholarId))) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        return new Network(filtered.publication().state(), new NetworkSnapshot(meta(filtered, scope), status(filtered),
                new NetworkResult(graph.nodes(), graph.edges(), graph.nodes().size())));
    }

    public Trends trends(Scope scope) {
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new Trends(filtered.publication().state(), null);
        }
        var points = trendsOf(filtered);
        return new Trends(filtered.publication().state(), new TrendsSnapshot(meta(filtered, scope), points.isEmpty() ? "no_data" : "available", points));
    }

    public PathResult path(Scope scope, long scholarId, long targetScholarId) {
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new PathResult(graphState(filtered), null, List.of());
        }
        var graph = graph(filtered);
        String start = Long.toString(scholarId);
        String target = Long.toString(targetScholarId);
        if (!graph.neighbors().containsKey(start) || !graph.neighbors().containsKey(target)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        List<String> path = shortestPath(graph.neighbors(), start, target);
        String state = path.isEmpty() ? "no_path" : graphState(filtered);
        return new PathResult(state, snapshotId(filtered, scope), path);
    }

    public CentralityResult centrality(Scope scope, long scholarId) {
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new CentralityResult(graphState(filtered), null, null);
        }
        var graph = graph(filtered);
        String id = Long.toString(scholarId);
        if (!graph.neighbors().containsKey(id)) {
            throw ApiException.notFound("学者不在当前统计范围");
        }
        int nodeCount = graph.neighbors().size();
        double value = nodeCount <= 1 ? 0.0 : (double) graph.neighbors().get(id).size() / (nodeCount - 1);
        return new CentralityResult(graphState(filtered), snapshotId(filtered, scope), value);
    }

    private static String graphState(Filtered filtered) {
        if ("refresh_failed".equals(filtered.publication().state())) {
            return "refresh_failed";
        }
        return filtered.dataset() == null ? "not_generated" : "ready";
    }

    public ForecastResult forecast(String fieldCode, Integer yearFrom, Integer yearTo) {
        var scope = new Scope(yearFrom, yearTo, fieldCode, null);
        var filtered = filtered(scope, null);
        if (filtered.dataset() == null) {
            return new ForecastResult("insufficient_data", List.of(), List.of(), null, null, null);
        }
        var history = trendsOf(filtered);
        if (history.size() < 8 || history.getLast().year() - history.getFirst().year() != history.size() - 1) {
            LOG.info("forecast snapshot={} version={} observations={} state=insufficient_data",
                    snapshotId(filtered, scope), filtered.publication().version(), history.size());
            return new ForecastResult("insufficient_data", history.stream()
                    .map(point -> new ForecastPoint(Integer.toString(point.year()), point.outputCount()))
                    .toList(), List.of(), null, null, null);
        }
        // 尾部三期滚动验证，误差同乘 3 后以整数比较，避免浮点平局误判。
        long tripleError = 0;
        long baselineError = 0;
        int validationStart = history.size() - 3;
        for (int i = validationStart; i < history.size(); i++) {
            long sum = history.get(i - 3).outputCount() + history.get(i - 2).outputCount()
                    + history.get(i - 1).outputCount();
            long actual = history.get(i).outputCount();
            tripleError += Math.abs(sum - 3 * actual);
            baselineError += Math.abs(history.get(i - 1).outputCount() - actual);
        }
        double mae = tripleError / 9.0;
        double baselineMae = baselineError / 3.0;
        LOG.info("forecast snapshot={} version={} train={}-{} validation={}-{} method=MA3 mae={} baseline=lag1 baselineMae={} display={}",
                snapshotId(filtered, scope), filtered.publication().version(), history.getFirst().year(),
                history.get(validationStart - 1).year(), history.get(validationStart).year(),
                history.getLast().year(), mae, baselineMae, tripleError < 3 * baselineError);
        var points = history.stream()
                .map(point -> new ForecastPoint(Integer.toString(point.year()), point.outputCount()))
                .toList();
        if (tripleError >= 3 * baselineError) {
            return new ForecastResult("prediction_unavailable", points, List.of(),
                    "moving_average_3", mae, baselineMae);
        }
        int nextYear = history.getLast().year() + 1;
        double next = (history.get(history.size() - 3).outputCount()
                + history.get(history.size() - 2).outputCount()
                + history.getLast().outputCount()) / 3.0;
        return new ForecastResult("ready", points,
                List.of(new ForecastPoint(Integer.toString(nextYear), next)),
                "moving_average_3", mae, baselineMae);
    }

    private List<RankingRow> rank(Filtered filtered) {
        Map<Long, long[]> counts = new LinkedHashMap<>();
        Map<Long, String> names = new HashMap<>();
        filtered.dataset().institutions().forEach(inst -> names.put(inst.id(), inst.name()));
        for (var output : filtered.outputs()) {
            Set<Long> institutions = new LinkedHashSet<>();
            Set<Long> claimedInstitutions = new HashSet<>();
            for (var author : output.authors()) {
                for (long institutionId : author.institutionIds()) {
                    institutions.add(institutionId);
                    if (filtered.dataset().claimedScholarIds().contains(author.scholarId())) {
                        claimedInstitutions.add(institutionId);
                    }
                }
            }
            for (long institutionId : institutions) {
                var counter = counts.computeIfAbsent(institutionId, ignored -> new long[2]);
                counter[0]++;
                if (claimedInstitutions.contains(institutionId)) {
                    counter[1]++;
                }
            }
        }
        var sorted = counts.entrySet().stream()
                .sorted(Comparator.<Map.Entry<Long, long[]>>comparingLong(entry -> entry.getValue()[0])
                        .reversed().thenComparingLong(Map.Entry::getKey))
                .toList();
        List<RankingRow> rows = new ArrayList<>(sorted.size());
        int rank = 1;
        long previous = Long.MAX_VALUE;
        for (int i = 0; i < sorted.size(); i++) {
            var entry = sorted.get(i);
            if (i > 0 && entry.getValue()[0] < previous) {
                rank = i + 1;
            }
            previous = entry.getValue()[0];
            long id = entry.getKey();
            rows.add(new RankingRow(Long.toString(id), names.getOrDefault(id, Long.toString(id)), rank,
                    entry.getValue()[0], entry.getValue()[1]));
        }
        return rows;
    }

    private List<TrendPoint> trendsOf(Filtered filtered) {
        Map<Integer, Long> counts = new LinkedHashMap<>();
        for (var output : filtered.outputs()) {
            if (output.year() != null) {
                counts.merge(output.year(), 1L, Long::sum);
            }
        }
        var years = counts.keySet().stream().sorted().toList();
        List<TrendPoint> points = new ArrayList<>(years.size());
        for (int i = 0; i < years.size(); i++) {
            int year = years.get(i);
            long count = counts.get(year);
            Double yoy = null;
            String status = "no_base_period";
            if (i > 0 && years.get(i - 1) == year - 1) {
                long previous = counts.get(years.get(i - 1));
                if (previous > 0) {
                    yoy = (double) (count - previous) / previous;
                    status = "comparable";
                }
            }
            points.add(new TrendPoint(year, count, yoy, status));
        }
        return List.copyOf(points);
    }

    private Graph graph(Filtered filtered) {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, Set<String>> neighbors = new LinkedHashMap<>();
        Map<EdgeKey, Long> edgeCounts = new LinkedHashMap<>();
        for (var output : filtered.outputs()) {
            Map<Long, String> authors = new LinkedHashMap<>();
            for (var author : output.authors()) {
                authors.putIfAbsent(author.scholarId(),
                        author.scholarName() == null || author.scholarName().isBlank()
                                ? Long.toString(author.scholarId()) : author.scholarName());
            }
            authors.forEach((id, name) -> {
                String key = Long.toString(id);
                names.putIfAbsent(key, name);
                neighbors.computeIfAbsent(key, ignored -> new LinkedHashSet<>());
            });
            requireGraphLimit(neighbors.size(), edgeCounts.size());
            var ids = authors.keySet().stream().sorted().toList();
            for (int i = 0; i < ids.size(); i++) {
                for (int j = i + 1; j < ids.size(); j++) {
                    String left = Long.toString(ids.get(i));
                    String right = Long.toString(ids.get(j));
                    neighbors.get(left).add(right);
                    neighbors.get(right).add(left);
                    edgeCounts.merge(new EdgeKey(left, right), 1L, Long::sum);
                    requireGraphLimit(neighbors.size(), edgeCounts.size());
                }
            }
        }
        int nodeCount = neighbors.size();
        var nodes = neighbors.keySet().stream()
                .sorted(Comparator.comparingLong(Long::parseLong))
                .map(id -> new NetworkNode(id, names.get(id),
                        nodeCount <= 1 ? 0.0 : (double) neighbors.get(id).size() / (nodeCount - 1)))
                .toList();
        var edges = edgeCounts.entrySet().stream()
                .sorted(Comparator.<Map.Entry<EdgeKey, Long>>comparingLong(entry -> Long.parseLong(entry.getKey().left()))
                        .thenComparingLong(entry -> Long.parseLong(entry.getKey().right())))
                .map(entry -> new NetworkEdge(entry.getKey().left(), entry.getKey().right(), entry.getValue()))
                .toList();
        return new Graph(nodes, edges, neighbors);
    }

    private static void requireGraphLimit(int nodes, int edges) {
        if (nodes > MAX_NODES || edges > MAX_EDGES) {
            throw new ApiException(422, "图规模超过 500 节点或 5000 边，请缩小筛选范围");
        }
    }

    private Filtered filtered(Scope scope, String type) {
        if (scope.yearFrom() != null && scope.yearTo() != null && scope.yearFrom() > scope.yearTo()
                || scope.field() != null && scope.field().isBlank()) {
            throw new ApiException(400, "统计范围无效");
        }
        Publication publication = reader.current();
        StatsDataset dataset = publication.data();
        if (dataset == null) {
            return new Filtered(publication, List.of());
        }
        Set<Long> seen = new HashSet<>();
        List<ScopedOutput> outputs = new ArrayList<>();
        for (var output : dataset.outputs()) {
            if (type != null && !type.equals(output.type())) {
                continue;
            }
            if (scope.yearFrom() != null && (output.year() == null || output.year() < scope.yearFrom())) {
                continue;
            }
            if (scope.yearTo() != null && (output.year() == null || output.year() > scope.yearTo())) {
                continue;
            }
            if (scope.field() != null && output.fieldIds().stream()
                    .noneMatch(id -> scope.field().equals(dataset.fieldCodes().get(id)))) {
                continue;
            }
            var authors = output.authorships();
            if (scope.institutionId() != null) {
                authors = authors.stream().filter(author -> author.institutionIds().stream()
                        .anyMatch(id -> scope.institutionId().equals(id.toString()))).toList();
                if (authors.isEmpty()) {
                    continue;
                }
            }
            if (output.simulated() == dataset.mock() && seen.add(output.id())) {
                outputs.add(new ScopedOutput(output.type(), output.year(), authors));
            }
        }
        return new Filtered(publication, List.copyOf(outputs));
    }

    private Meta meta(Filtered filtered, Scope scope) {
        return meta(filtered, scope, snapshotId(filtered, scope));
    }

    private Meta meta(Filtered filtered, Scope scope, String id) {
        var publication = filtered.publication();
        return new Meta(id, publication.version(), filtered.dataset().dataAsOf().toString(),
                publication.generatedAt().toString(), scope, filtered.dataset().mock());
    }

    private String snapshotId(Filtered filtered, Scope scope) {
        return snapshotId(filtered, scope, null, 20);
    }

    // 同代数据与默认范围共用标识，榜单额外绑定类型及实际页长。
    private String snapshotId(Filtered filtered, Scope scope, String type, int size) {
        String seed = filtered.publication().id() + "|" + scope + "|" + type + "|" + size;
        return "snap-" + UUID.nameUUIDFromBytes(seed.getBytes(StandardCharsets.UTF_8));
    }

    private static String status(Filtered filtered) {
        return filtered.outputs().isEmpty() ? "no_data" : "available";
    }

    private static long scholarCount(Filtered filtered) {
        return filtered.outputs().stream().flatMap(output -> output.authors().stream())
                .map(StatsDataset.Authorship::scholarId).distinct().count();
    }

    private static long institutionCount(Filtered filtered) {
        return filtered.outputs().stream().flatMap(output -> output.authors().stream())
                .flatMap(author -> author.institutionIds().stream())
                .distinct().count();
    }

    private static long unknownYears(Filtered filtered) {
        return filtered.outputs().stream().filter(output -> output.year() == null).count();
    }

    private static long unknownInstitutions(Filtered filtered) {
        return filtered.outputs().stream().filter(output -> output.authors().stream()
                .noneMatch(author -> !author.institutionIds().isEmpty())).count();
    }

    private static Map<String, Long> byType(Filtered filtered) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String type : List.of("paper", "patent", "project", "award")) {
            counts.put(type, 0L);
        }
        for (var output : filtered.outputs()) {
            counts.computeIfPresent(output.type(), (key, value) -> value + 1);
        }
        return counts;
    }

    private static List<String> shortestPath(Map<String, Set<String>> graph, String start, String target) {
        if (start.equals(target)) {
            return List.of(start);
        }
        var previous = new HashMap<String, String>();
        var queue = new ArrayDeque<String>();
        var seen = new HashSet<String>();
        queue.add(start);
        seen.add(start);
        while (!queue.isEmpty()) {
            String current = queue.removeFirst();
            for (String next : graph.getOrDefault(current, Set.of())) {
                if (!seen.add(next)) {
                    continue;
                }
                previous.put(next, current);
                if (next.equals(target)) {
                    var path = new ArrayList<String>();
                    for (String cursor = target; cursor != null; cursor = previous.get(cursor)) {
                        path.add(cursor);
                        if (cursor.equals(start)) {
                            break;
                        }
                    }
                    java.util.Collections.reverse(path);
                    return List.copyOf(path);
                }
                queue.addLast(next);
            }
        }
        return List.of();
    }

    private record Filtered(Publication publication, List<ScopedOutput> outputs) {
        StatsDataset dataset() { return publication.data(); }
    }

    private record ScopedOutput(String type, Integer year, List<StatsDataset.Authorship> authors) {}

    private record EdgeKey(String left, String right) {}

    private record Graph(List<NetworkNode> nodes, List<NetworkEdge> edges,
                         Map<String, Set<String>> neighbors) {}
}
