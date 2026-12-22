package com.asp.search.infrastructure.search;

import com.asp.search.application.SearchOutputs.Unavailable;
import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.Facet;
import com.asp.search.domain.OutputSearch.Bucket;
import com.asp.search.domain.OutputSearch.RelatedDate;
import com.asp.search.domain.OutputSearch.Request;
import com.asp.search.domain.OutputSearch.Sort;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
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
            assertEquals("first", pit);
            var after = JSON.readTree("[9,1,2]");
            for (var sort : List.of(Sort.citations, Sort.recency)) {
                var filter = new Criteria("样本", List.of("paper"), List.of("AI"), List.of("1"), 2020, 2025, sort);
                var slice = es.index.search(pit, new Request(filter, List.of(Facet.type), null, 2, "fixture"), 0, after);
                assertEquals(List.of(new Bucket("paper", 2)), slice.facets().get(Facet.type));
                var body = JSON.readTree(es.requests.getLast().body());
                assertEquals(after, body.get("search_after"));
                assertFalse(body.has("from"));
                assertEquals(4, body.at("/query/bool/filter").size());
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

    private record Call(String path, String method, String body) {}

    /** 用本地 HTTP 桩复现两个读请求，验证请求体和实际反序列化。 */
    private static final class EsFixture implements AutoCloseable {
        private final List<Call> requests = new CopyOnWriteArrayList<>();
        private final HttpServer server;
        private final ElasticsearchOutputIndex index;
        private final ElasticsearchScholarIndex directory;

        private EsFixture(String scholars) throws IOException {
            this(scholars, OUTPUTS);
        }

        private EsFixture(String scholars, String outputs) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    var path = exchange.getRequestURI().toString();
                    requests.add(new Call(path, exchange.getRequestMethod(),
                            new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
                    var response = switch (path) {
                        case "/_alias/asp_outputs" -> "{\"asp_outputs_v1\":{}}";
                        case "/asp_outputs/_pit?keep_alive=2m" -> "{\"id\":\"first\"}";
                        case OUTPUT_SEARCH -> outputs;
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
            index = new ElasticsearchOutputIndex(client);
            directory = new ElasticsearchScholarIndex(client);
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
