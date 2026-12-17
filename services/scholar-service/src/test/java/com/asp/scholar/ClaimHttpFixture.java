package com.asp.scholar;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/** 通过真实 HTTP 端口请求服务，认证替身只实现 getCurrentUser 契约。 */
abstract class ClaimHttpFixture {
    static final String ALICE = "applicant-test-1";
    static final String BOB = "applicant-test-2";
    static final String REVIEWER = "reviewer-test-3";
    static final String SELF = "reviewer-test-1";
    static final String PHOTO = "fixture-private-filename.png";
    static final String EMAIL = "private-applicant-fixture@example.org";
    static final String NAME = "测试专用申请人";
    static final String NOTE = "私有测试审核依据";
    static final String PDF_MARKER = "private-content-fixture";
    static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    static final ObjectMapper JSON = new ObjectMapper();
    static final String MYSQL = System.getenv("ASP_C108_TEST_MYSQL_URL");
    static final String DB = MYSQL == null ? "jdbc:h2:mem:c108;MODE=MySQL;DB_CLOSE_DELAY=-1" : MYSQL;
    static final String USER = MYSQL == null ? "sa" : System.getenv("ASP_C108_TEST_MYSQL_USER");
    static final String PASSWORD = MYSQL == null ? "" : System.getenv().getOrDefault("ASP_C108_TEST_MYSQL_PASSWORD", "");

    @TempDir static Path privateRoot;
    static ServletWebServerApplicationContext app;
    private static HttpServer auth;
    private static HttpServer es;
    private static String base;

