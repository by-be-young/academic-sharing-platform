package com.asp.search.web;

import com.asp.search.config.SearchConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(SearchController.class)
@Import(SearchConfig.class)
class SearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("空条件返回 400")
    void emptyQueryReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("合法查询返回统一外层")
    void validQueryReturnsEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs").param("type", "paper"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.effectiveSort").value("relevance"))
                .andExpect(jsonPath("$.traceId").exists());
    }

    @Test
    @DisplayName("yearTo 小于 yearFrom 返回 400")
    void invalidYearRangeReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs")
                        .param("type", "paper")
                        .param("yearFrom", "2025")
                        .param("yearTo", "2020"))
                .andExpect(status().isBadRequest());
    }
}
