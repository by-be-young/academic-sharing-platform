package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs;
import com.asp.search.application.SearchOutputs.Slice;
import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.domain.OutputSearch.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Clock;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Elasticsearch 查询入口。每次先读取读别名当前物理索引与 refresh 代次，
 * 同一代次内复用 PIT、分面和首页结果；索引切换或数据刷新后自动失效，保证新查询可见性。
 */
@Component
class ElasticsearchOutputIndex implements SearchOutputs.Index {
    private static final String READ_ALIAS = "asp_outputs";
    private static final String SCHOLAR_ALIAS = "asp_scholars";
    private static final String KEEP_ALIVE = "2m";
    /** 文本多字段检索的最低词项命中比例：≤3 个词须全部命中，>3 个词至少命中 75%（SPEC-SRCH-002 §2.2 B）。 */
    private static final String MIN_TEXT_MATCH = "3<75%";
    private static final int MAX_PAGE_CACHE = 1024;
    private static final int MAX_PIT_GENERATIONS = 128;
    private static final Logger LOG = LoggerFactory.getLogger(ElasticsearchOutputIndex.class);
    private static final Map<Facet, String> FIELDS = Map.of(
            Facet.type, "output_type", Facet.field, "field_codes",
            Facet.institutionId, "institution_ids", Facet.year, "publish_year");
    private static final Map<Facet, Integer> FACET_LIMITS = Map.of(
            Facet.type, 20, Facet.field, 500, Facet.institutionId, 200, Facet.year, 500);
    private static final List<String> OUTPUT_SOURCE_FIELDS = List.of(
            "output_id", "output_type", "title", "publish_date", "date_precision",
            "citation_count", "source_ids", "authors");
    /** 相关性打分脚本（SPEC-SRCH-002 §2.2 B）：权重、τ 与 maxCitation 全部由配置参数传入；缺失引用量按 0、缺失日期时间分量记 0。 */
    private static final String RANKING_SCRIPT = """
            double text = _score / (1.0 + _score);
            double cites = 0.0;
            if (doc['citation_count'].size() > 0) {
              long c = doc['citation_count'].value;
              if (c > 0 && params.logMaxCitation > 0.0) {
                cites = Math.log1p((double) c) / params.logMaxCitation;
              }
            }
            double recency = 0.0;
            if (doc['publish_date'].size() > 0) {
              double days = (params.nowMillis - doc['publish_date'].value.toInstant().toEpochMilli()) / 86400000.0;
              if (days < 0.0) {
                days = 0.0;
              }
              recency = Math.exp(-days / params.tauDays);
            }
            return params.w1 * text + params.w2 * cites + params.w3 * recency;
            """;

    private final RestClient client;
    private final FacetCache facetCache;
    private final RankingConfig ranking;
    private final Clock clock;
    private final long pitReuseNanos;
    private final Object pitLock = new Object();
    private final ConcurrentHashMap<String, String> pitGenerations = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<SliceKey, FutureTask<Slice>> pageCache = new ConcurrentHashMap<>();
    private volatile CachedPit currentPit;

    /** 生产装配：PIT 复用秒数可调，默认 90 秒（小于 ES 2 分钟 PIT 保活时限）；打分配置启动时加载。 */
    @Autowired
    ElasticsearchOutputIndex(RestClient elasticsearchClient, FacetCache facetCache, RankingConfig ranking,
                             @Value("${asp.search.pit-reuse-seconds:90}") long pitReuseSeconds) {
        this(elasticsearchClient, facetCache, ranking, pitReuseSeconds, Clock.systemUTC());
    }

    ElasticsearchOutputIndex(RestClient elasticsearchClient, FacetCache facetCache, RankingConfig ranking,
                             long pitReuseSeconds, Clock clock) {
        this.client = elasticsearchClient;
        this.facetCache = facetCache;
        this.ranking = ranking;
        this.clock = clock;
        this.pitReuseNanos = Math.max(0, pitReuseSeconds) * 1_000_000_000L;
    }

