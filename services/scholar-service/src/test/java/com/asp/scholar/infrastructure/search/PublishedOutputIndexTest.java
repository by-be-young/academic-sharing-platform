package com.asp.scholar.infrastructure.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

/** 验证公开合作者聚合的共同成果排序、固定 PIT 和分页响应数据。 */
class PublishedOutputIndexTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String SEARCH = "/_search?allow_partial_search_results=false";
    private static final String SCHOLARS = "/asp_scholars" + SEARCH;
    private static final String AGGREGATION = """
            {"pit_id":"next-pit","timed_out":false,"_shards":{"failed":0},
             "aggregations":{"authors":{"coauthors":{"by_scholar":{"buckets":[
               {"key":"2","doc_count":4,"output_count":{"doc_count":3}},
               {"key":"3","doc_count":3,"output_count":{"doc_count":3}},
               {"key":"4","doc_count":1,"output_count":{"doc_count":1}}
             ]}}}}}
            """;
    private static final String SCHOLAR_CARDS = """
            {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[
              {"_source":{"scholar_id":"2","name":"乙","institution_name":"甲校","claim_status":"claimed"}},
              {"_source":{"scholar_id":"3","name":"丙","institution_name":["乙校"],"claim_status":"unclaimed"}},
              {"_source":{"scholar_id":"4","name":"丁","institution_name":"丙校","claim_status":"claimed"}}
            ]}}
            """;

    @Test
    void ranksBySharedOutputsThenScholarIdAndReusesSnapshotForNextPage() throws IOException {
        try (var fixture = new Fixture()) {
            var first = fixture.index.coauthors("1", null, 1, 1);
            assertEquals("2", first.items().getFirst().id());
            assertEquals(3, first.total());
            assertEquals("next-pit", first.snapshotId());

            var second = fixture.index.coauthors("1", first.snapshotId(), 2, 1);
            assertEquals("3", second.items().getFirst().id());
            assertEquals(List.of("/asp_outputs/_pit?keep_alive=2m&allow_partial_search_results=false", SEARCH,
                    SCHOLARS, SEARCH, SCHOLARS), fixture.paths);
            JsonNode aggregationBody = JSON.readTree(fixture.bodies.get(1));
            assertEquals("first", aggregationBody.at("/pit/id").asText());
            JsonNode nextPageBody = JSON.readTree(fixture.bodies.get(3));
            assertEquals("next-pit", nextPageBody.at("/pit/id").asText());
            assertTrue(nextPageBody.at("/query/bool/filter").size() > 0);
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final List<String> paths = new CopyOnWriteArrayList<>();
        private final List<String> bodies = new CopyOnWriteArrayList<>();
        private final HttpServer server;
        private final PublishedOutputIndex index;

        private Fixture() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    String path = exchange.getRequestURI().toString();
                    paths.add(path);
                    bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    String response = switch (path) {
                        case "/asp_outputs/_pit?keep_alive=2m&allow_partial_search_results=false" -> "{\"id\":\"first\"}";
                        case SEARCH -> AGGREGATION;
                        case SCHOLARS -> SCHOLAR_CARDS;
                        default -> "{}";
                    };
                    var bytes = response.getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, bytes.length);
                    exchange.getResponseBody().write(bytes);
                }
            });
            server.start();
            index = new PublishedOutputIndex("http://127.0.0.1:" + server.getAddress().getPort(), "", "");
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
