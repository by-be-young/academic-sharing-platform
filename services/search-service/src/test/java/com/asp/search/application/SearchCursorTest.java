package com.asp.search.application;

import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.InvalidQuery;
import com.asp.search.domain.OutputSearch.Sort;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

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
}
