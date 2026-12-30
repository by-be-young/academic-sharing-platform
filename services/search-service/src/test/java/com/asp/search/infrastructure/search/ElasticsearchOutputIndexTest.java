package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.Facet;
import com.asp.search.domain.OutputSearch.Bucket;
import com.asp.search.domain.OutputSearch.RelatedDate;
import com.asp.search.domain.OutputSearch.Request;
import com.asp.search.domain.OutputSearch.SearchIn;
import com.asp.search.domain.OutputSearch.Sort;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.*;

/** 校验从成果快照和学者投影得到的公开响应字段。 */
class ElasticsearchOutputIndexTest {
    private static final String OUTPUT_SEARCH = "/_search?allow_partial_search_results=false";
    private static final String SCHOLAR_SEARCH = "/asp_scholars" + OUTPUT_SEARCH;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OUTPUTS = """
            {"pit_id":"fixture-pit","timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":1},"hits":[
              {"sort":["101",1],"_source":{"output_id":"101","output_type":"paper","title":"合成成果","publish_date":null,
                "date_precision":"unknown","authors":[{"scholar_id":"1","name":"样本甲"},{"scholar_id":"2","name":"样本乙"},
                 {"scholar_id":"1","name":"样本甲","affiliation_raw":"样本机构"}]}}
            ]}}
            """;
    private static final Request QUERY = new Request(new Criteria("", List.of("paper"), List.of(), List.of(),
            null, null, Sort.relevance), List.of(), 1, 20, null);
    private static final Instant NOW = Instant.parse("2026-12-29T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final RankingConfig RANKING = new RankingConfig(0.6, 0.3, 0.1, 180, 10000, "rank-test-v1");
    private static final String SCHOLARS = """
            {"timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":2},"hits":[
              {"_source":{"scholar_id":"2","claim_status":"unclaimed"}},
              {"_source":{"scholar_id":"1","claim_status":"claimed"}}
            ]}}
            """;

    @Test
    void mapsUnknownDateAndBatchesEachAuthorsPublishedClaimState() throws IOException {
        try (var es = new EsFixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":2},"hits":[
                  {"_source":{"scholar_id":"2","claim_status":"unclaimed"}},
                  {"_source":{"scholar_id":"1","claim_status":"claimed"}}
                ]}}
                """)) {
            var item = es.index.search("fixture-pit", QUERY, 0, null).items().getFirst();
            assertEquals(new RelatedDate(null, "unknown"), item.relatedDate());
            assertEquals(JSON.readTree("""
                    {"value":null,"precision":"unknown"}
                    """), JSON.valueToTree(item).path("relatedDate"));
            assertEquals(List.of("claimed", "unclaimed"), item.authors().stream().map(a -> a.claimState()).toList());
            assertEquals(List.of("样本机构"), item.authors().getFirst().institutionNames());
            assertEquals(2, es.requests.size());
            var outputBody = JSON.readTree(es.requests.getFirst().body());
            assertEquals(1, outputBody.get("sort").size());
            assertTrue(outputBody.at("/sort/0").has("output_id"));
            assertTrue(outputBody.at("/query/function_score").isMissingNode());
            assertFalse(outputBody.get("_source").toString().contains("abstract"));
            var batch = es.requests.getLast();
            assertEquals(SCHOLAR_SEARCH, batch.path());
            assertEquals("POST", batch.method());
            assertEquals(JSON.readTree("""
                    {"query":{"terms":{"scholar_id":["1","2"]}},"size":2,"track_total_hits":true,
                     "_source":["scholar_id","claim_status"]}
                    """), JSON.readTree(batch.body()));
        }
    }

    @Test
    void incompletePublishedClaimStateFailsInsteadOfGuessing() throws IOException {
        try (var es = new EsFixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":1},"hits":[
                  {"_source":{"scholar_id":"1","claim_status":"claimed"}}
                ]}}
                """)) {
            assertThrows(Unavailable.class, () -> es.index.search("fixture-pit", QUERY, 0, null));
            assertEquals(List.of(OUTPUT_SEARCH, SCHOLAR_SEARCH), es.requests.stream().map(Call::path).toList());
        }
    }

    /** 带过滤条件的续页保留排序与分面，按最新 PIT 关闭。 */
    @Test
    void checksFacetAndStableSortAcrossPages() throws IOException {
        try (var es = new EsFixture("{}", """
                {"pit_id":"new","timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":2},"hits":[]},
                 "aggregations":{"type":{"buckets":[{"key":{"value":"paper"},"doc_count":2}]}}}
                """)) {
            var pit = es.index.open();
            assertEquals("pit-1", pit);
            var after = JSON.readTree("[9,1,2]");
            for (var sort : List.of(Sort.citations, Sort.recency)) {
                var filter = new Criteria("样本", List.of("paper"), List.of("AI"), List.of("1"), 2020, 2025, sort);
                var slice = es.index.search(pit, new Request(filter, List.of(Facet.type), null, 2, "fixture"), 0, after);
                assertEquals(List.of(new Bucket("paper", 2)), slice.facets().get(Facet.type));
                var body = JSON.readTree(es.requests.getLast().body());
                assertEquals(after, body.get("search_after"));
                assertFalse(body.has("from"));
                assertEquals(4, body.at("/query/bool/filter").size());
                assertEquals("output_type", body.at("/aggs/type/terms/field").asText());
                assertFalse(body.at("/aggs/type").has("composite"));
                assertTrue(body.get("_source").isArray());
                assertEquals("asc", body.at("/sort/2/output_id").asText());
                assertEquals("desc", body.at(sort == Sort.citations
                        ? "/sort/0/citation_count/order" : "/sort/0/publish_date/order").asText());
                pit = slice.pit();
            }
            es.index.close(pit);
            assertEquals("DELETE", es.requests.getLast().method());
            assertEquals("new", JSON.readTree(es.requests.getLast().body()).get("id").asText());
        }
    }

    @Test
    void reusesPitAcrossRequestsWhenEnabled() throws IOException {
        try (var es = new EsFixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":2},"hits":[
                  {"_source":{"scholar_id":"2","claim_status":"unclaimed"}},
                  {"_source":{"scholar_id":"1","claim_status":"claimed"}}
                ]}}
                """, OUTPUTS, 10)) {
            String first = es.index.open();
            String second = es.index.open();
            assertEquals("pit-1", first);
            assertEquals("pit-1", second);
            assertTrue(es.requests.getFirst().path().startsWith("/asp_outputs/_stats/refresh"));
            assertEquals("/asp_outputs/_pit?keep_alive=2m", es.requests.get(1).path());
            assertEquals(3, es.requests.size());
            assertTrue(es.requests.getLast().path().startsWith("/asp_outputs/_stats/refresh"));
        }
    }

    /** 同一 refresh 代次内热点查询只打一次 ES；代次变化后缓存自动失效。 */
    @Test
    void cachesHotPageWithinRefreshGenerationAndInvalidatesOnNextGeneration() throws IOException {
        try (var es = new EsFixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"total":{"value":2},"hits":[
                  {"_source":{"scholar_id":"1","claim_status":"claimed"}},
                  {"_source":{"scholar_id":"2","claim_status":"unclaimed"}}
                ]}}
                """, OUTPUTS, 10)) {
            String pit = es.index.open();
            var first = es.index.search(pit, QUERY, 0, null);
            int afterFirst = es.requests.size();
            var second = es.index.search(pit, QUERY, 0, null);
            assertEquals(afterFirst, es.requests.size());
            assertEquals(first.items(), second.items());

            es.refreshGeneration = 2;
            String nextPit = es.index.open();
            assertNotEquals(pit, nextPit);
            es.index.search(nextPit, QUERY, 0, null);
            assertTrue(es.requests.size() > afterFirst + 2);
        }
    }

    /** 目录卡片兼容单机构和多机构，分面按过滤后的聚合结果返回。 */
    @Test
    void mapsPublicDirectory() throws IOException {
        try (var es = new EsFixture("""
                {"hits":{"total":{"value":2},"hits":[
                  {"_source":{"scholar_id":"1","name":"林一","institution_name":"甲校","claim_status":"unclaimed"}},
                  {"_source":{"scholar_id":"2","name":"林一","institution_name":["乙校"],"claim_status":"claimed"}}
                ]},"aggregations":{"field":{"buckets":[{"key":"AI","doc_count":2}]}}}
                """)) {
            var page = es.directory.search(new com.asp.search.application.SearchScholars.Query(
                    "林一", List.of("11","12"), List.of("AI"), "name", List.of("field"), 1, 20));
            assertEquals(2, page.total());
            assertEquals(List.of("甲校"), page.items().getFirst().institutionNames());
            assertEquals(List.of("乙校"), page.items().getLast().institutionNames());
            assertEquals(2, page.facets().getFirst().buckets().getFirst().count());
            var body = JSON.readTree(es.requests.getFirst().body());
            assertEquals(2, body.at("/query/bool/filter").size());
            assertEquals("asc", body.at("/sort/1/scholar_id").asText());
        }
    }

    /** 相关性排序经 function_score 叠加完整短语优先层、引用量对数归一与时间指数衰减，参数全部来自配置与时钟。 */
    @Test
    void relevanceQueryAppliesConfiguredFunctionScore() throws IOException {
        try (var es = new EsFixture(SCHOLARS, OUTPUTS, 10)) {
            var criteria = new Criteria("样本", List.of("paper"), List.of(), List.of(), null, null, Sort.relevance);
            es.index.search(es.index.open(), new Request(criteria, List.of(), 1, 20, null), 0, null);
            var body = outputBody(es);
            assertEquals("样本", body.at("/query/function_score/query/bool/must/0/bool/should/0/multi_match/query").asText());
            assertEquals("3<75%", body.at("/query/function_score/query/bool/must/0/bool/should/0/multi_match/minimum_should_match").asText());
            assertEquals("sum", body.at("/query/function_score/score_mode").asText());
            assertEquals("replace", body.at("/query/function_score/boost_mode").asText());
            var functions = body.at("/query/function_score/functions");
            assertEquals(2, functions.size());
            assertEquals("样本", functions.at("/0/filter/match_phrase/title").asText());
            assertEquals(RANKING.w1() + RANKING.w2() + RANKING.w3(), functions.at("/0/weight").asDouble(), 1e-9);
            var script = functions.at("/1/script_score/script");
            assertTrue(script.path("source").asText().contains("Math.exp(-days / params.tauDays)"));
            var params = script.path("params");
            assertEquals(RANKING.w1(), params.path("w1").asDouble(), 1e-9);
            assertEquals(RANKING.w2(), params.path("w2").asDouble(), 1e-9);
            assertEquals(RANKING.w3(), params.path("w3").asDouble(), 1e-9);
            assertEquals(RANKING.tauDays(), params.path("tauDays").asDouble(), 1e-9);
            assertEquals(Math.log1p(RANKING.maxCitation()), params.path("logMaxCitation").asDouble(), 1e-9);
            assertEquals(NOW.toEpochMilli(), params.path("nowMillis").asLong());
            assertEquals("desc", body.at("/sort/0/_score").asText());
            assertEquals("asc", body.at("/sort/1/output_id").asText());
            // 完整短语命中的优先权重严格大于任一未命中短语的成果基础分上限（w1+w2+w3），保证短语命中整体在前。
            double baseCeiling = RANKING.w1() + RANKING.w2() + RANKING.w3();
            assertTrue(functions.at("/0/weight").asDouble() >= baseCeiling);
        }
    }

    /** 改配置不改代码：更换权重/τ/maxCitation 后请求参数随之变化，按 SPEC-SRCH-002 公式排序结果翻转。 */
    @Test
    void changedRankingConfigChangesScoringAndOrder() throws IOException {
        var tuned = new RankingConfig(0.2, 0.5, 0.3, 90, 5000, "rank-test-v2");
        try (var base = new EsFixture(SCHOLARS, OUTPUTS, 10);
             var changed = new EsFixture(SCHOLARS, OUTPUTS, 10, tuned)) {
            var criteria = new Criteria("样本", List.of(), List.of(), List.of(), null, null, Sort.relevance);
            base.index.search(base.index.open(), new Request(criteria, List.of(), 1, 20, null), 0, null);
            changed.index.search(changed.index.open(), new Request(criteria, List.of(), 1, 20, null), 0, null);
            var baseParams = outputBody(base).at("/query/function_score/functions/1/script_score/script/params");
            var tunedParams = outputBody(changed).at("/query/function_score/functions/1/script_score/script/params");
            assertEquals(0.6, baseParams.path("w1").asDouble(), 1e-9);
            assertEquals(0.2, tunedParams.path("w1").asDouble(), 1e-9);
            assertEquals(180.0, baseParams.path("tauDays").asDouble(), 1e-9);
            assertEquals(90.0, tunedParams.path("tauDays").asDouble(), 1e-9);
            assertEquals(Math.log1p(10000), baseParams.path("logMaxCitation").asDouble(), 1e-9);
            assertEquals(Math.log1p(5000), tunedParams.path("logMaxCitation").asDouble(), 1e-9);
            assertEquals(0.6 + 0.3 + 0.1, outputBody(base).at("/query/function_score/functions/0/weight").asDouble(), 1e-9);
            assertEquals(0.2 + 0.5 + 0.3, outputBody(changed).at("/query/function_score/functions/0/weight").asDouble(), 1e-9);
            // 参考计算与 Painless 脚本同式：高分低引的新论文与低分高引的旧论文在两组配置下先后翻转。
            assertTrue(score(baseParams, 8.0, 5, 30) > score(baseParams, 0.5, 5000, 700));
            assertTrue(score(tunedParams, 0.5, 5000, 700) > score(tunedParams, 8.0, 5, 30));
        }
    }

    /** 手动检索范围只改变关键词查询目标与短语优先字段，过滤条件与分页排序保持一致。 */
    @Test
    void appliesSelectedSearchScopeToTextQuery() throws IOException {
        try (var es = new EsFixture(SCHOLARS, OUTPUTS)) {
            for (var scope : List.of(SearchIn.title, SearchIn.author, SearchIn.keyword, SearchIn.institution)) {
                es.requests.clear();
                var criteria = new Criteria("刘一飞", List.of("paper"), List.of(), List.of(),
                        null, null, Sort.relevance, scope);
                es.index.search(es.index.open(), new Request(criteria, List.of(), 1, 20, null), 0, null);
                var must = outputBody(es).at("/query/function_score/query/bool/must/0");
                var functions = outputBody(es).at("/query/function_score/functions");
                switch (scope) {
                    case title -> {
                        assertEquals("刘一飞", must.at("/multi_match/query").asText());
                        assertEquals(List.of("title^3"), JSON.convertValue(must.at("/multi_match/fields"), List.class));
                        assertEquals("3<75%", must.at("/multi_match/minimum_should_match").asText());
                        assertEquals(2, functions.size());
                        assertEquals("刘一飞", functions.at("/0/filter/match_phrase/title").asText());
                        assertFalse(functions.at("/0/weight").isMissingNode());
                    }
                    case author -> {
                        assertEquals("*刘一飞*", must.at("/bool/should/0/wildcard/author_names_text.keyword/value").asText());
                        assertEquals("and", must.at("/bool/should/1/match/author_names_text/operator").asText());
                        assertEquals("authors", must.at("/bool/should/2/nested/path").asText());
                        assertEquals("刘一飞", must.at("/bool/should/2/nested/query/match/authors.name/query").asText());
                        assertEquals(1, functions.size());
                        assertTrue(functions.at("/0/script_score").isObject());
                    }
                    case keyword -> {
                        assertTrue(must.at("/multi_match/fields").toString().contains("keywords_text^2"));
                        assertTrue(must.at("/multi_match/fields").toString().contains("abstract"));
                        assertEquals("3<75%", must.at("/multi_match/minimum_should_match").asText());
                        assertEquals("刘一飞", functions.at("/0/filter/match_phrase/keywords_text").asText());
                    }
                    case institution -> {
                        assertEquals("authors", must.at("/nested/path").asText());
                        assertEquals("刘一飞", must.at("/nested/query/match/authors.affiliation_raw").asText());
                        assertEquals(1, functions.size());
                        assertTrue(functions.at("/0/script_score").isObject());
                    }
                    default -> fail("unexpected scope " + scope);
                }
            }
        }
    }

    private static double score(JsonNode params, double textScore, long citations, long daysAgo) {
        double text = textScore / (1.0 + textScore);
        double cites = citations > 0 ? Math.log1p(citations) / params.path("logMaxCitation").asDouble() : 0;
        double recency = Math.exp(-daysAgo / params.path("tauDays").asDouble());
        return params.path("w1").asDouble() * text + params.path("w2").asDouble() * cites
                + params.path("w3").asDouble() * recency;
    }

    private static JsonNode outputBody(EsFixture es) throws IOException {
        return JSON.readTree(es.requests.stream().filter(call -> call.path().equals(OUTPUT_SEARCH))
                .findFirst().orElseThrow().body());
    }

    /** 两个字符串哈希相同，首个查询阻塞时，另一个查询仍应到达 ES。 */
    @Test
    void collidingKeysDoNotSerializeRemoteSearches() throws Exception {
        try (var es = new EsFixture(SCHOLARS, OUTPUTS, 10);
             var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var pit = es.index.open();
            var first = keyword("Aa");
            var second = keyword("BB");
            assertEquals(first.criteria().hashCode(), second.criteria().hashCode());
            var arrived = new CountDownLatch(2);
            var release = new CountDownLatch(1);
            es.beforeSearch = () -> {
                arrived.countDown();
                try {
                    release.await(8, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };
            var a = workers.submit(() -> es.index.search(pit, first, 0, null));
            var b = workers.submit(() -> es.index.search(pit, second, 0, null));
            var duplicate = workers.submit(() -> es.index.search(pit, first, 0, null));
            try {
                assertTrue(arrived.await(3, TimeUnit.SECONDS), "不同检索条件相互阻塞");
            } finally {
                release.countDown();
            }
            assertSame(a.get(), duplicate.get());
            assertEquals(1, b.get().total());
            assertEquals(2, es.requests.stream().filter(c -> OUTPUT_SEARCH.equals(c.path())).count());
        }
    }

    /** 本次投影不完整时保持原错误语义，后续请求可重新访问 ES。 */
    @Test
    void failedPageIsNotCached() throws IOException {
        try (var es = new EsFixture(SCHOLARS, OUTPUTS, 10)) {
            var pit = es.index.open();
            es.failNextSearch.set(true);
            assertThrows(Unavailable.class, () -> es.index.search(pit, QUERY, 0, null));
            var recovered = es.index.search(pit, QUERY, 0, null);
            assertEquals(1, recovered.total());
            assertSame(recovered, es.index.search(pit, QUERY, 0, null));
            assertEquals(2, es.requests.stream().filter(c -> OUTPUT_SEARCH.equals(c.path())).count());
        }
    }

    private static Request keyword(String q) {
        return new Request(new Criteria(q, List.of("paper"), List.of(), List.of(),
                null, null, Sort.relevance), List.of(), 1, 10, null);
    }

    private record Call(String path, String method, String body) {}

    /** 用本地 HTTP 桩复现两个读请求，验证请求体和实际反序列化。 */
    private static final class EsFixture implements AutoCloseable {
        private final List<Call> requests = new CopyOnWriteArrayList<>();
        private final HttpServer server;
        private final ElasticsearchOutputIndex index;
        private final ElasticsearchScholarIndex directory;
        private final AtomicBoolean failNextSearch = new AtomicBoolean();
        private volatile Runnable beforeSearch = () -> {};
        private volatile long refreshGeneration = 1;

        private EsFixture(String scholars) throws IOException {
            this(scholars, OUTPUTS, 0);
        }

        private EsFixture(String scholars, String outputs) throws IOException {
            this(scholars, outputs, 0);
        }

        private EsFixture(String scholars, String outputs, long pitReuseSeconds) throws IOException {
            this(scholars, outputs, pitReuseSeconds, RANKING);
        }

        private EsFixture(String scholars, String outputs, long pitReuseSeconds, RankingConfig ranking) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(command -> Thread.startVirtualThread(command));
            server.createContext("/", exchange -> {
                try (exchange) {
                    var path = exchange.getRequestURI().toString();
                    requests.add(new Call(path, exchange.getRequestMethod(),
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                    if (OUTPUT_SEARCH.equals(path)) beforeSearch.run();
                    var response = switch (path) {
                        case "/_alias/asp_outputs" -> "{\"asp_outputs_v1\":{}}";
                        case "/asp_outputs/_stats/refresh?filter_path=indices.*.primaries.refresh.total",
                             "/asp_outputs/_stats/refresh?filter_path=indices.%2A.primaries.refresh.total" ->
                                "{\"indices\":{\"asp_outputs_v1\":{\"primaries\":{\"refresh\":{\"total\":"
                                        + refreshGeneration + "}}}}}";
                        case "/asp_outputs/_pit?keep_alive=2m" -> "{\"id\":\"pit-" + refreshGeneration + "\"}";
                        case OUTPUT_SEARCH -> failNextSearch.getAndSet(false) ? "{\"timed_out\":true}" : outputs;
                        case SCHOLAR_SEARCH -> scholars;
                        default -> "{}";
                    };
                    var bytes = response.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            });
            server.start();
            var client = RestClient.builder().baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build();
            index = new ElasticsearchOutputIndex(client, FacetCache.disabled(), ranking, pitReuseSeconds, FIXED_CLOCK);
            directory = new ElasticsearchScholarIndex(client);
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
