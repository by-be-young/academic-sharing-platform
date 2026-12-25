package com.asp.search.infrastructure.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.asp.search.application.SearchSuggestions;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** 验证联想同时读取公开成果和学者索引，零命中仍返回空列表。 */
class ElasticsearchSuggestionIndexTest {
    private static final String OUTPUT_SEARCH = "/asp_outputs/_search?allow_partial_search_results=false";
    private static final String SCHOLAR_SEARCH = "/asp_scholars/_search?allow_partial_search_results=false";

    @Test
    void combinesPublicOutputAndScholarSuggestions() throws IOException {
        try (var fixture = new Fixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[
                  {"_source":{"output_id":"101","title":"SYNTHETIC 合成成果"}}
                ]}}
                """, """
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[
                  {"_source":{"scholar_id":"284475318839284459","name":"SYN 学者"}}
                ]}}
                """)) {
            var result = fixture.index.search(new SearchSuggestions.Query("SYN", 5));
            assertEquals(List.of("output", "scholar"), result.stream()
                    .map(SearchSuggestions.Suggestion::entityType).toList());
            assertEquals(List.of("101", "284475318839284459"), result.stream()
                    .map(SearchSuggestions.Suggestion::entityId).toList());
            assertEquals(List.of(OUTPUT_SEARCH, SCHOLAR_SEARCH), fixture.paths);
            assertTrue(fixture.bodies.getFirst().contains("title"));
            assertTrue(fixture.bodies.getLast().contains("name_pinyin"));
        }
    }

    @Test
    void returnsEmptyListForZeroHits() throws IOException {
        try (var fixture = new Fixture("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[]}}
                """, """
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[]}}
                """)) {
            assertEquals(List.of(), fixture.index.search(new SearchSuggestions.Query("凶凷", 10)));
        }
    }

    private static final class Fixture implements AutoCloseable {
        private final List<String> paths = new CopyOnWriteArrayList<>();
        private final List<String> bodies = new CopyOnWriteArrayList<>();
        private final HttpServer server;
        private final ElasticsearchSuggestionIndex index;

        private Fixture(String outputs, String scholars) throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                try (exchange) {
                    String path = exchange.getRequestURI().toString();
                    paths.add(path);
                    bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                    String response = switch (path) {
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
            index = new ElasticsearchSuggestionIndex(RestClient.builder()
                    .baseUrl("http://127.0.0.1:" + server.getAddress().getPort()).build());
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }
}
