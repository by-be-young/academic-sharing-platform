package com.asp.stats.application;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.AnalysisSnapshots;
import com.asp.stats.domain.StatsView.Scope;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class StatsServiceTest {
    private static final Instant AS_OF = Instant.parse("2026-12-01T00:00:00Z");

    private static StatsDataset dataset() {
        var outputs = List.of(
                new StatsDataset.OutputFact(1, "paper", 2020, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", Set.of(10L)),
                                new StatsDataset.Authorship(2, "Bob", Set.of(10L, 11L))),
                        List.of(1L)),
                new StatsDataset.OutputFact(2, "patent", 2020, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", Set.of(10L)),
                                new StatsDataset.Authorship(3, "Cara", Set.of(12L))),
                        List.of(1L)),
                new StatsDataset.OutputFact(3, "project", 2021, false,
                        List.of(new StatsDataset.Authorship(3, "Cara", Set.of(12L))),
                        List.of(1L)));
        var institutions = List.of(new StatsDataset.Institution(10, "Alpha"),
                new StatsDataset.Institution(11, "Beta"),
                new StatsDataset.Institution(12, "Gamma"));
        return new StatsDataset(outputs, institutions, Map.of(1L, "AI", 2L, "BIO"),
                Set.of(1L), AS_OF, false, true);
    }

    private static StatsService service(StatsDataset dataset) {
        return new StatsService(() -> dataset, run -> {}, new AnalysisSnapshots() {
            private final Map<String, Snapshot> snapshots = new HashMap<>();
            public Snapshot save(Snapshot snapshot) {
                return snapshots.computeIfAbsent(snapshot.meta().snapshotId(), ignored -> snapshot);
            }
            public Optional<Snapshot> find(String id) {
                return Optional.ofNullable(snapshots.get(id));
            }
        });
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
        var facts = dataset();
        var before = facts.toString();
        var service = service(facts);
        var network = service.network(new Scope(null, null, "AI", null), "2");
        assertEquals(3, network.snapshot().result().calculationNodeCount());
        assertEquals(2, network.snapshot().result().edges().size());

        var path = service.path(new Scope(null, null, "AI", null), "2", "3");
        assertEquals("ready", path.state());
        assertEquals(List.of("2", "1", "3"), path.scholarIds());

        var centrality = service.centrality(new Scope(null, null, "AI", null), "1");
        assertEquals(1.0, centrality.degreeCentrality(), 0.0001);
        assertEquals(0.5, service.centrality(new Scope(null, null, "AI", null), "2")
                .degreeCentrality(), 0.0001);
        var scope = new Scope(null, null, "AI", null);
        assertEquals(network.snapshot().result(), service.network(scope, "2").snapshot().result());
        assertEquals(path, service.path(scope, "2", "3"));
        assertEquals(centrality, service.centrality(scope, "1"));
        assertEquals(before, facts.toString());
    }

    @Test
    void graphOperationsShareSnapshotAndNoPathIsExplicit() {
        var outputs = new ArrayList<>(dataset().outputs());
        outputs.add(new StatsDataset.OutputFact(4, "paper", 2022, false,
                List.of(new StatsDataset.Authorship(4, "Dora", Set.of(12L)),
                        new StatsDataset.Authorship(5, "Eli", Set.of(12L))), List.of(1L)));
        var service = service(new StatsDataset(List.copyOf(outputs), dataset().institutions(),
                dataset().fieldCodes(), dataset().claimedScholarIds(), AS_OF, false, true));
        var scope = new Scope(null, null, "AI", null);

        var network = service.network(scope, "2");
        var path = service.path(scope, "1", "4");
        var centrality = service.centrality(scope, "1");

        assertEquals(network.snapshot().meta().snapshotId(), path.snapshotId());
        assertEquals(path.snapshotId(), centrality.snapshotId());
        assertEquals("no_path", path.state());
        assertTrue(path.scholarIds().isEmpty());
        assertEquals(0.5, centrality.degreeCentrality());
    }

    @Test
    void filteredSubgraphRecomputesItsNodeCountAndCentrality() {
        var service = service(dataset());
        var network = service.network(new Scope(2021, 2021, "AI", null), "3");
        assertEquals(1, network.snapshot().result().calculationNodeCount());
        assertEquals(0.0, network.snapshot().result().nodes().getFirst().degreeCentrality());
        assertEquals(0.0, service.centrality(new Scope(2021, 2021, "AI", null), "3")
                .degreeCentrality());
    }

    @Test
    void institutionFilterIncludesEveryRecordedAffiliation() {
        var network = service(dataset()).network(new Scope(null, null, "AI", "11"), "1");
        assertEquals(2, network.snapshot().result().calculationNodeCount());
        assertEquals(1, network.snapshot().result().edges().size());
    }

    @Test
    void everyGraphOperationRejectsNodeAndEdgeLimits() {
        var manyAuthors = new ArrayList<StatsDataset.Authorship>();
        for (int id = 1; id <= 501; id++) {
            manyAuthors.add(new StatsDataset.Authorship(id, "Scholar " + id, Set.of(10L)));
        }
        var tooManyNodes = new StatsDataset(List.of(new StatsDataset.OutputFact(1, "paper", 2020,
                false, List.copyOf(manyAuthors), List.of(1L))), List.of(), Map.of(1L, "AI"),
                Set.of(), AS_OF, false, true);
        var nodeService = service(tooManyNodes);
        var failure = assertThrows(ApiException.class, () -> nodeService.path(
                new Scope(null, null, "AI", null), "1", "2"));
        assertEquals(422, failure.status());
        failure = assertThrows(ApiException.class, () -> nodeService.network(
                new Scope(null, null, "AI", null), "1"));
        assertEquals(422, failure.status());

        var manyEdgeAuthors = new ArrayList<StatsDataset.Authorship>();
        for (int id = 1; id <= 101; id++) {
            manyEdgeAuthors.add(new StatsDataset.Authorship(id, "Scholar " + id, Set.of(10L)));
        }
        var tooManyEdges = new StatsDataset(List.of(new StatsDataset.OutputFact(1, "paper", 2020,
                false, List.copyOf(manyEdgeAuthors), List.of(1L))), List.of(), Map.of(1L, "AI"),
                Set.of(), AS_OF, false, true);
        failure = assertThrows(ApiException.class, () -> service(tooManyEdges)
                .centrality(new Scope(null, null, "AI", null), "1"));
        assertEquals(422, failure.status());
    }

    @Test
    void forecastNeedsEightPeriodsAndChecksBaseline() {
        var shortHistory = service(dataset()).forecast("AI", null, null);
        assertEquals("insufficient_data", shortHistory.state());
        assertTrue(shortHistory.forecast().isEmpty());

        var outputs = new ArrayList<StatsDataset.OutputFact>();
        for (int year = 2015; year <= 2022; year++) {
            outputs.add(new StatsDataset.OutputFact(year, "paper", year, false,
                    List.of(new StatsDataset.Authorship(1, "Alice", Set.of(10L))), List.of(1L)));
        }
        var eightYears = new StatsDataset(List.copyOf(outputs),
                List.of(new StatsDataset.Institution(10, "Alpha")), Map.of(1L, "AI"),
                Set.of(1L), AS_OF, false, true);
        var before = eightYears.toString();
        var forecast = service(eightYears).forecast("AI", null, null);
        assertEquals(forecast, service(eightYears).forecast("AI", null, null));
        assertEquals(before, eightYears.toString());
        assertEquals("ready", forecast.state());
        assertEquals(1, forecast.forecast().size());
        assertEquals("2023", forecast.forecast().getFirst().period());
        assertEquals(1.0, forecast.forecast().getFirst().value(), 0.0001);
    }

    @Test
    void forecastColdStartIsInsufficientAndMissingYearsAreZeroPeriods() {
        var coldStart = new StatsDataset(List.of(), List.of(), Map.of(1L, "AI"), Set.of(),
                AS_OF, false, false);
        var unavailable = service(coldStart).forecast("AI", null, null);
        assertEquals("insufficient_data", unavailable.state());
        assertTrue(unavailable.history().isEmpty());

        var sparseHistory = new StatsDataset(List.of(
                new StatsDataset.OutputFact(1, "paper", 2010, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", Set.of())), List.of(1L)),
                new StatsDataset.OutputFact(2, "paper", 2017, false,
                        List.of(new StatsDataset.Authorship(1, "Alice", Set.of())), List.of(1L))),
                List.of(), Map.of(1L, "AI"), Set.of(), AS_OF, false, true);
        var forecast = service(sparseHistory).forecast("AI", null, null);
        assertEquals(8, forecast.history().size());
        assertEquals("2011", forecast.history().get(1).period());
        assertEquals(0.0, forecast.history().get(1).value());
    }

    @Test
    void noPublishedSnapshotIsNotGenerated() {
        var empty = new StatsDataset(List.of(), List.of(), Map.of(), Set.of(), AS_OF, false, false);
        var service = service(empty);
        var scope = new Scope(null, null, "AI", null);
        var overview = service.overview(scope);
        assertEquals("not_generated", overview.state());
        assertNull(overview.snapshot());
        assertEquals("not_generated", service.network(scope, "1").state());
        assertEquals("not_generated", service.path(scope, "1", "2").state());
        assertEquals("not_generated", service.centrality(scope, "1").state());
        assertNull(service.forecast("AI", null, null).snapshotId());
    }
}
