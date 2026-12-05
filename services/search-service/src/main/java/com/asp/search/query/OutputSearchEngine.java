package com.asp.search.query;

import com.asp.search.index.IndexAliasRegistry;
import com.asp.search.index.OutputIndex;
import com.asp.search.model.OutputDoc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

/**
 * 成果检索：同字段多值 OR、跨字段 AND、稳定分页（页码 + 游标）、分面统计。
 *
 * <p>字段命名对齐 ES 模板 asp_outputs：output_type / fieldCodes / institutionIds /
 * publish_year / date_precision / citation_count。
 */
public class OutputSearchEngine {

    private final OutputIndex index;
    private final IndexAliasRegistry aliases;

    public OutputSearchEngine(OutputIndex index, IndexAliasRegistry aliases) {
        this.index = index;
        this.aliases = aliases;
    }

    public SearchPage search(SearchQuery query, Set<String> requestedFacets) {
        if (query.isEmptyQuery()) {
            throw new IllegalArgumentException("40001");
        }
        if (query.yearFrom() != null && query.yearTo() != null && query.yearTo() < query.yearFrom()) {
            throw new IllegalArgumentException("40002");
        }
        int size = Math.min(query.size(), 100);
        if (size < 1) {
            throw new IllegalArgumentException("40003");
        }
        if (query.page() > 1 && (long) query.page() * size > 10_000L) {
            throw new IllegalArgumentException("40004");
        }

        String effectiveSort = normalizeSort(query.sort());
        aliases.resolveForQuery();

        List<OutputDoc> filtered = index.snapshot().stream()
                .filter(doc -> matchesKeyword(doc, query.q()))
                .filter(doc -> matchesAny(doc.outputType(), query.types()))
                .filter(doc -> query.fields().isEmpty() || (doc.fieldCodes() != null
                        && doc.fieldCodes().stream().anyMatch(query.fields()::contains)))
                .filter(doc -> query.institutionIds().isEmpty() || (doc.institutionIds() != null
                        && doc.institutionIds().stream().anyMatch(query.institutionIds()::contains)))
                .filter(doc -> query.yearFrom() == null
                        || (doc.publishYear() != null && doc.publishYear() >= query.yearFrom()))
                .filter(doc -> query.yearTo() == null
                        || (doc.publishYear() != null && doc.publishYear() <= query.yearTo()))
                .sorted(comparator(effectiveSort, query.q()))
                .toList();

        boolean usingCursor = query.cursor() != null && !query.cursor().isBlank();
        long total = filtered.size();
        int offset = usingCursor ? resolveCursorOffset(query, size, effectiveSort) : (query.page() - 1) * size;
        int end = Math.min(offset + size, filtered.size());
        List<OutputDoc> items = offset >= filtered.size() ? List.of() : filtered.subList(offset, end);

        String nextCursor = end < filtered.size() ? encodeCursor(effectiveSort, end, fingerprint(query)) : null;

        Map<String, List<FacetValue>> facets = new LinkedHashMap<>();
        Set<String> requested = requestedFacets == null ? Set.of() : requestedFacets;
        for (String facet : List.of("type", "field", "year", "institutionId")) {
            if (!requested.isEmpty() && !requested.contains(facet)) {
                continue;
            }
            facets.put(facet, facetValues(filtered, facet));
        }

        return new SearchPage(items, total, usingCursor ? null : query.page(), size, nextCursor, effectiveSort, facets);
    }

    private int resolveCursorOffset(SearchQuery query, int size, String sort) {
        Cursor decoded = decodeCursor(query.cursor());
        if (!decoded.sort().equals(sort) || !decoded.fingerprint().equals(fingerprint(query))) {
            throw new IllegalArgumentException("40005");
        }
        return decoded.offset();
    }

