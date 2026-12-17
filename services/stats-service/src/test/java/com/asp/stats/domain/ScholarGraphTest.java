package com.asp.stats.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.ArrayList;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ScholarGraphTest {
    @Test
    void eachUniqueOutputAndCoauthorPairContributesOneEdgeWeight() {
        var authors = List.of(new StatsDataset.Authorship(1, "A", Set.of()),
                new StatsDataset.Authorship(1, "A", Set.of()),
                new StatsDataset.Authorship(2, "B", Set.of()));
        var graph = ScholarGraph.fromOutputs(List.of(new ScholarGraph.Output(7, authors),
                new ScholarGraph.Output(7, authors), new ScholarGraph.Output(8, authors)));
        assertEquals(1, graph.edgeCount());
        assertEquals(2, graph.edges().getFirst().sharedOutputCount());
    }

    @Test
    void breadthFirstPathUsesFewestEdgesAndStableIds() {
        var graph = ScholarGraph.fromOutputs(List.of(
                output(1, 1, 2), output(2, 1, 3), output(3, 3, 4), output(4, 4, 2)));
        assertEquals(List.of("1", "2"), graph.shortestPath("1", "2"));
        assertEquals(List.of("1", "2", "4"), graph.shortestPath("1", "4"));
        assertEquals(List.of(), graph.shortestPath("999", "999"));
        assertEquals(2.0 / 3.0, graph.degreeCentrality("1"));
    }

    @Test
    void refusesGraphsAboveDisplayLimits() {
        assertThrows(ScholarGraph.GraphTooLargeException.class,
                () -> ScholarGraph.requireWithinLimits(501, 0));
        assertThrows(ScholarGraph.GraphTooLargeException.class,
                () -> ScholarGraph.requireWithinLimits(500, 5001));
    }

    @Test
    void acceptsExactlyFiveHundredNodesAndFiveThousandEdges() {
        var outputs = new ArrayList<ScholarGraph.Output>();
        for (long id = 1; id <= 500; id++) {
            outputs.add(new ScholarGraph.Output(id, List.of(
                    new StatsDataset.Authorship(id, "S" + id, Set.of()))));
        }
        long outputId = 501;
        outer: for (long first = 1; first <= 500; first++) {
            for (long second = first + 1; second <= 500; second++) {
                outputs.add(output(outputId++, first, second));
                if (outputId == 5501) {
                    break outer;
                }
            }
        }
        var graph = ScholarGraph.fromOutputs(outputs);
        assertEquals(500, graph.nodeCount());
        assertEquals(5000, graph.edgeCount());
        outputs.add(output(outputId, 499, 500));
        assertThrows(ScholarGraph.GraphTooLargeException.class, () -> ScholarGraph.fromOutputs(outputs));
    }

    @Test
    void disconnectedNodesContributeToDenominatorAndSingletonHasZeroDegree() {
        var graph = ScholarGraph.fromOutputs(List.of(output(1, 1, 2), output(2, 3, 4)));
        assertEquals(1.0 / 3.0, graph.degreeCentrality("1"));
        assertEquals(List.of(), graph.shortestPath("1", "4"));
        assertEquals(List.of("1"), graph.shortestPath("1", "1"));
        var singleton = ScholarGraph.fromOutputs(List.of(new ScholarGraph.Output(1,
                List.of(new StatsDataset.Authorship(1, "A", Set.of())))));
        assertEquals(0.0, singleton.degreeCentrality("1"));
    }

    private static ScholarGraph.Output output(long outputId, long first, long second) {
        return new ScholarGraph.Output(outputId, List.of(
                new StatsDataset.Authorship(first, "Scholar " + first, Set.of()),
                new StatsDataset.Authorship(second, "Scholar " + second, Set.of())));
    }
}
