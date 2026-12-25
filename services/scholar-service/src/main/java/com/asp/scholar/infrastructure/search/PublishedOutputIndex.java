package com.asp.scholar.infrastructure.search;

import com.asp.scholar.application.ReadScholarPortal.PublishedOutputs;
import com.asp.scholar.domain.ScholarPortal.IndexedOutput;
import com.asp.scholar.domain.ScholarPortal.Author;
import com.asp.scholar.domain.ScholarPortal.CoauthorPage;
import com.asp.scholar.domain.ScholarPortal.OutputPage;
import com.asp.scholar.domain.ScholarPortal.PanelData;
import com.asp.scholar.domain.ScholarPortal.RelatedDate;
import com.asp.scholar.domain.ScholarPortal.SignedAuthor;
import com.asp.scholar.domain.ScholarPortal.Unavailable;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Repository;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** 基于已发布的公开成果读模型组装门户计数与成果页，不直接访问成果事实表。 */
@Repository
class PublishedOutputIndex implements PublishedOutputs {
    private static final List<String> TYPES = List.of("paper", "patent", "project", "award");
    private final RestClient client;

    PublishedOutputIndex(@Value("${ASP_ES_ENDPOINT:http://127.0.0.1:9200}") String endpoint,
                         @Value("${ASP_ES_USER:}") String user,
                         @Value("${ASP_ES_PASSWORD:}") String password) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        var builder = RestClient.builder().baseUrl(endpoint).requestFactory(factory);
        if (!user.isBlank()) {
            builder.defaultHeaders(headers -> headers.setBasicAuth(user, password));
        }
        this.client = builder.build();
    }

    @Override
    public PanelData<Map<String, Long>> counts(String scholarId) {
        Map<String, Object> filters = new LinkedHashMap<>();
        TYPES.forEach(type -> filters.put(type, Map.of("term", Map.of("output_type", type))));
        var response = query("asp_outputs", Map.of("query", visibleOutputs(scholarId, null), "size", 0,
                "aggs", Map.of("types", Map.of("filters", Map.of("filters", filters)),
                        "watermark", Map.of("max", Map.of("field", "updated_at")))));
        var buckets = response.path("aggregations").path("types").path("buckets");
        Map<String, Long> counts = new LinkedHashMap<>();
        for (String type : TYPES) {
            var count = buckets.path(type).path("doc_count");
            if (!count.isIntegralNumber()) {
                throw new Unavailable("成果计数不完整");
            }
            counts.put(type, count.asLong());
        }
        var watermark = response.path("aggregations").path("watermark").path("value");
        return new PanelData<>(counts, watermark.isNumber()
                ? Instant.ofEpochMilli(watermark.asLong()) : indexCreatedAt());
    }

    /** 空索引或旧投影没有事实时间时，保留该已发布索引自己的实际建立时间。 */
    private Instant indexCreatedAt() {
        try {
            var index = client.get().uri("/asp_outputs/_settings/index.creation_date?flat_settings=true")
                    .retrieve().body(JsonNode.class);
            if (index != null && index.size() == 1) {
                long value = index.elements().next().path("settings").path("index.creation_date").asLong(-1);
                if (value >= 0) {
                    return Instant.ofEpochMilli(value);
                }
            }
            throw new Unavailable("已发布成果索引缺少时间");
        } catch (RestClientException failure) {
            throw new Unavailable("已发布成果索引时间不可用", failure);
        }
    }

    @Override
    public OutputPage page(String scholarId, String type, int page, int size) {
        long offset = (long) (page - 1) * size;
        var filter = visibleOutputs(scholarId, type);
        if (offset + size > 10_000) {
            return deepPage(filter, offset, size);
        }
        var result = query("asp_outputs", Map.of("query", filter, "from", offset, "size", size, "track_total_hits", true,
                "sort", sortByDate()));
        return new OutputPage(summaries(hits(result)), total(result));
    }

    /** 在成果读模型的 PIT 中统计共同有效成果数，并按学者标识稳定打破并列。 */
    @Override
    public CoauthorPage coauthors(String scholarId, String snapshotId, int page, int size) {
        String pit = snapshotId;
        try {
            if (pit == null || pit.isBlank()) {
                pit = openPit();
            }
            var response = queryPit(pit, coauthorRequest(scholarId, pit));
            pit = response.path("pit_id").asText(pit);
            var candidates = coauthorCandidates(response);
            var cards = scholarCards(candidates);
            var visible = candidates.stream().filter(candidate -> cards.containsKey(candidate.id()))
                    .sorted(Comparator.comparingLong(Coauthor::count).reversed().thenComparing(Coauthor::id))
                    .toList();
            long offset = (long) (page - 1) * size;
            if (offset >= visible.size()) {
                return new CoauthorPage(List.of(), visible.size(), page, size, pit);
            }
            int from = (int) offset;
            int to = Math.min(from + size, visible.size());
            var items = visible.subList(from, to).stream().map(candidate -> cards.get(candidate.id())).toList();
            return new CoauthorPage(items, visible.size(), page, size, pit);
        } catch (RestClientException | IllegalArgumentException failure) {
            throw new Unavailable("合作者索引不可用", failure);
        }
    }

    /** 深页延续同一个 PIT，避免越过索引窗口并在单次请求内保持稳定顺序。 */
    private OutputPage deepPage(Map<String, Object> filter, long offset, int size) {
        String pit = null;
        try {
            // ES 8 的 _pit 打开接口不接受 allow_partial_search_results 参数，该参数只用于 _search。
            var opened = client.post().uri("/asp_outputs/_pit?keep_alive=30s")
                    .retrieve().body(JsonNode.class);
            if (opened == null || !opened.path("id").isTextual()) {
                throw new Unavailable("无法打开门户成果快照");
            }
            pit = opened.get("id").asText();
            var count = pitPage(pit, filter, 0, null);
            count.put("track_total_hits", true);
            var initial = query("", count);
            pit = initial.path("pit_id").asText(pit);
            long total = total(initial);
            if (offset >= total) {
                return new OutputPage(List.of(), total);
            }
            JsonNode after = null;
            long skipped = 0;
            while (skipped < offset) {
                int batch = (int) Math.min(500, offset - skipped);
                var response = query("", pitPage(pit, filter, batch, after));
                pit = response.path("pit_id").asText(pit);
                var hits = hits(response);
                if (hits.size() < batch) {
                    return new OutputPage(List.of(), total);
                }
                skipped += hits.size();
                after = hits.get(hits.size() - 1).required("sort");
            }
            var response = query("", pitPage(pit, filter, size, after));
            pit = response.path("pit_id").asText(pit);
            return new OutputPage(summaries(hits(response)), total);
        } catch (RestClientException failure) {
            throw new Unavailable("门户成果快照不可用", failure);
        } finally {
            if (pit != null) {
                try {
                    client.method(org.springframework.http.HttpMethod.DELETE).uri("/_pit").body(Map.of("id", pit))
                            .retrieve().toBodilessEntity();
                } catch (RestClientException ignored) {
                    // 关闭请求失败时由 Elasticsearch 在保活到期后释放。
                }
            }
        }
    }

    private String openPit() {
        try {
            var response = client.post().uri("/asp_outputs/_pit?keep_alive=2m")
                    .retrieve().body(JsonNode.class);
            String id = response == null ? null : response.path("id").asText(null);
            if (id == null || id.isBlank()) {
                throw new Unavailable("无法打开合作者成果快照");
            }
            return id;
        } catch (RestClientException failure) {
            throw new Unavailable("合作者成果快照不可用", failure);
        }
    }

    private JsonNode queryPit(String pit, Map<String, Object> request) {
        try {
            var response = client.post().uri("/_search?allow_partial_search_results=false")
                    .body(request).retrieve().body(JsonNode.class);
            if (response == null || response.path("timed_out").asBoolean()
                    || response.path("_shards").path("failed").asInt() > 0) {
                throw new Unavailable("合作者成果快照查询未完成");
            }
            return response;
        } catch (RestClientException failure) {
            throw new Unavailable("合作者成果快照不可用", failure);
        }
    }

    private static Map<String, Object> coauthorRequest(String scholarId, String pit) {
        var coauthors = new LinkedHashMap<String, Object>();
        coauthors.put("filter", Map.of("bool", Map.of("must_not",
                List.of(Map.of("term", Map.of("authors.scholar_id", scholarId))))));
        coauthors.put("aggs", Map.of("by_scholar", Map.of(
                "terms", Map.of("field", "authors.scholar_id", "size", 10_000,
                        "order", Map.of("_count", "desc", "_key", "asc")),
                // 反向聚合按成果根文档计数，避免同一成果多条作者机构记录重复计数。
                "aggs", Map.of("output_count", Map.of("reverse_nested", Map.of())))));
        var nested = Map.of("nested", Map.of("path", "authors"), "aggs", Map.of("coauthors", coauthors));
        return Map.of("pit", Map.of("id", pit, "keep_alive", "2m"), "size", 0,
                "track_total_hits", false, "query", visibleOutputs(scholarId, null),
                "aggs", Map.of("authors", nested));
    }

    private static List<Coauthor> coauthorCandidates(JsonNode response) {
        var buckets = response.path("aggregations").path("authors").path("coauthors")
                .path("by_scholar").path("buckets");
        if (!buckets.isArray()) {
            throw new Unavailable("合作者聚合响应不完整");
        }
        var candidates = new ArrayList<Coauthor>();
        for (var bucket : buckets) {
            String id = bucket.path("key").asText("");
            long count = bucket.path("output_count").path("doc_count")
                    .asLong(bucket.path("doc_count").asLong(-1));
            if (!id.isBlank() && count >= 0) {
                candidates.add(new Coauthor(id, count));
            }
        }
        return candidates;
    }

    private Map<String, Author> scholarCards(List<Coauthor> candidates) {
        if (candidates.isEmpty()) {
            return Map.of();
        }
        var ids = candidates.stream().map(Coauthor::id).toList();
        var body = Map.of("query", Map.of("terms", Map.of("scholar_id", ids)),
                "size", ids.size(), "track_total_hits", false,
                "sort", List.of(Map.of("scholar_id", "asc")),
                "_source", List.of("scholar_id", "name", "institution_name", "claim_status"));
        var response = query("asp_scholars", body);
        var hits = hits(response);
        var result = new java.util.LinkedHashMap<String, Author>();
        for (var hit : hits) {
            var source = hit.required("_source");
            String state = source.required("claim_status").asText();
            if (!List.of("claimed", "unclaimed").contains(state)) {
                throw new Unavailable("学者状态未发布");
            }
            var institutions = new ArrayList<String>();
            var names = source.path("institution_name");
            if (names.isTextual()) {
                institutions.add(names.asText());
            } else {
                names.forEach(name -> institutions.add(name.asText()));
            }
            String id = source.required("scholar_id").asText();
            result.put(id, new Author(id, source.required("name").asText(), List.copyOf(institutions), state));
        }
        return result;
    }

    private record Coauthor(String id, long count) {}

    private static Map<String, Object> pitPage(String pit, Map<String, Object> filter, int size, JsonNode after) {
        var request = new LinkedHashMap<String, Object>();
        request.put("pit", Map.of("id", pit, "keep_alive", "30s"));
        request.put("query", filter);
        request.put("size", size);
        request.put("sort", sortByDate());
        if (after != null) {
            request.put("search_after", after);
        }
        return request;
    }

    private static List<Map<String, ?>> sortByDate() {
        return List.of(Map.of("publish_date", Map.of("order", "desc", "missing", "_last")), Map.of("output_id", "asc"));
    }

    private static Map<String, Object> visibleOutputs(String id, String type) {
        var filters = new ArrayList<Map<String, Object>>();
        filters.add(Map.of("term", Map.of("is_deleted", false)));
        if (id != null) {
            filters.add(byAuthor(id));
        }
        if (type != null) {
            filters.add(Map.of("term", Map.of("output_type", type)));
        }
        return Map.of("bool", Map.of("filter", filters, "must_not", List.of(Map.of("exists", Map.of("field", "merged_into")))));
    }

    private static Map<String, Object> byAuthor(String id) {
        return Map.of("nested", Map.of("path", "authors", "query", Map.of("term", Map.of("authors.scholar_id", id))));
    }

    private static List<IndexedOutput> summaries(JsonNode hits) {
        var items = new ArrayList<IndexedOutput>();
        for (var hit : hits) {
            var source = hit.required("_source");
            var value = source.path("publish_date");
            var date = value.isTextual() ? new RelatedDate(value.asText(), source.required("date_precision").asText())
                    : new RelatedDate(null, "unknown");
            var citations = source.path("citation_count");
            Map<String, String> names = new LinkedHashMap<>();
            Map<String, LinkedHashSet<String>> institutions = new LinkedHashMap<>();
            for (var author : source.path("authors")) {
                String id = author.required("scholar_id").asText();
                names.putIfAbsent(id, author.required("name").asText());
                var sites = institutions.computeIfAbsent(id, key -> new LinkedHashSet<>());
                var institution = author.path("affiliation_raw");
                if (institution.isTextual()) {
                    sites.add(institution.asText());
                }
            }
            var authors = names.entrySet().stream().map(entry -> new SignedAuthor(entry.getKey(), entry.getValue(),
                    List.copyOf(institutions.get(entry.getKey())))).toList();
            items.add(new IndexedOutput(source.required("output_id").asText(), source.required("output_type").asText(),
                    source.required("title").asText(), date, citations.isIntegralNumber() ? citations.asLong() : null, authors));
        }
        return List.copyOf(items);
    }

    private JsonNode query(String alias, Map<String, Object> request) {
        String path = alias.isEmpty() ? "" : "/" + alias;
        try {
            var response = client.post().uri(path + "/_search?allow_partial_search_results=false")
                    .body(request).retrieve().body(JsonNode.class);
            if (response == null || response.path("timed_out").asBoolean()
                    || response.path("_shards").path("failed").asInt() > 0) {
                throw new Unavailable("成果投影查询未完成");
            }
            return response;
        } catch (RestClientException failure) {
            throw new Unavailable("成果投影不可用", failure);
        }
    }

    private static JsonNode hits(JsonNode response) {
        var result = response.path("hits").path("hits");
        if (!result.isArray()) {
            throw new Unavailable("成果投影响应不完整");
        }
        return result;
    }

    private static long total(JsonNode response) {
        var total = response.path("hits").path("total").path("value");
        if (!total.isIntegralNumber()) {
            throw new Unavailable("成果投影总数不完整");
        }
        return total.asLong();
    }
}
