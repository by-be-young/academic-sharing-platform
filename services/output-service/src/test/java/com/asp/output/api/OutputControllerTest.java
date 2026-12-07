package com.asp.output.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.asp.commons.web.ApiException;
import com.asp.commons.web.ApiExceptionHandler;
import com.asp.commons.web.HttpBaseline;
import com.asp.output.application.OutputReadService;
import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.RelatedResults;
import com.asp.output.domain.SourceCompleteness;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** 成果接口契约外形：详情四类字段、越权 403、相关成果与来源完整度。 */
@WebMvcTest(value = OutputController.class, properties = {
        "ASP_AUTH_JWT_SECRET=synthetic-output-test-secret-at-least-32-bytes",
        "ASP_SERVICE_TOKEN=synthetic-output-service-token-at-least-32-chars"
})
@Import({HttpBaseline.class, ApiExceptionHandler.class})
class OutputControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OutputReadService service;

    private static OutputDetail paperDetail() {
        OutputDetail.ScholarCard card = new OutputDetail.ScholarCard("1001", "示例学者",
            List.of("示例大学"), "claimed");
        return new OutputDetail(
            new OutputDetail.Summary("1", "paper", "示例论文",
                List.of(card), new OutputDetail.RelatedDate("2024", "year"), 12),
            null,
            List.of(new OutputDetail.Source("5001", "https://example.org/1",
                java.time.Instant.parse("2026-11-12T02:00:00Z"), "ext-1", "CC-BY", "示例来源")),
            new OutputDetail.Paper("paper", null, null, List.of("数据治理"), 12),
            List.of(new OutputDetail.Author("1001", "示例学者", 1, null, List.of("2001"))),
            List.of(new OutputDetail.Institution("2001", "示例大学")),
            List.of("0812"),
            List.of("数据治理"),
            List.of());
    }

    @Test
    @DisplayName("论文详情返回四类字段、缺失值 null 与来源引用")
    void paperDetailKeepsContractShape() throws Exception {
        given(service.detail(anyString(), any())).willReturn(paperDetail());

        mockMvc.perform(get("/api/v1/outputs/1").header("X-Trace-Id", "c1-06-output"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.code").value(0))
            .andExpect(jsonPath("$.traceId").value("c1-06-output"))
            .andExpect(jsonPath("$.data.summary.type").value("paper"))
            .andExpect(jsonPath("$.data.typeDetails.type").value("paper"))
            .andExpect(jsonPath("$.data.typeDetails.doi").doesNotExist())
            .andExpect(jsonPath("$.data.summary.relatedDate.precision").value("year"))
            .andExpect(jsonPath("$.data.authorships[0].authorOrder").value(1))
            .andExpect(jsonPath("$.data.institutions[0].name").value("示例大学"))
            .andExpect(jsonPath("$.data.sources[0].license").value("CC-BY"))
            .andExpect(jsonPath("$.data.relatedOutputs").isEmpty());
    }

    @Test
    @DisplayName("无对象权限返回 403 且不带资源内容")
    void unauthorizedObjectReturns403() throws Exception {
        given(service.detail(anyString(), any())).willThrow(ApiException.forbidden("Output access denied"));

        mockMvc.perform(get("/api/v1/outputs/9"))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value(40301))
            .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    @DisplayName("相关成果返回固定 basis，来源完整度返回缺失字段")
    void relatedAndCompletenessShapes() throws Exception {
        given(service.related(anyString(), any())).willReturn(RelatedResults.of(List.of()));
        given(service.sourceCompleteness(anyString(), any()))
            .willReturn(new SourceCompleteness(2, 1, List.of("abstract"), "SRC-COMP-1"));

        mockMvc.perform(get("/api/v1/outputs/1/related"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.basis").value("publicTitleAndKeywords"))
            .andExpect(jsonPath("$.data.items").isEmpty());

        mockMvc.perform(get("/api/v1/outputs/1/source-completeness"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sourceCount").value(2))
            .andExpect(jsonPath("$.data.registeredSourceCount").value(1))
            .andExpect(jsonPath("$.data.missingFields[0]").value("abstract"))
            .andExpect(jsonPath("$.data.ruleVersion").value("SRC-COMP-1"));
    }
}
