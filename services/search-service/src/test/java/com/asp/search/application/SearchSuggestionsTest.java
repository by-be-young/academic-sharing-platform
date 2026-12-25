package com.asp.search.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class SearchSuggestionsTest {
    @Test
    void trimsPrefixAndCapsLimitBeforeReadingPublicIndex() {
        var calls = new java.util.ArrayList<SearchSuggestions.Query>();
        var service = new SearchSuggestions(query -> {
            calls.add(query);
            return java.util.stream.IntStream.range(0, 30)
                    .mapToObj(id -> new SearchSuggestions.Suggestion("SYNTHETIC-" + id, "output", Integer.toString(id)))
                    .toList();
        });

        assertEquals(20, service.execute(new SearchSuggestions.Query(" SYN ", 50)).size());
        assertEquals(new SearchSuggestions.Query("SYN", 20), calls.getFirst());
    }

    @Test
    void keepsZeroHitResponseSuccessfulAndRejectsMissingOrInvalidPrefix() {
        var service = new SearchSuggestions(query -> List.of());
        assertEquals(List.of(), service.execute(new SearchSuggestions.Query("凶凷", 10)));
        assertEquals("required", assertThrows(SearchSuggestions.InvalidQuery.class,
                () -> service.execute(new SearchSuggestions.Query(" ", 10))).reason());
        assertEquals("positive_integer_required", assertThrows(SearchSuggestions.InvalidQuery.class,
                () -> service.execute(new SearchSuggestions.Query("SYN", 0))).reason());
    }
}