    @Override
    public String open() {
        var generation = readGeneration();
        String generationKey = generation.key();
        if (pitReuseNanos > 0) {
            var cached = currentPit;
            if (cached != null && cached.generation().equals(generationKey)
                    && System.nanoTime() < cached.expiresAt()) {
                return cached.id();
            }
        }
        synchronized (pitLock) {
            if (pitReuseNanos > 0) {
                var cached = currentPit;
                if (cached != null && cached.generation().equals(generationKey)
                        && System.nanoTime() < cached.expiresAt()) {
                    return cached.id();
                }
            }
            try {
                String id = client.post().uri("/{alias}/_pit?keep_alive={keepAlive}", READ_ALIAS, KEEP_ALIVE)
                        .retrieve().body(JsonNode.class).required("id").asText();
                if (pitReuseNanos > 0) {
                    currentPit = new CachedPit(id, generationKey, System.nanoTime() + pitReuseNanos);
                    pitGenerations.put(id, generationKey);
                    if (pitGenerations.size() > MAX_PIT_GENERATIONS) {
                        pitGenerations.keySet().removeIf(key -> !key.equals(id));
                    }
                    // 新一代快照建立后旧首页缓存不再命中；旧 PIT 保留给已签发游标按 2 分钟自然过期。
                    pageCache.clear();
                }
                return id;
            } catch (RestClientException failure) {
                throw new Unavailable("无法从成果读别名打开 PIT", failure);
            }
        }
    }

    /** 用一次轻量 stats 请求同时确认唯一读别名与 refresh 代次，替代每请求的 PIT 打开。 */
    private Generation readGeneration() {
        try {
            var stats = client.get()
                    .uri("/{alias}/_stats/refresh?filter_path=indices.*.primaries.refresh.total", READ_ALIAS)
                    .retrieve().body(JsonNode.class);
            var indices = stats == null ? null : stats.path("indices");
            if (indices == null || !indices.isObject() || indices.size() != 1) {
                throw new Unavailable("成果读别名必须指向唯一版本化索引");
            }
            String index = indices.fieldNames().next();
            if (!index.matches("asp_outputs_v[1-9][0-9]*")) {
                throw new Unavailable("成果读别名必须指向唯一版本化索引");
            }
            long refresh = indices.required(index).required("primaries").required("refresh").required("total").asLong();
            return new Generation(index, refresh);
        } catch (RestClientException failure) {
            throw new Unavailable("无法读取成果读别名状态", failure);
        }
    }

    @Override
    public Slice search(String pit, Request request, int offset, JsonNode after) {
        String generation = pitGenerations.getOrDefault(pit, pit);
        if (pitReuseNanos <= 0 || after != null) {
            return searchFresh(pit, generation, request, offset, after);
        }
        var facets = request.facets().stream().distinct().sorted().toList();
        var key = new SliceKey(generation, request.criteria(), facets, offset, request.size());
        var task = pageCache.get(key);
        if (task == null) {
            if (pageCache.size() >= MAX_PAGE_CACHE) {
                return searchFresh(pit, generation, request, offset, null);
            }
            // 桶锁内只登记任务。ES 查询及作者状态读取在锁外完成，避免不同键互相等待。
            task = pageCache.computeIfAbsent(key, ignored -> new FutureTask<>(
                    () -> searchFresh(pit, generation, request, offset, null)));
        }
        // 同一任务只有一个调用者执行，其他调用者复用结果，无需额外线程池。
        task.run();
        try {
            return task.get();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Unavailable("等待检索结果时中断", interrupted);
        } catch (ExecutionException failure) {
            // 不缓存失败，也不能误删刷新后同键的新任务。
            pageCache.remove(key, task);
            if (failure.getCause() instanceof RuntimeException cause) throw cause;
            if (failure.getCause() instanceof Error error) throw error;
            throw new Unavailable("检索任务失败", failure.getCause());
        }
    }

    private Slice searchFresh(String pit, String generation, Request request, int offset, JsonNode after) {
        var criteria = request.criteria();
        var requestedFacets = request.facets();
        Map<Facet, List<Bucket>> cachedFacets = requestedFacets.isEmpty()
                ? null : facetCache.get(generation, criteria, requestedFacets);
        boolean facetsCached = cachedFacets != null && cachedFacets.keySet().containsAll(requestedFacets);

        var query = query(criteria);
        var body = new LinkedHashMap<String, Object>();
        body.put("query", query);
        body.put("track_total_hits", true);
        body.put("size", request.size());
        body.put("_source", OUTPUT_SOURCE_FIELDS);
        body.put("sort", sort(criteria.sort(), !criteria.q().isEmpty()));
        if (after != null) {
            body.put("search_after", after);
        } else {
            body.put("from", offset);
        }
        if (!requestedFacets.isEmpty() && !facetsCached) {
            var aggs = new EnumMap<Facet, Object>(Facet.class);
            requestedFacets.forEach(facet -> aggs.put(facet, aggregation(facet)));
            body.put("aggs", aggs);
        }
        var result = execute(pit, body, after != null);
        pit = result.required("pit_id").asText();
        var hits = result.required("hits");
        var outputHits = hits.required("hits");
        var claimStates = claimStates(outputHits);
        List<Item> items = new ArrayList<>();
        JsonNode lastSort = null;
        for (var hit : outputHits) {
            items.add(item(hit.required("_source"), claimStates));
            lastSort = hit.required("sort");
        }
        long total = hits.required("total").required("value").asLong();
        var facets = new EnumMap<Facet, List<Bucket>>(Facet.class);
        for (var facet : Facet.values()) {
            if (!requestedFacets.contains(facet)) {
                facets.put(facet, new ArrayList<>());
            } else if (facetsCached) {
                facets.put(facet, new ArrayList<>(cachedFacets.getOrDefault(facet, List.of())));
            } else {
                facets.put(facet, buckets(result, facet));
            }
        }
        if (!requestedFacets.isEmpty() && !facetsCached) {
            facetCache.put(generation, criteria, requestedFacets, facets);
        }
        return new Slice(pit, items, total, lastSort, facets);
    }

