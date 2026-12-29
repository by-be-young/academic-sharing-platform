package com.asp.stats.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.application.StatsService;
import com.asp.stats.domain.ForecastAudit;
import com.asp.stats.domain.ForecastEvaluator;
import com.asp.stats.domain.StatsUnavailable;
import com.asp.stats.domain.StatsView;
import com.asp.stats.domain.StatsView.Scope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnalysisPersistenceTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void fourOperationsSharePublishedSnapshotAndScopeAfterRestart() throws Exception {
        Path volume = directory.resolve("publications");
        FileStatsFacts store = publish(volume);
        var scopesDir = directory.resolve("snapshots");
        var first = new StatsService(store, run -> {}, new FileAnalysisSnapshots(scopesDir.toString(), json));
        var network = first.network(new Scope(2018, 2027, "AI", "10"), "1");
        String id = network.snapshot().meta().snapshotId();
        assertEquals(64, id.length());

        var restarted = new StatsService(store, run -> {},
                new FileAnalysisSnapshots(scopesDir.toString(), json));
        assertEquals(network, restarted.network(new Scope(null, null, "AI", null), "1", id));
        assertEquals(id, restarted.path(new Scope(null, null, null, null), "1", "1", id).snapshotId());
        assertEquals(0.0, restarted.centrality(new Scope(null, null, null, null), "1", id)
                .degreeCentrality());
        var forecast = restarted.forecast("AI", null, null, id);
        assertEquals(id, forecast.snapshotId());
        assertEquals("ready", forecast.state());
        assertEquals(8, forecast.history().size());
        assertEquals(400, assertThrows(ApiException.class, () -> restarted.forecast("BIO", null, null, id))
                .status());
        assertEquals(400, assertThrows(ApiException.class, () -> restarted.forecast("AI", 2021, null, id))
                .status());
        assertEquals(400, assertThrows(ApiException.class, () -> restarted.network(
                new Scope(null, null, "AI", "11"), "1", id)).status());
        assertEquals(400, assertThrows(ApiException.class, () -> restarted.network(
                new Scope(null, null, "AI", null), "1", "snap-other")).status());
    }

    @Test
    void sharesVerifiedFactsAcrossReadersButRereadsManifestState() throws Exception {
        Path volume = directory.resolve("publications");
        FileStatsFacts store = publish(volume);
        var current = store.read(null);
        assertTrue(current.facts().publishedSnapshot());
        assertSame(current.facts(), store.read(current.key()).facts());
        Path manifest = volume.resolve("manifest.json");
        Files.writeString(manifest, Files.readString(manifest).replace("ready", "refreshing"));
        assertEquals("refreshing", store.read(null).state());
        assertSame(current.facts(), store.read(null).facts());
    }

    @Test
    void corruptedPublicationNeverFallsBackToCurrentFacts() throws Exception {
        Path volume = directory.resolve("publications");
        FileStatsFacts store = publish(volume);
        var scopes = new FileAnalysisSnapshots(directory.resolve("snapshots").toString(), json);
        var service = new StatsService(store, run -> {}, scopes);
        String id = service.network(new Scope(null, null, "AI", null), "1").snapshot().meta().snapshotId();
        Path file = volume.resolve(HexFormat.of().formatHex(
                Base64.getUrlDecoder().decode(id.substring(0, 43))) + ".json");
        Files.writeString(file, Files.readString(file) + " ");
        assertEquals(400, assertThrows(ApiException.class, () -> service.path(
                new Scope(null, null, "AI", null), "1", "1", id)).status());
        assertTrue(scopes.find("../../other").isEmpty());
    }

    @Test
    void auditKeepsTrainingValidationVersionsAndUnsuccessfulEvaluations() throws Exception {
        var audit = new FileForecastAudit(directory.toString(), json);
        int[] counts = {4, 4, 4, 7, 10, 9, 10, 10};
        var history = java.util.stream.IntStream.range(0, counts.length)
                .mapToObj(i -> new ForecastEvaluator.Period(2020 + i, counts[i])).toList();
        var result = new ForecastEvaluator().evaluate(history, 2028);
        audit.save(new ForecastAudit.Run("sample", "metric-v1", ForecastEvaluator.VERSION,
                new Scope(null, null, "AI", null), Instant.EPOCH, Instant.EPOCH, result));
        try (var files = Files.list(directory)) {
            var saved = json.readTree(files.findFirst().orElseThrow().toFile());
            assertEquals("sample", saved.path("snapshotId").asText());
            assertEquals(ForecastEvaluator.VERSION, saved.path("methodVersion").asText());
            assertEquals("BASELINE", saved.at("/evaluation/horizons/0/kind").asText());
            assertEquals(5, saved.at("/evaluation/horizons/0/initialTraining").size());
            assertEquals(3, saved.at("/evaluation/horizons/0/validation").size());
            assertEquals(6, saved.at("/evaluation/horizons/0/scores").size());
            assertTrue(saved.at("/evaluation/horizons/0/best/mae").asDouble() > saved.at("/evaluation/horizons/0/baselineMae").asDouble());
        }
    }

    @Test
    void unavailableStorageIsReportedInsteadOfShowingUnrecordedForecast() throws Exception {
        Path regularFile = directory.resolve("file");
        Files.writeString(regularFile, "occupied");
        FileStatsFacts store = publish(directory.resolve("publications"));
        var archive = new FileAnalysisSnapshots(regularFile.toString(), json);
        var service = new StatsService(store, new FileForecastAudit(regularFile.toString(), json), archive);
        assertEquals(503, assertThrows(ApiException.class, () -> service.forecast("AI", null, null)).status());
        assertEquals(503, assertThrows(ApiException.class, () -> service.network(
                new Scope(null, null, "AI", null), "1")).status());
    }

    /** 写入符合清单协议的不可变发布卷，返回值键为内容 SHA-256 的 43 位 Base64url 编码。 */
    private FileStatsFacts publish(Path volume) throws Exception {
        Files.createDirectories(volume);
        var dataset = json.createObjectNode();
        dataset.put("metricVersion", "metric-v1");
        dataset.put("mock", false);
        dataset.put("generatedAt", "2026-12-17T00:00:00Z");
        dataset.put("dataAsOf", "2026-12-16T00:00:00Z");
        var outputs = dataset.putArray("outputs");
        for (int year = 2018; year <= 2025; year++) {
            var output = outputs.addObject();
            output.put("id", year);
            output.put("type", "paper");
            output.put("year", year);
            output.put("simulated", false);
            output.putArray("fieldIds").add(1);
            var author = output.putArray("authorships").addObject();
            author.put("scholarId", 1);
            author.put("scholarName", "A");
            author.put("institutionId", 10);
        }
        var institution = dataset.putArray("institutions").addObject();
        institution.put("id", 10);
        institution.put("name", "Alpha");
        dataset.putObject("fieldCodes").put("1", "AI");
        dataset.putArray("claimedScholarIds").add(1);
        byte[] payload = json.writeValueAsBytes(dataset);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
        Files.write(volume.resolve(digest + ".json"), payload);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(
                HexFormat.of().parseHex(digest));
        var manifest = json.createObjectNode();
        manifest.put("state", "ready");
        manifest.put("current", digest);
        manifest.put("previous", (String) null);
        manifest.put("mock", false);
        Files.write(volume.resolve("manifest.json"), json.writeValueAsBytes(manifest));
        assertEquals(43, key.length());
        return new FileStatsFacts(volume.toString(), json);
    }
}