    @BeforeAll
    static void serve() throws Exception {
        try (Connection connection = db()) {
            ClaimSchema.migrate(connection, MYSQL != null);
        }
        auth = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        auth.createContext("/api/v1/auth/me", exchange -> {
            try (exchange) {
                String header = exchange.getRequestHeaders().getFirst("Authorization");
                long account = switch (header == null ? "" : header) {
                    case "Bearer " + ALICE, "Bearer " + SELF -> 1;
                    case "Bearer " + BOB -> 2;
                    case "Bearer " + REVIEWER -> 3;
                    default -> 0;
                };
                if (account == 0) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                var identity = JSON.createObjectNode().put("accountId", Long.toString(account))
                        .put("username", "fixture").putNull("scholarId");
                identity.set("permissions", JSON.valueToTree(header.contains("reviewer") ? List.of("claim:review") : List.of()));
                byte[] payload = JSON.writeValueAsBytes(Map.of("code", 0, "message", "ok", "traceId", "fixture-auth",
                        "data", identity));
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, payload.length);
                exchange.getResponseBody().write(payload);
            }
        });
        auth.start();
        // 门户完善度读取公开成果投影；测试用空命中替身避免依赖真实 Elasticsearch。
        es = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        es.createContext("/asp_outputs/_search", exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                var reply = JSON.createObjectNode().put("timed_out", false);
                reply.set("hits", JSON.valueToTree(Map.of("total", Map.of("value", 0), "hits", List.of())));
                byte[] payload = JSON.writeValueAsBytes(reply);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, payload.length);
                exchange.getResponseBody().write(payload);
            }
        });
        es.start();
        app = (ServletWebServerApplicationContext) SpringApplication.run(ScholarApplication.class,
                "--server.port=0", "--spring.main.banner-mode=off",
                "--asp.mysql.url=" + DB, "--asp.mysql.user=" + USER, "--asp.mysql.password=" + PASSWORD,
                "--asp.claim.auth-url=http://127.0.0.1:" + auth.getAddress().getPort(),
                "--ASP_ES_ENDPOINT=http://127.0.0.1:" + es.getAddress().getPort(),
                "--asp.claim.private-dir=" + privateRoot,
                "--asp.claim.private-key=" + Base64.getEncoder().encodeToString(new byte[32]));
        base = "http://127.0.0.1:" + app.getWebServer().getPort();
    }

    @AfterAll
    static void stop() {
        if (app != null) {
            app.close();
        }
        if (auth != null) {
            auth.stop(0);
        }
        if (es != null) {
            es.stop(0);
        }
    }

    @BeforeEach
    void reset() throws Exception {
        try (var conn = db(); var sql = conn.createStatement()) {
            sql.executeUpdate("UPDATE clm_claim_request SET previous_application_id=NULL WHERE previous_application_id IS NOT NULL");
            for (String table : List.of("out_output_author_institution", "out_output_source", "out_award_recipient",
                    "out_award_output", "out_paper", "out_patent", "out_project", "out_award", "out_source_ref",
                    "out_output_author", "out_output", "col_source", "clm_idempotency", "clm_portal_grant",
                    "clm_claim_review", "clm_claim_material", "clm_claim_request", "clm_account_guard",
                    "sys_audit_log", "evt_outbox", "sch_scholar_field", "sch_scholar_institution", "sch_field",
                    "sch_institution", "sch_scholar", "sys_user")) {
                sql.executeUpdate("DELETE FROM " + table);
            }
            sql.executeUpdate("INSERT INTO sys_user(id,username,password_hash) VALUES(1,'s1','x'),(2,'s2','x'),(3,'review','x')");
            sql.executeUpdate("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES(10,'示例学者甲','甲'),(20,'示例学者乙','乙')");
            sql.executeUpdate("""
                    INSERT INTO out_output(id,output_type,title,date_precision,is_public)
                    VALUES(101,'paper','初始成果','unknown',TRUE),(102,'patent','他人成果','unknown',TRUE),
                          (103,'award','私有成果','unknown',FALSE)
                    """);
            sql.executeUpdate("INSERT INTO out_output_author(id,output_id,scholar_id) VALUES(1,101,10),(2,102,20),(3,103,10)");
        }
    }

    static String ready(String user, long scholar, String key) throws Exception {
        String evidence = upload(user, key + "-file", pdf(80));
        return submit(user, key, body(scholar, List.of(evidence), null, List.of()), 201).path("id").asText();
    }

    static String body(long scholar, List<String> evidence, String previous, List<String> outputs) {
        var body = JSON.createObjectNode().put("scholarId", Long.toString(scholar))
                .put("applicantName", NAME).putNull("institution").put("contactEmail", EMAIL)
                .put("statement", "合成申请说明").put("previousApplicationId", previous);
        body.set("selectedOutputIds", JSON.valueToTree(outputs));
        body.set("evidenceIds", JSON.valueToTree(evidence));
        return body.toString();
    }

    static HttpResponse<byte[]> claim(String user, String key, String body) throws Exception {
        return post("/api/v1/claims", user, key, body);
    }

    static JsonNode submit(String user, String key, String body, int status) throws Exception {
        var response = claim(user, key, body);
        JsonNode data = data(response, status);
        if (status == 201) {
            assertEquals("/api/v1/claims/" + data.path("id").asText(), response.headers().firstValue("Location").orElseThrow());
        }
        return data;
    }

    static HttpResponse<byte[]> review(String id, String user, long version, String decision,
                                       boolean clear, boolean valid, boolean consistent) throws Exception {
        return post("/api/v1/admin/claims/" + id + "/review", user, null, JSON.writeValueAsString(Map.of(
                "version", version, "decision", decision, "reason", NOTE,
                "checkClear", clear, "checkValid", valid, "checkConsistent", consistent)));
    }

    static HttpResponse<byte[]> supplement(String id, String key, long version, String... evidence) throws Exception {
        return post("/api/v1/claims/" + id + "/evidence", ALICE, key,
                JSON.writeValueAsString(Map.of("version", version, "evidenceIds", List.of(evidence))));
    }

    static JsonNode details(String id, String user) throws Exception {
        return data(get("/api/v1/claims/" + id, user), 200);
    }

    static JsonNode reviewerDetails(String id) throws Exception {
        return data(get("/api/v1/admin/claims/" + id, REVIEWER), 200);
    }

    static HttpResponse<byte[]> get(String path, String user) throws Exception {
        return request("GET", path, user, null, null, null);
    }

    static HttpResponse<byte[]> post(String path, String user, String key, String body) throws Exception {
        return request("POST", path, user, key, "application/json", body.getBytes(StandardCharsets.UTF_8));
    }

    static String upload(String user, String key, byte[] bytes) throws Exception {
        var response = sendUpload(user, key, bytes);
        JsonNode evidence = data(response, 201);
        assertEquals(bytes.length, evidence.path("sizeBytes").asInt());
        assertEquals("/api/v1/claim-evidence/" + evidence.path("id").asText(), response.headers().firstValue("Location").orElseThrow());
        return evidence.path("id").asText();
    }

    static HttpResponse<byte[]> sendUpload(String user, String key, byte[] bytes) throws Exception {
        String boundary = "synthetic-boundary";
        byte[] head = ("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\""
                + PHOTO + "\"\r\nContent-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
        var body = java.nio.ByteBuffer.allocate(head.length + bytes.length + tail.length).put(head).put(bytes).put(tail).array();
        return request("POST", "/api/v1/claim-evidence", user, key, "multipart/form-data; boundary=" + boundary, body);
    }

    static HttpResponse<byte[]> request(String method, String path, String user, String key,
                                        String type, byte[] body) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(15))
                .header("X-Trace-Id", "claim-http-test").header("X-User-Id", "3");
        if (user != null) request.header("Authorization", "Bearer " + user);
        if (key != null) request.header("Idempotency-Key", key);
        if (type != null) request.header("Content-Type", type);
        return HTTP.send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    static JsonNode data(HttpResponse<byte[]> response, int status) throws Exception {
        assertEquals(status, response.statusCode(), () -> new String(response.body(), StandardCharsets.UTF_8));
        JsonNode body = JSON.readTree(response.body());
        assertEquals(0, body.path("code").asInt(-1));
        assertEquals(response.headers().firstValue("X-Trace-Id").orElseThrow(), body.path("traceId").asText());
        return body.path("data");
    }

    static int error(HttpResponse<byte[]> response, int status) throws Exception {
        assertEquals(status, response.statusCode(), () -> new String(response.body(), StandardCharsets.UTF_8));
        JsonNode body = JSON.readTree(response.body());
        assertEquals(response.headers().firstValue("X-Trace-Id").orElseThrow(), body.path("traceId").asText());
        assertTrue(body.path("details").isArray());
        return body.path("code").asInt(-1);
    }

    static byte[] pdf(int size) {
        byte[] bytes = new byte[size];
        byte[] marker = ("%PDF-1.7\n" + PDF_MARKER).getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(marker, 0, bytes, 0, marker.length);
        return bytes;
    }

    static Connection db() throws Exception {
        return DriverManager.getConnection(DB, USER, PASSWORD);
    }

    static void execute(String sql) throws Exception {
        try (var conn = db(); var statement = conn.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    static long count(String table) throws Exception {
        return number("SELECT COUNT(*) FROM " + table);
    }

    static long number(String query) throws Exception {
        return ((Number) scalar(query)).longValue();
    }

    static Object scalar(String query) throws Exception {
        try (var conn = db(); var statement = conn.createStatement(); var result = statement.executeQuery(query)) {
            assertTrue(result.next());
            return result.getObject(1);
        }
    }

    static <T> List<T> race(java.util.concurrent.Callable<T> first, java.util.concurrent.Callable<T> second) throws Exception {
        var gate = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            var f1 = executor.submit(() -> { gate.await(); return first.call(); });
            var f2 = executor.submit(() -> { gate.await(); return second.call(); });
            gate.countDown();
            return List.of(f1.get(20, TimeUnit.SECONDS), f2.get(20, TimeUnit.SECONDS));
        }
    }
}