    private JsonNode execute(String pit, Map<String, Object> query, boolean continuation) {
        var body = new LinkedHashMap<>(query);
        body.put("pit", Map.of("id", pit, "keep_alive", KEEP_ALIVE));
        try {
            var response = client.post().uri("/_search?allow_partial_search_results=false")
                    .body(body).retrieve().body(JsonNode.class);
            if (response.required("timed_out").asBoolean() || response.required("_shards").required("failed").asInt() != 0) {
                throw new Unavailable("Elasticsearch 返回不完整的检索结果");
            }
            return response;
        } catch (RestClientResponseException failure) {
            if (failure.getStatusCode().value() == 404) {
                invalidatePit(pit);
                if (continuation) {
                    throw new InvalidQuery("cursor", "snapshot_unavailable_restart_search");
                }
            }
            throw new Unavailable("Elasticsearch 搜索失败", failure);
        } catch (RestClientException failure) {
            throw new Unavailable("Elasticsearch 搜索失败", failure);
        }
    }

    @Override
    public void close(String pit) {
        if (pitReuseNanos > 0) {
            // 共享 PIT 可能仍被其他请求或游标引用；轮换后由 ES 按 2 分钟 keep_alive 回收。
            return;
        }
        try {
            client.method(org.springframework.http.HttpMethod.DELETE).uri("/_pit")
                    .body(Map.of("id", pit)).retrieve().toBodilessEntity();
        } catch (RestClientException failure) {
            LOG.debug("PIT 将按保活时限自动清理", failure);
        }
    }

    private void invalidatePit(String pit) {
        var cached = currentPit;
        if (cached == null || !cached.id().equals(pit)) {
            return;
        }
        synchronized (pitLock) {
            if (currentPit != null && currentPit.id().equals(pit)) {
                currentPit = null;
            }
        }
    }

    /**
     * 构造检索查询：排序为 relevance 且有关键词时，通过 function_score 叠加完整短语优先层、
     * 引用量对数归一与发表时间指数衰减（SPEC-SRCH-002 §2.2 B）；仅筛选（q 为空）时 _score 无文本意义，保持纯过滤查询。
     */
    private Map<String, Object> query(Criteria criteria) {
        var bool = filterAndText(criteria);
        if (criteria.sort() != Sort.relevance || criteria.q().isEmpty()) {
            return Map.of("bool", bool);
        }
        var params = new LinkedHashMap<String, Object>();
        params.put("w1", ranking.w1());
        params.put("w2", ranking.w2());
        params.put("w3", ranking.w3());
        params.put("tauDays", ranking.tauDays());
        params.put("logMaxCitation", ranking.logMaxCitation());
        params.put("nowMillis", clock.millis());
        var script = new LinkedHashMap<String, Object>();
        script.put("source", RANKING_SCRIPT);
        script.put("params", params);
        var functions = new ArrayList<Object>();
        var phraseField = phraseField(criteria.searchIn());
        if (phraseField != null) {
            // 完整短语命中整体优先：权重取 w1+w2+w3，严格大于任一未命中短语的成果的 script 上限。
            functions.add(Map.of("filter", Map.of("match_phrase", Map.of(phraseField, criteria.q())),
                    "weight", ranking.w1() + ranking.w2() + ranking.w3()));
        }
        functions.add(Map.of("script_score", Map.of("script", script)));
        var functionScore = new LinkedHashMap<String, Object>();
        functionScore.put("query", Map.of("bool", bool));
        functionScore.put("functions", functions);
        functionScore.put("score_mode", "sum");
        functionScore.put("boost_mode", "replace");
        return Map.of("function_score", functionScore);
    }

