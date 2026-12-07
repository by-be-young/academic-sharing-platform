package com.asp.scholar.api;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import com.asp.scholar.application.ScholarPortalService;
import com.asp.scholar.domain.OutputCounts;
import com.asp.scholar.domain.PanelState;
import com.asp.scholar.domain.ScholarPortal;
import com.asp.scholar.domain.ScholarProfile;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 门户接口契约外形：局部失败可区分、基础档案缺失返回 404 且不泄露内部信息。 */
@WebMvcTest(value = ScholarPortalController.class, properties = {
        "ASP_AUTH_JWT_SECRET=synthetic-scholar-test-secret-at-least-32-bytes",
        "ASP_SERVICE_TOKEN=synthetic-scholar-service-token-at-least-32-chars"
})
@Import({HttpBaseline.class, ApiExceptionHandler.class})
class ScholarPortalControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ScholarPortalService service;

    private static ScholarPortal portalWithFailedPanel() {
        Instant asOf = Instant.parse("2026-12-07T10:00:00Z");
        return new ScholarPortal(
            new ScholarProfile("1001", "示例学者", List.of("示例大学"), "claimed", "0000-0002-1825-0097"),
            null,
            new OutputCounts(3, 1, 0, 0),
            new ScholarPortal.PortalPanels(PanelState.unavailable(), PanelState.ready(asOf)),
            1L);
    }

    @Test
    @DisplayName("单板块失败仍返回 200，panelStatus 区分 ready 与 unavailable")
    void partialFailureKeepsPortal() throws Exception {
        given(service.read(anyString())).willReturn(portalWithFailedPanel());

        mockMvc.perform(get("/api/v1/scholars/1001").header("X-Trace-Id", "c1-06-portal"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.traceId").value("c1-06-portal"))
            .andExpect(jsonPath("$.data.scholar.name").value("示例学者"))
            .andExpect(jsonPath("$.data.scholar.claimState").value("claimed"))
            .andExpect(jsonPath("$.data.scholar.orcid").value("0000-0002-1825-0097"))
            .andExpect(jsonPath("$.data.researchFields").value(nullValue()))
            .andExpect(jsonPath("$.data.panelStatus.researchFields.state").value("unavailable"))
            .andExpect(jsonPath("$.data.panelStatus.researchFields.dataAsOf").value(nullValue()))
            .andExpect(jsonPath("$.data.outputCounts.paper").value(3))
            .andExpect(jsonPath("$.data.panelStatus.outputCounts.state").value("ready"))
            .andExpect(jsonPath("$.data.panelStatus.outputCounts.dataAsOf").value("2026-12-07T10:00:00Z"));
    }

    @Test
    @DisplayName("基础档案不存在返回 404 与统一错误信封")
    void missingScholarReturns404() throws Exception {
        given(service.read(anyString())).willThrow(ApiException.notFound("Scholar not found"));

        mockMvc.perform(get("/api/v1/scholars/9999").header("X-Trace-Id", "c1-06-missing"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value(40401))
            .andExpect(jsonPath("$.traceId").value("c1-06-missing"))
            .andExpect(jsonPath("$.details").isEmpty());
    }
}
