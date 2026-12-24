package com.asp.stats.domain;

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

/** 从筛选后的有效成果署名建立有边数限制的无向合作图，并负责图算法。 */
public final class ScholarGraph {
    public static final int MAX_NODES = 500;
    public static final int MAX_EDGES = 5000;

    private final Map<String, String> names;
    private final Map<String, Set<String>> neighbors;
    private final Map<EdgeKey, Long> sharedOutputs;

    private ScholarGraph(Map<String, String> names, Map<String, Set<String>> neighbors,
                         Map<EdgeKey, Long> sharedOutputs) {
        this.names = Map.copyOf(names);
        Map<String, Set<String>> frozenNeighbors = new LinkedHashMap<>();
        neighbors.forEach((id, adjacent) -> frozenNeighbors.put(id, Set.copyOf(adjacent)));
        this.neighbors = Map.copyOf(frozenNeighbors);
        this.sharedOutputs = Map.copyOf(sharedOutputs);
    }

    /** 每个 Output 携带一个事实成果 ID，避免重复行把同一成果重复计为共同成果。 */
    public static ScholarGraph fromOutputs(List<Output> outputs) {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, Set<String>> neighbors = new LinkedHashMap<>();
        Map<EdgeKey, Long> sharedOutputs = new LinkedHashMap<>();
        Set<Long> processedOutputIds = new HashSet<>();

        for (Output output : outputs) {
            if (!processedOutputIds.add(output.id())) {
                continue;
            }
            Map<Long, String> authors = new LinkedHashMap<>();
            for (var author : output.authors()) {
                authors.putIfAbsent(author.scholarId(), displayName(author));
            }
            for (var author : authors.entrySet()) {
                String id = Long.toString(author.getKey());
                names.putIfAbsent(id, author.getValue());
                neighbors.computeIfAbsent(id, ignored -> new LinkedHashSet<>());
                requireWithinLimits(neighbors.size(), sharedOutputs.size());
            }

            var ids = authors.keySet().stream().sorted().toList();
            for (int i = 0; i < ids.size(); i++) {
                for (int j = i + 1; j < ids.size(); j++) {
                    String left = Long.toString(ids.get(i));
                    String right = Long.toString(ids.get(j));
                    EdgeKey edge = new EdgeKey(left, right);
                    sharedOutputs.merge(edge, 1L, Long::sum);
                    neighbors.get(left).add(right);
                    neighbors.get(right).add(left);
                    requireWithinLimits(neighbors.size(), sharedOutputs.size());
                }
            }
        }
        return new ScholarGraph(names, neighbors, sharedOutputs);
    }

    public static void requireWithinLimits(int nodes, int edges) {
        if (nodes > MAX_NODES || edges > MAX_EDGES) {
            throw new GraphTooLargeException();
        }
    }

    public List<Node> nodes() {
        int nodeCount = neighbors.size();
        return neighbors.keySet().stream()
                .sorted(Comparator.comparingLong(Long::parseLong))
                .map(id -> new Node(id, names.get(id), degreeCentrality(id, nodeCount)))
                .toList();
    }

    public List<Edge> edges() {
        return sharedOutputs.entrySet().stream()
                .sorted(Comparator.comparingLong((Map.Entry<EdgeKey, Long> entry)
                                -> Long.parseLong(entry.getKey().left()))
                        .thenComparingLong(entry -> Long.parseLong(entry.getKey().right())))
                .map(entry -> new Edge(entry.getKey().left(), entry.getKey().right(), entry.getValue()))
                .toList();
    }

    public int nodeCount() {
        return neighbors.size();
    }

    public int edgeCount() {
        return sharedOutputs.size();
    }

    public boolean contains(String scholarId) {
        return neighbors.containsKey(scholarId);
    }

    /** BFS 按边数求无权最短路径；相同长度结果按学者 ID 稳定选择。 */
    public List<String> shortestPath(String start, String target) {
        if (!contains(start) || !contains(target)) {
            return List.of();
        }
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
            for (String next : neighbors.getOrDefault(current, Set.of()).stream()
                    .sorted(Comparator.comparingLong(Long::parseLong)).toList()) {
                if (!seen.add(next)) {
                    continue;
                }
                previous.put(next, current);
                if (next.equals(target)) {
                    List<String> path = new ArrayList<>();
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

    public double degreeCentrality(String scholarId) {
        return degreeCentrality(scholarId, neighbors.size());
    }

    private double degreeCentrality(String scholarId, int nodeCount) {
        if (nodeCount <= 1) {
            return 0.0;
        }
        return (double) neighbors.getOrDefault(scholarId, Set.of()).size() / (nodeCount - 1);
    }

    private static String displayName(StatsDataset.Authorship author) {
        return author.scholarName() == null || author.scholarName().isBlank()
                ? Long.toString(author.scholarId()) : author.scholarName();
    }

    public record Output(long id, List<StatsDataset.Authorship> authors) {}
    public record Node(String id, String name, double degreeCentrality) {}
    public record Edge(String source, String target, long sharedOutputCount) {}

    private record EdgeKey(String left, String right) {}

    /** 交由 application 层映射为契约规定的 HTTP 422。 */
    public static final class GraphTooLargeException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
