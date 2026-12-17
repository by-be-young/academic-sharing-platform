package com.asp.stats.infrastructure;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.application.StatsService;
import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.ForecastAudit;
import com.asp.stats.domain.ForecastEvaluator;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.StatsUnavailable;
import com.asp.stats.domain.StatsView.Scope;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AnalysisPersistenceTest {
    @TempDir Path directory;
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void fourOperationsKeepOriginalFactsAndScopeAfterRestart() {
        var archive = new FileAnalysisSnapshots(directory.toString(), json);
        var facts = facts();
        var first = new StatsService(() -> facts, run -> {}, archive);
        var network = first.network(new Scope(2020, 2027, "AI", "10"), "1");
        String id = network.snapshot().meta().snapshotId();
        var restarted = new StatsService(() -> {
            throw new AssertionError("指定快照不应查询新事实");
        }, run -> {}, new FileAnalysisSnapshots(directory.toString(), json));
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
    }

    @Test
    void corruptedSnapshotNeverFallsBackToCurrentFacts() throws Exception {
        var archive = new FileAnalysisSnapshots(directory.toString(), json);
        var service = new StatsService(AnalysisPersistenceTest::facts, run -> {}, archive);
        String id = service.network(new Scope(null, null, "AI", null), "1").snapshot().meta().snapshotId();
        var path = directory.resolve(id + ".json");
        var envelope = (com.fasterxml.jackson.databind.node.ObjectNode) json.readTree(path.toFile());
        envelope.put("sha256", "wrong");
        json.writeValue(path.toFile(), envelope);
        assertEquals(503, assertThrows(ApiException.class, () -> service.path(
                new Scope(null, null, "AI", null), "1", "1", id)).status());
        assertTrue(archive.find("../../other").isEmpty());
    }

    @Test
    void auditKeepsTrainingValidationVersionsAndUnsuccessfulEvaluations() throws Exception {
        var audit = new FileForecastAudit(directory.toString(), json);
        var history = java.util.stream.IntStream.range(0, 8)
                .mapToObj(i -> new ForecastEvaluator.Period(2020 + i, i < 5 ? 1 : 11)).toList();
        var result = new ForecastEvaluator().evaluate(history);
        audit.save(new ForecastAudit.Run("sample", "metric-v1", "moving_average_3-v1",
                new Scope(null, null, "AI", null), Instant.EPOCH, Instant.EPOCH, result));
        try (var files = Files.list(directory)) {
            var saved = json.readTree(files.findFirst().orElseThrow().toFile());
            assertEquals("sample", saved.path("snapshotId").asText());
            assertEquals("moving_average_3-v1", saved.path("methodVersion").asText());
            assertEquals("UNAVAILABLE", saved.at("/evaluation/state").asText());
            assertEquals(5, saved.at("/evaluation/training").size());
            assertEquals(3, saved.at("/evaluation/validation").size());
            assertTrue(saved.at("/evaluation/mae").asDouble() > saved.at("/evaluation/baselineMae").asDouble());
        }
    }

    @Test
    void unavailableStorageIsReportedInsteadOfShowingUnrecordedForecast() throws Exception {
        Path regularFile = directory.resolve("file");
        Files.writeString(regularFile, "occupied");
        var archive = new FileAnalysisSnapshots(directory.resolve("snapshots").toString(), json);
        var service = new StatsService(AnalysisPersistenceTest::facts,
                new FileForecastAudit(regularFile.toString(), json), archive);
        assertEquals(503, assertThrows(ApiException.class, () -> service.forecast("AI", null, null)).status());
        assertThrows(StatsUnavailable.class, () -> new FileAnalysisSnapshots(regularFile.toString(), json)
                .save(archive.find(service.network(new Scope(null, null, "AI", null), "1")
                        .snapshot().meta().snapshotId()).orElseThrow()));
    }

    private static StatsDataset facts() {
        var outputs = java.util.stream.IntStream.rangeClosed(2020, 2027)
                .mapToObj(year -> new StatsDataset.OutputFact(year, "paper", year, false,
                        List.of(new StatsDataset.Authorship(1, "A", Set.of(10L))), List.of(1L))).toList();
        return new StatsDataset(outputs, List.of(), Map.of(1L, "AI"), Set.of(), Instant.EPOCH, false, true);
    }
}
