package com.asp.search.api;

import com.asp.search.domain.OutputSearch.InvalidQuery;
import com.asp.search.domain.OutputSearch.SearchIn;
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
        assertEquals(SearchIn.all, query.criteria().searchIn());
        // 1001 页（10,010 条）在扩大后的线性分页窗口内可直接访问。
        parameters.set("page", "1001");
        assertEquals(1001, OutputSearchController.parse(parameters, "test").page());
        parameters.set("page", "20001");
        assertEquals("page_out_of_window",
                assertThrows(InvalidQuery.class, () -> OutputSearchController.parse(parameters, "test")).reason());
    }

    @Test
    void parsesSearchInAndFallsBackToAllForUnknownScope() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add("q", "刘一飞");
        parameters.add("searchIn", "author");
        assertEquals(SearchIn.author, OutputSearchController.parse(parameters, "test").criteria().searchIn());
        parameters.set("searchIn", "unknown-scope");
        assertEquals(SearchIn.all, OutputSearchController.parse(parameters, "test").criteria().searchIn());
    }

    @Test
    void parsesIncludeMockAndRejectsInvalidBoolean() {
        var parameters = new LinkedMultiValueMap<String, String>();
        parameters.add("q", "数据");
        assertTrue(OutputSearchController.parse(parameters, "test").criteria().includeMock());
        parameters.add("includeMock", "false");
        assertFalse(OutputSearchController.parse(parameters, "test").criteria().includeMock());
        parameters.set("includeMock", "0");
        assertFalse(OutputSearchController.parse(parameters, "test").criteria().includeMock());
        parameters.set("includeMock", "not-bool");
        assertEquals("boolean_required", assertThrows(InvalidQuery.class,
                () -> OutputSearchController.parse(parameters, "test")).reason());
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
