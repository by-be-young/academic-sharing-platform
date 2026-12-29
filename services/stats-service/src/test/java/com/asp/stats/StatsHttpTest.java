package com.asp.stats;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import com.asp.stats.api.StatsController;
import com.asp.stats.application.StatsService;
import com.asp.stats.domain.Publication;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.infrastructure.FileAnalysisSnapshots;
import com.asp.stats.infrastructure.FileForecastAudit;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/** 真实嵌入式 HTTP 读取测试；固定内存事实与本地快照卷，捕获契约验证用响应。 */
class StatsHttpTest {
    @TempDir static Path directory;
    private static final ObjectMapper JSON = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    private static final List<Capture> CAPTURES = new ArrayList<>();
    private static ServletWebServerApplicationContext app;
    private static String base;

    @BeforeAll
    static void start() {
        var service = new StatsService(key -> new Publication("ready", "m".repeat(43), "metric-v1",
                Instant.parse("2026-12-17T00:00:00Z"), facts()),
                new FileForecastAudit(directory.resolve("audit").toString(), JSON),
                new FileAnalysisSnapshots(directory.resolve("snapshots").toString(), JSON),
                java.time.Clock.fixed(Instant.parse("2026-12-29T00:00:00Z"), java.time.ZoneOffset.UTC));
        app = (ServletWebServerApplicationContext) new SpringApplicationBuilder(HttpTestApp.class)
                .properties("server.port=0", "server.address=127.0.0.1", "spring.main.banner-mode=off",
                        "logging.level.root=WARN")
                .initializers(context -> context.getBeanFactory().registerSingleton("statsService", service))
                .run("--server.port=0", "--server.address=127.0.0.1");
        base = "http://127.0.0.1:" + app.getWebServer().getPort();
    }

    @AfterAll
    static void stopAndSave() throws Exception {
        if (app != null) {
            app.close();
        }
        Path captures = Path.of("target/c2-02-live-responses.json");
        Files.createDirectories(captures.getParent());
        JSON.writerWithDefaultPrettyPrinter().writeValue(captures.toFile(), CAPTURES);
    }

    @Test
    void fourOperationsUseOneSnapshotAndForecastRecordsItsSplit() throws Exception {
        var network = get("getScholarNetwork", "/api/v1/stats/network/1?field=AI&yearFrom=2018&yearTo=2027&institutionId=10", 200);
        String id = network.at("/data/snapshot/meta/snapshotId").asText();
        assertEquals(5, network.at("/data/snapshot/result/calculationNodeCount").asInt());
        var path = get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=3&snapshotId=" + id, 200);
        assertEquals(List.of("1", "2", "3"), JSON.convertValue(path.at("/data/scholarIds"), List.class));
        assertEquals(id, path.at("/data/snapshotId").asText());
        var noPath = get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=4&snapshotId=" + id, 200);
        assertEquals("no_path", noPath.at("/data/state").asText());
        assertTrue(noPath.at("/data/scholarIds").isEmpty());
        var centrality = get("getNetworkCentrality", "/api/v1/stats/network/2/centrality?snapshotId=" + id, 200);
        assertEquals(id, centrality.at("/data/snapshotId").asText());
        assertEquals(0.5, centrality.at("/data/degreeCentrality").asDouble());
        var forecast = get("getFieldForecast", "/api/v1/stats/fields/AI/forecast?snapshotId=" + id, 200);
        assertEquals(id, forecast.at("/data/snapshotId").asText());
        assertEquals("ready", forecast.at("/data/state").asText());
        assertEquals(8, forecast.at("/data/history").size());
        assertEquals("2025", forecast.at("/data/history/7/period").asText());
        assertEquals("2026", forecast.at("/data/forecast/0/period").asText());
        assertEquals(2, forecast.at("/data/forecast").size());
        assertEquals("rolling_annual_models-v2", forecast.at("/data/methodVersion").asText());
        assertEquals("model", forecast.at("/data/horizons/0/kind").asText());
        assertEquals("2027", forecast.at("/data/horizons/1/period").asText());
        assertEquals("model", forecast.at("/data/horizons/1/kind").asText());
        try (var files = Files.list(directory.resolve("audit"))) {
            var run = files.map(file -> {
                try { return JSON.readTree(file.toFile()); }
                catch (Exception failure) { throw new AssertionError(failure); }
            }).filter(saved -> id.equals(saved.path("snapshotId").asText())).findFirst().orElseThrow();
            assertEquals(5, run.at("/evaluation/horizons/0/initialTraining").size());
            assertEquals(3, run.at("/evaluation/horizons/0/validation").size());
            assertEquals(2023, run.at("/evaluation/horizons/0/validation/0/year").asInt());
            assertEquals("10", run.at("/scope/institutionId").asText());
            JSON.writerWithDefaultPrettyPrinter().writeValue(Path.of("target/c2-02-forecast-evaluation.json").toFile(), run);
        }
    }

    @Test
    void unknownSnapshotAndConflictingFiltersAre400() throws Exception {
        get("getScholarNetwork", "/api/v1/stats/network/1?field=AI&snapshotId=missing", 400);
        get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=3&snapshotId=missing", 400);
        get("getNetworkCentrality", "/api/v1/stats/network/1/centrality?snapshotId=missing", 400);
        get("getFieldForecast", "/api/v1/stats/fields/AI/forecast?snapshotId=missing", 400);
        var network = get("getScholarNetwork", "/api/v1/stats/network/1?field=AI", 200);
        String id = network.at("/data/snapshot/meta/snapshotId").asText();
        get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=3&field=SHORT&snapshotId=" + id, 400);
        get("getNetworkCentrality", "/api/v1/stats/network/1/centrality?institutionId=11&snapshotId=" + id, 400);
        get("getFieldForecast", "/api/v1/stats/fields/SHORT/forecast?snapshotId=" + id, 400);
        get("getScholarNetwork", "/api/v1/stats/network/1", 400);
        get("getNetworkPath", "/api/v1/stats/network/1/path?field=AI", 400);
        get("getNetworkCentrality", "/api/v1/stats/network/999/centrality?field=AI", 404);
    }

