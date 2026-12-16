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
        return new StatsService(() -> dataset.publishedSnapshot()
                ? new Publication("ready", "fixture", "v1", AS_OF, dataset)
                : new Publication("not_generated", null, null, null, null));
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
    void rankingsRejectInvalidPageAndRequireSnapshotAfterFirstPage() {
        var service = service(dataset());
        assertEquals(400, assertThrows(ApiException.class, () -> service.rankings(
                new Scope(null, null, "AI", null), null, 0, 20, null)).status());
        assertEquals(400, assertThrows(ApiException.class, () -> service.rankings(
                new Scope(null, null, "AI", null), null, 2, 20, null)).status());
        var page = service.rankings(new Scope(null, null, "AI", null), null, 1, 101, null);
        assertEquals(100, page.snapshot().size());
    }

    @Test
    void rankingsCountAllInstitutionsButDeduplicateSameOutputInstitution() {
        var output = new StatsDataset.OutputFact(9, "paper", 2024, false,
                List.of(new StatsDataset.Authorship(9, "Dee", Set.of(10L, 11L)),
                        new StatsDataset.Authorship(10, "Eli", Set.of(10L))), List.of(1L));
        var multiInstitution = new StatsDataset(List.of(output), dataset().institutions(),
                Map.of(1L, "AI"), Set.of(9L), AS_OF, false, true);
        var rankings = service(multiInstitution).rankings(
                new Scope(null, null, "AI", null), null, 1, 20, null).snapshot().result();
        assertEquals(2, rankings.size());
        assertEquals(1, rankings.get(0).outputCount());
        assertEquals(1, rankings.get(0).claimedOutputCount());
        assertEquals(1, rankings.get(1).outputCount());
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

    private static final Scope AI = new Scope(null, null, "AI", null);

    @Test
    void pinnedPagesPreserveTiesAndRejectChanges() {
        var stats = service(dataset());
        var first = stats.rankings(AI, null, 1, 1, null).snapshot();
        String id = first.meta().snapshotId();
        var second = stats.rankings(AI, null, 2, 1, id).snapshot();
        assertEquals(1, second.result().getFirst().rank());
        assertEquals("12", second.result().getFirst().institutionId());
        assertEquals(3, stats.rankings(AI, null, 3, 1, id).snapshot().result().getFirst().rank());
        assertThrows(ApiException.class, () -> stats.rankings(AI, "paper", 2, 1, id));
        assertThrows(ApiException.class, () -> stats.rankings(AI, null, 2, 2, id));
        assertThrows(ApiException.class, () -> stats.rankings(AI, null, Integer.MAX_VALUE, 1, id));
        assertThrows(ApiException.class, () -> stats.rankings(new Scope(2020, 2021, "AI", null), null, 2, 1, id));
    }

    @Test
    void missingYearInstitutionAndCalendarGap() {
        var outputs = new ArrayList<>(dataset().outputs());
        outputs.add(new StatsDataset.OutputFact(4, "award", null, false, List.of(), List.of(1L)));
        outputs.add(new StatsDataset.OutputFact(5, "award", 2023, false, List.of(), List.of(1L)));
        outputs.add(outputs.getFirst());
        var stats = withOutputs(outputs);
        var result = stats.overview(AI).snapshot().result();
        assertEquals(5, result.effectiveOutputs());
        assertEquals(1, result.unknownYearOutputs());
        assertEquals(2, result.unknownInstitutionOutputs());
        assertNull(stats.trends(AI).snapshot().result().getLast().yearOnYear());
        assertEquals(2, stats.overview(new Scope(2020, 2020, "AI", null)).snapshot().result().effectiveOutputs());
        assertThrows(ApiException.class, () -> stats.trends(new Scope(2021, 2020, "AI", null)));
    }

    static StatsService withOutputs(List<StatsDataset.OutputFact> outputs) {
        return service(new StatsDataset(outputs, dataset().institutions(), dataset().fieldCodes(),
                Set.of(1L), AS_OF, false, true));
    }

    static StatsDataset.OutputFact paper(int id, int... authors) {
        return new StatsDataset.OutputFact(id, "paper", 2020, false,
                java.util.Arrays.stream(authors).mapToObj(i -> new StatsDataset.Authorship(i, "S" + i, 10L))
                        .toList(), List.of(1L));
    }
}
