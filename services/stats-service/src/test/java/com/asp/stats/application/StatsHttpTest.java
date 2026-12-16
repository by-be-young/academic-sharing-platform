package com.asp.stats.application;

import static com.asp.stats.application.StatsServiceTest.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.asp.commons.web.ApiExceptionHandler;
import com.asp.stats.api.StatsController;
import com.asp.stats.domain.StatsDataset.OutputFact;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** 基础统计 HTTP 映射、响应信封和错误码。 */
class StatsHttpTest {
    private static final String ROOT = "/api/v1/stats/";

    private MockMvc mvc(List<OutputFact> facts) {
        return MockMvcBuilders.standaloneSetup(new StatsController(withOutputs(facts)))
                .addFilters(com.asp.commons.web.HttpBaseline.filter())
                .setControllerAdvice(new ApiExceptionHandler()).build();
    }

    @Test
    void overviewRankingsTrends() throws Exception {
        var api = mvc(List.of(paper(1, 1, 2)));
        for (String route : List.of("overview", "rankings", "trends")) {
            api.perform(get(ROOT + route).param("field", "AI"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.code").value(0))
                    .andExpect(jsonPath("$.traceId").isString())
                    .andExpect(jsonPath("$.data.snapshot.meta.snapshotId").isString())
                    .andExpect(jsonPath("$.data.snapshot.meta.isMock").isBoolean())
                    .andExpect(jsonPath("$.data.snapshot.result").exists());
        }
        api.perform(get(ROOT + "rankings?field=AI&page=2"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value(40001));
    }
}