    @Test
    void allThreeGraphOperationsRejectOversizedCompleteFilteredGraphs() throws Exception {
        for (String field : List.of("NODES", "EDGES")) {
            var network = get("getScholarNetwork", "/api/v1/stats/network/1?field=" + field, 422);
            assertEquals(42201, network.path("code").asInt());
            get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=2&field=" + field, 422);
            get("getNetworkCentrality", "/api/v1/stats/network/1/centrality?field=" + field, 422);
        }
    }

    @Test
    void forecastInsufficientAndQualityFailureNeverContainPredictions() throws Exception {
        for (String field : List.of("SHORT", "EMPTY", "FAIL")) {
            var result = get("getFieldForecast", "/api/v1/stats/fields/" + field + "/forecast", 200);
            assertEquals(field.equals("FAIL") ? "prediction_unavailable" : "insufficient_data",
                    result.at("/data/state").asText());
            assertTrue(result.at("/data/forecast").isEmpty());
            if (field.equals("FAIL")) {
                assertTrue(result.at("/data/mae").asDouble() > result.at("/data/baselineMae").asDouble());
                for (var target : result.at("/data/horizons")) {
                    assertEquals("baseline", target.path("kind").asText());
                    assertEquals("all_models_worse_than_baseline", target.path("reason").asText());
                    assertEquals(10.0, target.path("value").asDouble());
                }
            }
        }
    }

    @Test
    void opaqueStringIdsAndForecastYearBoundsFollowContract() throws Exception {
        get("getScholarNetwork", "/api/v1/stats/network/_scholar-1?field=AI", 404);
        get("getNetworkPath", "/api/v1/stats/network/1/path?targetScholarId=scholar-2&field=AI", 404);
        get("getNetworkCentrality", "/api/v1/stats/network/_scholar-1/centrality?field=AI", 404);
        get("getNetworkCentrality", "/api/v1/stats/network/1/centrality?institutionId=bad%20id", 400);
        get("getFieldForecast", "/api/v1/stats/fields/AI/forecast?yearFrom=0", 400);
        get("getFieldForecast", "/api/v1/stats/fields/AI/forecast?yearTo=10000", 400);
        get("getFieldForecast", "/api/v1/stats/fields/AI/forecast?yearFrom=1&yearTo=9999", 200);
    }

    private static JsonNode get(String operation, String request, int expected) throws Exception {
        var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(base + request))
                .header("X-Trace-Id", "c2-02-http-test").GET().build(), HttpResponse.BodyHandlers.ofString());
        var body = JSON.readTree(response.body());
        CAPTURES.add(new Capture(operation, request, response.statusCode(), body));
        assertEquals(expected, response.statusCode(), response.body());
        assertEquals(response.headers().firstValue("X-Trace-Id").orElseThrow(), body.path("traceId").asText());
        assertEquals(expected == 200 ? 0 : expected * 100 + 1, body.path("code").asInt());
        return body;
    }

    private static StatsDataset facts() {
        var outputs = new ArrayList<StatsDataset.OutputFact>();
        for (int year = 2018; year <= 2027; year++) {
            outputs.add(output(outputs.size() + 1, year, 1, 1));
        }
        outputs.add(output(outputs.size() + 1, 2018, 1, 1, 2));
        outputs.add(output(outputs.size() + 1, 2018, 1, 2, 3));
        outputs.add(output(outputs.size() + 1, 2018, 1, 4, 5));
        for (int year = 2020; year <= 2022; year++) {
            outputs.add(output(outputs.size() + 1, year, 2, 1));
        }
        int[] fallbackCounts = {4, 4, 4, 7, 10, 9, 10, 10};
        for (int year = 2018; year <= 2025; year++) {
            for (int count = 0; count < fallbackCounts[year - 2018]; count++) {
                outputs.add(output(outputs.size() + 1, year, 3, 1));
            }
        }
        for (int id = 1; id <= 501; id++) {
            outputs.add(output(outputs.size() + 1, 2020, 4, id));
        }
        outputs.add(output(outputs.size() + 1, 2020, 5,
                java.util.stream.LongStream.rangeClosed(1, 101).toArray()));
        return new StatsDataset(outputs, List.of(), Map.of(1L, "AI", 2L, "SHORT", 3L, "FAIL",
                4L, "NODES", 5L, "EDGES", 6L, "EMPTY"), Set.of(),
                Instant.parse("2026-12-17T00:00:00Z"), true, true);
    }

    private static StatsDataset.OutputFact output(long id, int year, long field, long... authors) {
        return new StatsDataset.OutputFact(id, "paper", year, true,
                java.util.Arrays.stream(authors).mapToObj(scholar ->
                        new StatsDataset.Authorship(scholar, "Scholar " + scholar, Set.of(10L))).toList(),
                List.of(field));
    }

    record Capture(String operationId, String request, int status, JsonNode body) {}

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    @Import({StatsController.class, HttpBaseline.class, ApiExceptionHandler.class})
    static class HttpTestApp {}
}
