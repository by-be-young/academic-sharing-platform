package com.asp.stats.application;

import static com.asp.stats.domain.StatsView.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.PublicationStore;
import com.asp.stats.domain.Publication;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Base64;
import org.springframework.stereotype.Service;

/** 统计口径计算：所有结果从同一份只读事实集派生，并绑定同一个快照标识。 */
@Service
public class SnapshotQueries {
    private final PublicationStore store;

    public SnapshotQueries(PublicationStore store) {
        this.store = store;
    }

    public Overview overview(Scope scope) {
        var filtered = filtered(scope, null);
        if (!filtered.dataset().publishedSnapshot()) {
            return new Overview(filtered.publication().state(), null);
        }
        var result = new OverviewResult(filtered.outputs().size(), scholarCount(filtered),
                institutionCount(filtered), byType(filtered), unknownYears(filtered),
                unknownInstitutions(filtered));
        return new Overview(filtered.publication().state(), new OverviewSnapshot(meta(filtered, scope),
                status(filtered), result));
    }

    public Rankings rankings(Scope scope, String type, int page, int size, String snapshotId) {
        if (page < 1 || size < 1 || (page > 1 && snapshotId == null)
                || (snapshotId != null && !snapshotId.matches("[A-Za-z0-9_-]{64}"))
                || (type != null && !List.of("paper", "patent", "project", "award").contains(type))) {
            throw new ApiException(400, "请检查分页参数、成果类型及快照标识");
        }
        int effectiveSize = Math.min(100, size);
        var filtered = filtered(scope, type, effectiveSize, snapshotId);
        if (snapshotId != null && (!filtered.dataset().publishedSnapshot()
                || !snapshotId.equals(snapshotId(filtered, scope)))) {
            throw new ApiException(400, "指定快照不可用，请重新查询第一页");
        }
        if (!filtered.dataset().publishedSnapshot()) {
            return new Rankings(filtered.publication().state(), null);
        }
        var rows = rank(filtered);
        int from = (int) Math.min(rows.size(), (page - 1L) * effectiveSize);
        int to = Math.min(rows.size(), from + effectiveSize);
        var snapshot = new RankingsSnapshot(meta(filtered, scope), status(filtered),
                List.copyOf(rows.subList(from, to)), page, effectiveSize, rows.size());
        return new Rankings(filtered.publication().state(), snapshot);
    }

    public Trends trends(Scope scope) {
        var filtered = filtered(scope, null);
        if (!filtered.dataset().publishedSnapshot()) {
            return new Trends(filtered.publication().state(), null);
        }
        var points = trendsOf(filtered);
        return new Trends(filtered.publication().state(), new TrendsSnapshot(meta(filtered, scope), status(filtered), points));
    }

    /** 每项成果各建一组署名机构，机构编号只稳定展示顺序，名次仅按成果数。 */
    private List<RankingRow> rank(Filtered filtered) {
        Map<Long, long[]> counts = new LinkedHashMap<>();
        var names = filtered.institutionNames();
        for (var output : filtered.outputs()) {
            Set<Long> institutions = new LinkedHashSet<>();
            Set<Long> claimedInstitutions = new HashSet<>();
            for (var author : output.authors()) {
                for (long institution : author.institutionIds()) {
                    institutions.add(institution);
                    if (filtered.dataset().claimedScholarIds().contains(author.scholarId())) {
                        claimedInstitutions.add(institution);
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

    /** 缺年不补零，同比只对照紧邻的上一自然年。 */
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
            if (counts.containsKey(year - 1)) {
                long previous = counts.get(year - 1);
                if (previous > 0) {
                    yoy = (double) (count - previous) / previous;
                    status = "comparable";
                }
            }
            points.add(new TrendPoint(year, count, yoy, status));
        }
        return List.copyOf(points);
    }

    private Filtered filtered(Scope scope, String type) {
        return filtered(scope, type, 20, null);
    }

    /** 绑定一次发布，过滤范围按署名机构和 UTC 自然年闭区间计算。 */
    private Filtered filtered(Scope scope, String type, int size, String requested) {
        if ((scope.yearFrom() != null && scope.yearTo() != null && scope.yearFrom() > scope.yearTo())
                || (scope.field() != null && scope.field().isBlank())
                || (scope.institutionId() != null && !scope.institutionId().matches("[A-Za-z0-9_-]{1,64}"))) {
            throw new ApiException(400, "统计范围无效");
        }
        var publication = store.read(requested == null ? null : requested.substring(0, 43));
        StatsDataset dataset = publication.facts();
        Map<Long, String> names = new HashMap<>();
        dataset.institutions().forEach(inst -> names.put(inst.id(), inst.name()));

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
            if (scope.institutionId() != null && output.authorships().stream()
                    .flatMap(author -> author.institutionIds().stream())
                    .noneMatch(id -> scope.institutionId().equals(id.toString()))) {
                continue;
            }
            outputs.add(new ScopedOutput(output.id(), output.type(), output.year(), output.authorships()));
        }
        return new Filtered(publication, List.copyOf(outputs), names, type, size);
    }

    private Meta meta(Filtered filtered, Scope scope) {
        var publication = filtered.publication();
        return new Meta(snapshotId(filtered, scope), publication.metricVersion(),
                filtered.dataset().dataAsOf().toString(), publication.generatedAt().toString(), scope,
                filtered.dataset().mock());
    }

    /** 内容键固定事实版本，范围摘要防止续页更换类型、页长或筛选条件。 */
    private String snapshotId(Filtered filtered, Scope scope) {
        var pub = filtered.publication();
        String seed = List.of(pub.key(), pub.metricVersion(), scope, String.valueOf(filtered.type()),
                filtered.size()).toString();
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(seed.getBytes(StandardCharsets.UTF_8));
            return pub.key() + Base64.getUrlEncoder().withoutPadding().encodeToString(hash).substring(0, 21);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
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
                .allMatch(author -> author.institutionIds().isEmpty())).count();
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

    private record Filtered(Publication publication, List<ScopedOutput> outputs,
                            Map<Long, String> institutionNames, String type, int size) {
        StatsDataset dataset() {
            return publication.facts();
        }
    }

    private record ScopedOutput(long id, String type, Integer year,
                                List<StatsDataset.Authorship> authors) {}

}