    /** 各检索范围中判定完整短语命中的字段；作者与机构范围按包含/分词匹配，不设短语优先层。 */
    private static String phraseField(SearchIn searchIn) {
        return switch (searchIn) {
            case title, all -> "title";
            case keyword -> "keywords_text";
            case author, institution -> null;
        };
    }

    private static Map<String, Object> filterAndText(Criteria criteria) {
        var filters = new ArrayList<Object>();
        terms(filters, Facet.type, criteria.types());
        terms(filters, Facet.field, criteria.fields());
        terms(filters, Facet.institutionId, criteria.institutions());
        if (!criteria.includeMock()) {
            filters.add(Map.of("term", Map.of("is_mock", false)));
        }
        var range = new LinkedHashMap<String, Integer>();
        if (criteria.yearFrom() != null) {
            range.put("gte", criteria.yearFrom());
        }
        if (criteria.yearTo() != null) {
            range.put("lte", criteria.yearTo());
        }
        if (!range.isEmpty()) {
            filters.add(Map.of("range", Map.of(FIELDS.get(Facet.year), range)));
        }
        var bool = new LinkedHashMap<String, Object>();
        bool.put("filter", filters);
        bool.put("must_not", List.of(Map.of("term", Map.of("is_deleted", true)),
                Map.of("exists", Map.of("field", "merged_into"))));
        if (!criteria.q().isEmpty()) {
            bool.put("must", List.of(textQuery(criteria)));
        }
        return bool;
    }

    /**
     * 按用户选择的检索范围构造关键词查询；默认 all 保留跨字段检索与机构嵌套匹配。
     * 文本多字段检索统一要求至少命中四分之三词项（不超过 3 个词时须全部命中），
     * 避免完整输入标题时被 new/from 等常见词扩张为近全库命中。
     */
    private static Map<String, Object> textQuery(Criteria criteria) {
        String q = criteria.q();
        return switch (criteria.searchIn()) {
            case title -> Map.of("multi_match", Map.of("query", q, "fields", List.of("title^3"),
                    "minimum_should_match", MIN_TEXT_MATCH));
            case author -> Map.of("bool", Map.of("should", List.of(
                    Map.of("wildcard", Map.of("author_names_text.keyword",
                            Map.of("value", "*" + escapeWildcard(q) + "*", "case_insensitive", true, "boost", 5))),
                    Map.of("match", Map.of("author_names_text", Map.of("query", q, "operator", "and"))),
                    Map.of("nested", Map.of("path", "authors",
                            "query", Map.of("match", Map.of("authors.name", Map.of("query", q, "operator", "and")))))),
                    "minimum_should_match", 1));
            case keyword -> Map.of("multi_match", Map.of("query", q,
                    "fields", List.of("keywords_text^2", "abstract", "venue"),
                    "minimum_should_match", MIN_TEXT_MATCH));
            case institution -> Map.of("nested", Map.of("path", "authors",
                    "query", Map.of("match", Map.of("authors.affiliation_raw", q))));
            case all -> {
                var text = Map.of("multi_match", Map.of("query", q, "fields",
                        List.of("title^3", "abstract", "keywords_text", "venue", "author_names_text"),
                        "minimum_should_match", MIN_TEXT_MATCH));
                var affiliation = Map.of("nested", Map.of("path", "authors",
                        "query", Map.of("match", Map.of("authors.affiliation_raw", q))));
                yield Map.of("bool", Map.of("should", List.of(text, affiliation), "minimum_should_match", 1));
            }
        };
    }

    /** 转义 wildcard 查询中的通配符，保证作者姓名按字面量做包含匹配。 */
    private static String escapeWildcard(String value) {
        return value.replace("\\", "\\\\").replace("*", "\\*").replace("?", "\\?");
    }

    private static void terms(List<Object> filters, Facet facet, List<String> values) {
        if (!values.isEmpty()) {
            filters.add(Map.of("terms", Map.of(FIELDS.get(facet), values)));
        }
    }

