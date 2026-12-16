package com.asp.stats.application;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.Publication;
import com.asp.stats.domain.StatsView.Scope;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StatsServiceTest {
    private static final Instant AS_OF = Instant.parse("2026-12-01T00:00:00Z");

    private static StatsDataset dataset() {
        var outputs = List.of(
                new StatsDataset.OutputFact(1, "paper", 2020, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", 10L),
                                new StatsDataset.Authorship(2, "Bob", 10L),
                                new StatsDataset.Authorship(2, "Bob", 11L)),
                        List.of(1L)),
                new StatsDataset.OutputFact(2, "patent", 2020, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", 10L),
                                new StatsDataset.Authorship(3, "Cara", 12L)),
                        List.of(1L)),
                new StatsDataset.OutputFact(3, "project", 2021, false,
                        List.of(new StatsDataset.Authorship(3, "Cara", 12L)),
                        List.of(1L)));
        var institutions = List.of(new StatsDataset.Institution(10, "Alpha"),
                new StatsDataset.Institution(11, "Beta"),
                new StatsDataset.Institution(12, "Gamma"));
        return new StatsDataset(outputs, institutions, Map.of(1L, "AI", 2L, "BIO"),
                Set.of(1L), AS_OF, false, true);
    }

    private static StatsService service(StatsDataset dataset) {
        return new StatsService(key -> new Publication(dataset.publishedSnapshot() ? "ready" : "not_generated",
                "m".repeat(43), "metric-v1", AS_OF, dataset));
    }

    @Test
    void overviewCountsEffectiveOutputsAndTypes() {
        var overview = service(dataset()).overview(new Scope(null, null, "AI", null));
        assertEquals("ready", overview.state());
        assertNotNull(overview.snapshot());
        assertEquals("available", overview.snapshot().dataStatus());
        var result = overview.snapshot().result();
        assertEquals(3, result.effectiveOutputs());
        assertEquals(3, result.scholars());
        assertEquals(3, result.institutions());
        assertEquals(Map.of("paper", 1L, "patent", 1L, "project", 1L, "award", 0L),
                result.outputsByType());
    }

    @Test
    void unknownFieldProducesNoDataSnapshot() {
        var overview = service(dataset()).overview(new Scope(null, null, "NOPE", null));
        assertEquals("ready", overview.state());
        assertEquals("no_data", overview.snapshot().dataStatus());
        assertEquals(0, overview.snapshot().result().effectiveOutputs());
    }

    @Test
    void rankingsTieAndClaimCountFollowSpec() {
        var rankings = service(dataset()).rankings(new Scope(null, null, "AI", null), null, 1, 20, null);
        var rows = rankings.snapshot().result();
        assertEquals(3, rows.size());
        assertEquals("Alpha", rows.get(0).name());
        assertEquals(1, rows.get(0).rank());
        assertEquals(2, rows.get(0).outputCount());
        assertEquals(2, rows.get(0).claimedOutputCount());
        assertEquals("Gamma", rows.get(1).name());
        assertEquals(1, rows.get(1).rank());
        assertEquals(2, rows.get(1).outputCount());
        assertEquals(0, rows.get(1).claimedOutputCount());
        assertEquals("Beta", rows.get(2).name());
        assertEquals(3, rows.get(2).rank());
        assertEquals(1, rows.get(2).outputCount());
    }

    @Test
    void rankingsRejectUnknownSnapshot() {
        var failure = assertThrows(ApiException.class, () -> service(dataset())
                .rankings(new Scope(null, null, "AI", null), null, 2, 1, "snap-other"));
        assertEquals(400, failure.status());
    }

    @Test
    void trendsUseNaturalYearsAndNoBasePeriod() {
        var points = service(dataset()).trends(new Scope(null, null, "AI", null))
                .snapshot().result();
        assertEquals(2, points.size());
        assertEquals(2020, points.get(0).year());
        assertEquals(2, points.get(0).outputCount());
        assertEquals("no_base_period", points.get(0).comparisonStatus());
        assertEquals(2021, points.get(1).year());
        assertEquals(1, points.get(1).outputCount());
        assertEquals(-0.5, points.get(1).yearOnYear(), 0.0001);
    }

    @Test
    void networkPathCentralityUseSameFilteredGraph() {
        var service = service(dataset());
        var network = service.network(new Scope(null, null, "AI", null));
        assertEquals(3, network.snapshot().result().calculationNodeCount());
        assertEquals(2, network.snapshot().result().edges().size());

        var path = service.path(new Scope(null, null, "AI", null), 2, 3);
        assertEquals("ready", path.state());
        assertEquals(List.of("2", "1", "3"), path.scholarIds());

        var centrality = service.centrality(new Scope(null, null, "AI", null), 1);
        assertEquals(1.0, centrality.degreeCentrality(), 0.0001);
        assertEquals(0.5, service.centrality(new Scope(null, null, "AI", null), 2)
                .degreeCentrality(), 0.0001);
    }

    @Test
    void forecastNeedsEightPeriodsAndChecksBaseline() {
        var shortHistory = service(dataset()).forecast("AI", null, null);
        assertEquals("insufficient_data", shortHistory.state());
        assertTrue(shortHistory.forecast().isEmpty());

        var outputs = new ArrayList<StatsDataset.OutputFact>();
        for (int year = 2015; year <= 2022; year++) {
            outputs.add(new StatsDataset.OutputFact(year, "paper", year, false,
                    List.of(new StatsDataset.Authorship(1, "Alice", 10L)), List.of(1L)));
        }
        var eightYears = new StatsDataset(List.copyOf(outputs),
                List.of(new StatsDataset.Institution(10, "Alpha")), Map.of(1L, "AI"),
                Set.of(1L), AS_OF, false, true);
        var forecast = service(eightYears).forecast("AI", null, null);
        assertEquals("ready", forecast.state());
        assertEquals(1, forecast.forecast().size());
        assertEquals("2023", forecast.forecast().getFirst().period());
        assertEquals(1.0, forecast.forecast().getFirst().value(), 0.0001);
    }

    @Test
    void noPublishedSnapshotIsNotGenerated() {
        var empty = new StatsDataset(List.of(), List.of(), Map.of(), Set.of(), AS_OF, false, false);
        var overview = service(empty).overview(new Scope(null, null, "AI", null));
        assertEquals("not_generated", overview.state());
        assertNull(overview.snapshot());
    }

    @Test
    void tiedPagesKeepScopeAndSize() {
        var stats = service(dataset());
        var scope = new Scope(null, null, "AI", null);
        var first = stats.rankings(scope, null, 1, 1, null).snapshot();
        String id = first.meta().snapshotId();
        assertEquals(1, stats.rankings(scope, null, 2, 1, id).snapshot().result().getFirst().rank());
        assertEquals(3, stats.rankings(scope, null, 3, 1, id).snapshot().result().getFirst().rank());
        assertThrows(ApiException.class, () -> stats.rankings(scope, null, 2, 2, id));
        assertThrows(ApiException.class, () -> stats.rankings(scope, "paper", 2, 1, id));
        assertThrows(ApiException.class, () -> stats.rankings(scope, null, 2, 1, null));
        assertThrows(ApiException.class, () -> stats.rankings(scope, null, 0, 1, null));
        assertThrows(ApiException.class, () -> stats.rankings(scope, null, 1, 0, null));
        assertThrows(ApiException.class, () -> stats.overview(new Scope(2021, 2020, "AI", null)));
        assertEquals(100, stats.rankings(scope, null, 1, 101, null).snapshot().size());
    }

    @Test
    void unavailableSnapshotsNeverReportZero() {
        var scope = new Scope(null, null, "AI", null);
        for (String state : List.of("not_generated", "refreshing", "refresh_failed")) {
            var stats = new StatsService(key -> Publication.missing(state));
            assertEquals(state, stats.overview(scope).state());
            assertNull(stats.overview(scope).snapshot());
            assertNull(stats.rankings(scope, null, 1, 20, null).snapshot());
            assertNull(stats.trends(scope).snapshot());
        }
    }
}
