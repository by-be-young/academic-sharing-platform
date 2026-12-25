package com.asp.search.api;

import com.asp.search.domain.OutputSearch.InvalidQuery;
import com.asp.search.domain.OutputSearch.Sort;
import org.junit.jupiter.api.Test;
import org.springframework.util.LinkedMultiValueMap;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class OutputSearchControllerTest {
    @Test
    void acceptsRepeatedFiltersAndLimitsPageSizeBeforeCheckingWindow() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.addAll("type", List.of("patent", "paper"));
        parameters.addAll("field", List.of("B", "A"));
        parameters.addAll("institutionId", List.of("i_1", "i_2"));
        parameters.add("size", "200");
        parameters.add("page", "100");
        parameters.add("sort", "citations,desc");
        var query = OutputSearchController.parse(parameters, "test");
        assertEquals(List.of("paper", "patent"), query.criteria().types());
        assertEquals(List.of("A", "B"), query.criteria().fields());
        assertEquals(List.of("i_1", "i_2"), query.criteria().institutions());
        assertEquals(100, query.size());
        assertEquals(Sort.relevance, query.criteria().sort());
        parameters.set("page", "101");
        assertEquals("use_cursor_beyond_page_window",
                assertThrows(InvalidQuery.class, () -> OutputSearchController.parse(parameters, "test")).reason());
    }

    @Test
    void rejectsEmptyDuplicateOrConflictingQueryParameters() {
        var parameters = new LinkedMultiValueMap<String, String>();
        assertThrows(InvalidQuery.class, () -> OutputSearchController.parse(parameters, "test"));
        parameters.add("q", "检索");
        parameters.addAll("type", List.of("paper", "paper"));
        assertEquals("type", assertThrows(InvalidQuery.class,
                () -> OutputSearchController.parse(parameters, "test")).field());
        parameters.remove("type");
        parameters.add("page", "1");
        parameters.add("cursor", "signed");
        assertThrows(InvalidQuery.class, () -> OutputSearchController.parse(parameters, "test"));
        parameters.remove("page");
        assertNull(OutputSearchController.parse(parameters, "test").page());
    }

    @Test
    void parsesSuggestPrefixAndDefaultLimit() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add("prefix", " SYN ");
        assertEquals(new com.asp.search.application.SearchSuggestions.Query(" SYN ", 10),
                OutputSearchController.parseSuggest(parameters));
        parameters.set("limit", "0");
        assertEquals("positive_integer_required", assertThrows(
                com.asp.search.application.SearchSuggestions.InvalidQuery.class,
                () -> OutputSearchController.parseSuggest(parameters)).reason());
        parameters.set("limit", "20");
        parameters.add("prefix", "other");
        assertEquals("required", assertThrows(
                com.asp.search.application.SearchSuggestions.InvalidQuery.class,
                () -> OutputSearchController.parseSuggest(parameters)).reason());
    }
}
