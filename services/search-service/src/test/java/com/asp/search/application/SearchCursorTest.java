package com.asp.search.application;

import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.InvalidQuery;
import com.asp.search.domain.OutputSearch.Sort;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import com.asp.search.domain.OutputSearch.Request;

import static org.junit.jupiter.api.Assertions.*;

class SearchCursorTest {
    @Test
    void signsSnapshotOrderingAndCriteriaAndEnforcesBothLifetimes() throws Exception {
        var mapper = new ObjectMapper().findAndRegisterModules();
        var cursors = new SearchCursor(mapper, "isolated-test-key");
        var now = Instant.parse("2026-12-05T00:00:00Z");
        String query = cursors.key(new Criteria("", List.of("paper"), List.of(), List.of(), null, null,
                Sort.relevance));
        var state = new SearchCursor.State("pit", query, mapper.readTree("[1.5,\"item-2\",42]"), 2,
                now, now.plusSeconds(14 * 60));
        var token = cursors.encode(state);
        assertEquals(state, cursors.decode(token, query, now.plusSeconds(899)));
        assertEquals("expired_cursor_restart_search", assertThrows(InvalidQuery.class,
                () -> cursors.decode(token, query, now.plusSeconds(900))).reason());
        var idle = cursors.encode(new SearchCursor.State("pit", query, state.after(), 2, now, now));
        assertEquals("expired_cursor_restart_search", assertThrows(InvalidQuery.class,
                () -> cursors.decode(idle, query, now.plusSeconds(120))).reason());
        assertEquals("query_changed_restart_search", assertThrows(InvalidQuery.class,
                () -> cursors.decode(token, "other", now)).reason());
        assertEquals("invalid_cursor_restart_search", assertThrows(InvalidQuery.class,
                () -> cursors.decode("altered" + token, query, now)).reason());
    }

    @Test
    void pageTagFollowsSnapshotResultAndIdleWindow() {
        var json = new ObjectMapper().findAndRegisterModules();
        var cursors = new SearchCursor(json, "isolated-test-key");
        var query = new Criteria("model", List.of(), List.of(), List.of(), null, null, Sort.relevance);
        var request = new Request(query, List.of(), 1, 10, null);
        var first = new SearchOutputs.Slice("pit1", List.of(), 10, null, Map.of());
        var changed = new SearchOutputs.Slice("pit1", List.of(), 11, null, Map.of());
        var refreshed = new SearchOutputs.Slice("pit2", List.of(), 10, null, Map.of());
        var now = Instant.parse("2026-12-29T00:00:00Z");
        var tag = cursors.pageTag(request, first, now);
        assertEquals(tag, cursors.pageTag(request, first, now.plusMillis(500)));
        assertNotEquals(tag, cursors.pageTag(request, first, now.plusSeconds(60)));
        assertNotEquals(tag, cursors.pageTag(request, refreshed, now));
        assertNotEquals(tag, cursors.pageTag(request, changed, now));
        assertNotEquals(tag, cursors.pageTag(new Request(query, List.of(), 1, 5, null), first, now));
    }
}