    private static boolean matchesKeyword(OutputDoc doc, String q) {
        if (q == null || q.isBlank()) {
            return true;
        }
        String title = doc.title() == null ? "" : doc.title().toLowerCase(Locale.ROOT);
        for (String token : q.toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!token.isBlank() && !title.contains(token)) {
                return false;
            }
        }
        return true;
    }

    private static boolean matchesAny(String value, List<String> allowed) {
        return allowed.isEmpty() || (value != null && allowed.contains(value));
    }

    private static Comparator<OutputDoc> comparator(String sort, String q) {
        Comparator<OutputDoc> byId = Comparator.comparing(OutputDoc::outputId);
        return switch (sort) {
            case "citations" -> Comparator
                    .comparing((OutputDoc d) -> d.citationCount() == null ? -1 : d.citationCount())
                    .reversed().thenComparing(byId);
            case "recency" -> Comparator
                    .comparing((OutputDoc d) -> d.publishYear() == null ? 0 : d.publishYear())
                    .reversed().thenComparing(byId);
            default -> {
                Function<OutputDoc, Long> score = doc -> {
                    if (q == null || q.isBlank() || doc.title() == null) {
                        return 0L;
                    }
                    String title = doc.title().toLowerCase(Locale.ROOT);
                    long s = 0;
                    for (String token : q.toLowerCase(Locale.ROOT).split("\\s+")) {
                        if (!token.isBlank() && title.contains(token)) {
                            s++;
                        }
                    }
                    return s;
                };
                yield Comparator.comparing(score).reversed().thenComparing(byId);
            }
        };
    }

    private static List<FacetValue> facetValues(List<OutputDoc> docs, String facet) {
        Map<String, Long> counter = new TreeMap<>();
        for (OutputDoc doc : docs) {
            switch (facet) {
                case "type" -> {
                    if (doc.outputType() != null) {
                        counter.merge(doc.outputType(), 1L, Long::sum);
                    }
                }
                case "field" -> {
                    if (doc.fieldCodes() != null) {
                        doc.fieldCodes().forEach(f -> counter.merge(f, 1L, Long::sum));
                    }
                }
                case "institutionId" -> {
                    if (doc.institutionIds() != null) {
                        doc.institutionIds().forEach(i -> counter.merge(i, 1L, Long::sum));
                    }
                }
                case "year" -> {
                    if (doc.publishYear() != null) {
                        counter.merge(String.valueOf(doc.publishYear()), 1L, Long::sum);
                    }
                }
                default -> { }
            }
        }
        List<FacetValue> values = new ArrayList<>();
        counter.forEach((k, v) -> values.add(new FacetValue(k, v)));
        values.sort((a, b) -> Long.compare(b.count(), a.count()));
        return values;
    }

    private static String normalizeSort(String sort) {
        if (sort == null || sort.isBlank()) {
            return "relevance";
        }
        return switch (sort.trim().toLowerCase(Locale.ROOT)) {
            case "citations", "recency", "relevance" -> sort.trim().toLowerCase(Locale.ROOT);
            default -> "relevance";
        };
    }

    private static String fingerprint(SearchQuery q) {
        String raw = String.join("|", String.valueOf(q.q()), String.join(",", q.types()),
                String.join(",", q.fields()), String.join(",", q.institutionIds()),
                String.valueOf(q.yearFrom()), String.valueOf(q.yearTo()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 16);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String encodeCursor(String sort, int offset, String fingerprint) {
        String raw = sort + "|" + offset + "|" + fingerprint;
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static Cursor decodeCursor(String cursor) {
        try {
            String raw = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            String[] parts = raw.split("\\|");
            return new Cursor(parts[0], Integer.parseInt(parts[1]), parts[2]);
        } catch (Exception e) {
            throw new IllegalArgumentException("40005");
        }
    }

    private record Cursor(String sort, int offset, String fingerprint) {
    }

    public static Map<String, Long> facetCounts(List<FacetValue> values) {
        Map<String, Long> out = new LinkedHashMap<>();
        values.forEach(v -> out.merge(v.value(), v.count(), Long::sum));
        return out;
    }
}