    private static List<Object> sort(Sort sort, boolean hasQuery) {
        List<Object> order = new ArrayList<>();
        switch (sort) {
            case citations -> order.add(Map.of("citation_count", Map.of("order", "desc", "missing", -1)));
            case recency -> order.add(Map.of("publish_date", Map.of("order", "desc", "missing", "_last")));
            case relevance -> { }
        }
        // 空查询的 _score 恒为 1，省略次排序键可避免 ES 为全部命中计算分数。
        if (hasQuery) {
            order.add(Map.of("_score", "desc"));
        }
        order.add(Map.of("output_id", "asc"));
        return order;
    }

    /** 单分片下 terms 聚合精确且一次返回，避免了高基数机构分面的多轮 composite 往返。 */
    private static Object aggregation(Facet facet) {
        var terms = new LinkedHashMap<String, Object>();
        terms.put("field", FIELDS.get(facet));
        terms.put("size", FACET_LIMITS.get(facet));
        terms.put("order", List.of(Map.of("_count", "desc"), Map.of("_key", "asc")));
        return Map.of("terms", terms);
    }

    private static List<Bucket> buckets(JsonNode result, Facet facet) {
        var page = result.required("aggregations").required(facet.name()).required("buckets");
        var buckets = new ArrayList<Bucket>();
        for (var bucket : page) {
            JsonNode key = bucket.required("key");
            if (key.isObject()) {
                key = key.path("value");
            }
            buckets.add(new Bucket(key.asText(), bucket.required("doc_count").asLong()));
        }
        return buckets;
    }

    /** 通过现有学者读别名批量补齐展示状态，避免伪造状态或跨域逐个取详情。 */
    private Map<String, String> claimStates(JsonNode outputHits) {
        Set<String> scholarIds = new LinkedHashSet<>();
        for (var hit : outputHits) {
            for (var author : hit.required("_source").path("authors")) {
                scholarIds.add(author.required("scholar_id").asText());
            }
        }
        if (scholarIds.isEmpty()) {
            return Map.of();
        }

        try {
            var result = client.post().uri("/{alias}/_search?allow_partial_search_results=false", SCHOLAR_ALIAS)
                    .body(Map.of("query", Map.of("terms", Map.of("scholar_id", scholarIds)),
                            "size", scholarIds.size(), "track_total_hits", true,
                            "_source", List.of("scholar_id", "claim_status")))
                    .retrieve().body(JsonNode.class);
            if (result == null || result.path("timed_out").asBoolean() || result.path("_shards").path("failed").asInt() != 0
                    || result.path("hits").path("total").path("value").asLong() != scholarIds.size()) {
                throw new Unavailable("学者认领状态投影不完整");
            }
            var states = new LinkedHashMap<String, String>();
            for (var hit : result.path("hits").path("hits")) {
                var source = hit.path("_source");
                String id = source.path("scholar_id").asText();
                String state = source.path("claim_status").asText();
                if ((!state.equals("claimed") && !state.equals("unclaimed")) || states.putIfAbsent(id, state) != null) {
                    throw new Unavailable("学者认领状态投影无效");
                }
            }
            if (!states.keySet().equals(scholarIds)) {
                throw new Unavailable("学者认领状态投影不完整");
            }
            return states;
        } catch (RestClientException failure) {
            throw new Unavailable("无法读取学者认领状态投影", failure);
        }
    }

    private static Item item(JsonNode source, Map<String, String> claimStates) {
        var authors = new LinkedHashMap<String, Author>();
        for (var row : source.path("authors")) {
            String id = row.required("scholar_id").asText();
            var author = authors.computeIfAbsent(id, key -> new Author(key, row.required("name").asText(),
                    new ArrayList<>(), claimStates.get(key)));
            var institution = row.path("affiliation_raw").asText("");
            if (!institution.isEmpty() && !author.institutionNames().contains(institution)) {
                author.institutionNames().add(institution);
            }
        }
        var date = source.path("publish_date");
        var citations = source.path("citation_count");
        int sources = source.path("source_ids").size();
        return new Item(source.required("output_id").asText(), source.required("output_type").asText(),
                source.required("title").asText(), List.copyOf(authors.values()),
                date.isMissingNode() || date.isNull() ? new RelatedDate(null, "unknown") : new RelatedDate(date.asText(),
                        source.required("date_precision").asText()),
                citations.isIntegralNumber() && citations.asInt() >= 0 ? citations.asInt() : null, sources,
                sources == 0 ? "none" : sources == 1 ? "single" : "multi");
    }

    private record Generation(String index, long refresh) {
        String key() {
            return index + ":" + refresh;
        }
    }

    private record CachedPit(String id, String generation, long expiresAt) {}
    private record SliceKey(String generation, Criteria criteria, List<Facet> facets, int offset, int size) {}
}