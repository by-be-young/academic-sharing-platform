package com.asp.search.web;

import com.asp.search.config.SearchConfig;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 合成测试配置仅用于加载既有认证过滤器，不连接认证服务或使用真实凭据。
@WebMvcTest(value = SearchController.class, properties = {
        "ASP_AUTH_JWT_SECRET=synthetic-search-test-secret-at-least-32-bytes",
        "ASP_SERVICE_TOKEN=synthetic-search-service-token-at-least-32-characters"
})
@Import(SearchConfig.class)
class SearchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("检索服务保留认证过滤器，拒绝无效 Bearer")
    void invalidBearerIsRejected() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs").param("type", "paper")
                        .header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("空条件返回 400")
    void emptyQueryReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.details").isArray())
                .andExpect(jsonPath("$.details").isEmpty());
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
    @DisplayName("沿用网关透传的 X-Trace-Id，不本地另造")
    void traceIdIsPropagatedFromHeader() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs").param("type", "paper")
                        .header("X-Trace-Id", "c1-06-trace-001"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Trace-Id", "c1-06-trace-001"))
                .andExpect(jsonPath("$.traceId").value("c1-06-trace-001"));
    }

    @Test
    @DisplayName("缺失 X-Trace-Id 时由过滤器补一个非空值")
    void traceIdGeneratedWhenHeaderMissing() throws Exception {
        mockMvc.perform(get("/api/v1/search/outputs").param("type", "paper"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.traceId").isNotEmpty());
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
