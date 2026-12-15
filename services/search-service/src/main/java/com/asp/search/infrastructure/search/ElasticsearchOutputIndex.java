package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs;
import com.asp.search.application.SearchOutputs.Slice;
import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.domain.OutputSearch.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Elasticsearch 查询入口。只从读别名打开 PIT，后续请求沿用原快照。 */
@Component
class ElasticsearchOutputIndex implements SearchOutputs.Index {
    private static final String READ_ALIAS = "asp_outputs";
    private static final String SCHOLAR_ALIAS = "asp_scholars";
    private static final String KEEP_ALIVE = "2m";
    private static final int FACET_BATCH = 500;
    private static final Logger LOG = LoggerFactory.getLogger(ElasticsearchOutputIndex.class);
    private static final Map<Facet, String> FIELDS = Map.of(
            Facet.type, "output_type", Facet.field, "field_codes",
            Facet.institutionId, "institution_ids", Facet.year, "publish_year");
    private final RestClient client;

    ElasticsearchOutputIndex(RestClient elasticsearchClient) {
        client = elasticsearchClient;
    }

    @Override
    public String open() {
        try {
            var alias = client.get().uri("/_alias/{alias}", READ_ALIAS).retrieve().body(JsonNode.class);
            if (alias.size() != 1 || !alias.fieldNames().next().matches("asp_outputs_v[1-9][0-9]*")) {
                throw new Unavailable("成果读别名必须指向唯一版本化索引");
            }
            return client.post().uri("/{alias}/_pit?keep_alive={keepAlive}", READ_ALIAS, KEEP_ALIVE)
                    .retrieve().body(JsonNode.class).required("id").asText();
        } catch (RestClientException failure) {
            throw new Unavailable("无法从成果读别名打开 PIT", failure);
        }
    }

    @Override
    public Slice search(String pit, Request request, int offset, JsonNode after) {
        var query = query(request.criteria());
        var body = new LinkedHashMap<String, Object>();
        body.put("query", query);
        body.put("track_total_hits", true);
        body.put("size", request.size());
        body.put("sort", sort(request.criteria().sort()));
        if (after != null) {
            body.put("search_after", after);
        } else {
            body.put("from", offset);
        }
        if (!request.facets().isEmpty()) {
            var aggs = new EnumMap<Facet, Object>(Facet.class);
            request.facets().forEach(facet -> aggs.put(facet, aggregation(facet, null)));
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
            var buckets = new ArrayList<Bucket>();
            facets.put(facet, buckets);
            if (!request.facets().contains(facet)) {
                continue;
            }
            var group = result.required("aggregations").required(facet.name());
            while (true) {
                var page = group.required("buckets");
                for (var bucket : page) {
                    buckets.add(new Bucket(bucket.required("key").required("value").asText(),
                            bucket.required("doc_count").asLong()));
                }
                if (page.size() < FACET_BATCH || !group.has("after_key")) {
                    break;
                }
                // composite 按键逐批读取，避免 terms 的分片误差和截断。
                var more = execute(pit, Map.of("query", query, "size", 0,
                        "aggs", Map.of(facet, aggregation(facet, group.required("after_key")))), after != null);
                pit = more.required("pit_id").asText();
                group = more.required("aggregations").required(facet.name());
            }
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
            if (continuation && failure.getStatusCode().value() == 404) {
                throw new InvalidQuery("cursor", "snapshot_unavailable_restart_search");
            }
            throw new Unavailable("Elasticsearch 搜索失败", failure);
        } catch (RestClientException failure) {
            throw new Unavailable("Elasticsearch 搜索失败", failure);
        }
    }

    @Override
    public void close(String pit) {
        try {
            client.method(org.springframework.http.HttpMethod.DELETE).uri("/_pit")
                    .body(Map.of("id", pit)).retrieve().toBodilessEntity();
        } catch (RestClientException failure) {
            LOG.debug("PIT 将按保活时限自动清理", failure);
        }
    }

    private static Map<String, Object> query(Criteria criteria) {
        var filters = new ArrayList<Object>();
        terms(filters, Facet.type, criteria.types());
        terms(filters, Facet.field, criteria.fields());
        terms(filters, Facet.institutionId, criteria.institutions());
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
            var text = Map.of("multi_match", Map.of("query", criteria.q(), "fields",
                    List.of("title^3", "abstract", "keywords_text", "venue", "author_names_text")));
            var affiliation = Map.of("nested", Map.of("path", "authors",
                    "query", Map.of("match", Map.of("authors.affiliation_raw", criteria.q()))));
            bool.put("must", List.of(Map.of("bool",
                    Map.of("should", List.of(text, affiliation), "minimum_should_match", 1))));
        }
        return Map.of("bool", bool);
    }

    private static void terms(List<Object> filters, Facet facet, List<String> values) {
        if (!values.isEmpty()) {
            filters.add(Map.of("terms", Map.of(FIELDS.get(facet), values)));
        }
    }

    private static List<Object> sort(Sort sort) {
        List<Object> order = new ArrayList<>();
        switch (sort) {
            case citations -> order.add(Map.of("citation_count", Map.of("order", "desc", "missing", -1)));
            case recency -> order.add(Map.of("publish_date", Map.of("order", "desc", "missing", "_last")));
            case relevance -> { }
        }
        order.add(Map.of("_score", "desc"));
        order.add(Map.of("output_id", "asc"));
        return order;
    }

    private static Object aggregation(Facet facet, JsonNode after) {
        var composite = new LinkedHashMap<String, Object>();
        composite.put("size", FACET_BATCH);
        composite.put("sources", List.of(Map.of("value", Map.of("terms", Map.of("field", FIELDS.get(facet))))));
        if (after != null) {
            composite.put("after", after);
        }
        return Map.of("composite", composite);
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
}
