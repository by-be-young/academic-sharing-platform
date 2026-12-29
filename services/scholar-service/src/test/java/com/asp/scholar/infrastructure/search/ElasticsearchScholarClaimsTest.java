package com.asp.scholar.infrastructure.search;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

/** 验证认领结果实时写入投影，以及对账能同时修复漏标已认领和遗留已认领。 */
class ElasticsearchScholarClaimsTest {
    private static final String DB = "jdbc:h2:mem:claims_projection;MODE=MySQL;DB_CLOSE_DELAY=-1";
    private HttpServer es;
    private final List<String> requestPaths = new CopyOnWriteArrayList<>();
    private final List<String> requestBodies = new CopyOnWriteArrayList<>();
    private final Queue<String> searchResponses = new ConcurrentLinkedQueue<>();
    private ElasticsearchScholarClaims claims;

    @BeforeEach
    void setUp() throws Exception {
        try (var connection = DriverManager.getConnection(DB, "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE IF NOT EXISTS clm_portal_grant(scholar_id BIGINT, revoked_at TIMESTAMP)");
            statement.executeUpdate("DELETE FROM clm_portal_grant");
            statement.executeUpdate("INSERT INTO clm_portal_grant VALUES(10, NULL), (20, CURRENT_TIMESTAMP)");
        }
        es = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        es.createContext("/", exchange -> {
            try (exchange) {
                String path = exchange.getRequestURI().toString();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                requestPaths.add(path);
                requestBodies.add(body);
                String response;
                if (path.startsWith("/asp_scholars/_search")) {
                    response = searchResponses.poll();
                    if (response == null) {
                        response = "{\"timed_out\":false,\"_shards\":{\"failed\":0},\"hits\":{\"hits\":[]}}";
                    }
                } else if (path.startsWith("/asp_scholars/_bulk")) {
                    response = "{\"errors\":false,\"items\":[]}";
                } else {
                    response = "{\"_id\":\"10\",\"result\":\"updated\"}";
                }
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        es.start();
        claims = new ElasticsearchScholarClaims("http://127.0.0.1:" + es.getAddress().getPort(), "", "",
                DB, "sa", "");
    }

    @AfterEach
    void tearDown() {
        if (es != null) {
            es.stop(0);
        }
    }

    @Test
    void approvalUpdatesProjectionWithoutWaitingForReconcile() {
        claims.scholarClaimState(10, true);
        assertEquals("/asp_scholars/_update/10?refresh=wait_for", requestPaths.getFirst());
        assertTrue(requestBodies.getFirst().contains("\"claim_status\":\"claimed\""));
    }

    @Test
    void reconcileClaimsMissingAndReleasesStaleProjection() {
        searchResponses.add("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[
                  {"_id":"20","_source":{"scholar_id":"20"},"sort":["20"]},
                  {"_id":"30","_source":{"scholar_id":"30"},"sort":["30"]}
                ]}}
                """);
        claims.reconcile();
        long bulkIndex = requestPaths.indexOf("/asp_scholars/_bulk?refresh=wait_for");
        assertTrue(bulkIndex >= 0);
        String bulk = requestBodies.get((int) bulkIndex);
        assertTrue(bulk.contains("{\"update\":{\"_id\":\"10\"}}\n{\"doc\":{\"claim_status\":\"claimed\"}}"));
        assertTrue(bulk.contains("{\"update\":{\"_id\":\"20\"}}\n{\"doc\":{\"claim_status\":\"unclaimed\"}}"));
        assertTrue(bulk.contains("{\"update\":{\"_id\":\"30\"}}\n{\"doc\":{\"claim_status\":\"unclaimed\"}}"));

        searchResponses.add("""
                {"timed_out":false,"_shards":{"failed":0},"hits":{"hits":[
                  {"_id":"10","_source":{"scholar_id":"10"},"sort":["10"]}
                ]}}
                """);
        claims.reconcile();
        assertEquals(1, requestPaths.stream().filter(path -> path.startsWith("/asp_scholars/_bulk")).count());
    }
}