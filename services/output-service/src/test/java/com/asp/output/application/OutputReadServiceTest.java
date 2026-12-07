package com.asp.output.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.asp.commons.security.Identity;
import com.asp.commons.web.ApiException;
import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.OutputSnapshot;
import com.asp.output.domain.OutputType;
import com.asp.output.domain.RelatedResults;
import com.asp.output.domain.SourceCompleteness;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 成果读用例：四类字段映射、缺失值不伪造、对象权限与相关成果可解释依据。 */
class OutputReadServiceTest {

    private static OutputDetail.RelatedDate year() {
        return new OutputDetail.RelatedDate("2024", "year");
    }

    private static OutputDetail.ScholarCard author(String scholarId) {
        return new OutputDetail.ScholarCard(scholarId, "示例学者", List.of("示例大学"), "claimed");
    }

    private static OutputSnapshot snapshot(long id, OutputType type, OutputDetail.TypeDetails details,
                                           boolean publicVisible, List<String> keywords) {
        return new OutputSnapshot(id, type, "示例成果 " + id, year(),
            type == OutputType.PAPER ? 12 : null, publicVisible, null, List.of(), 0, details,
            List.of(new OutputDetail.Author("1001", "示例学者", 1, null, List.of("2001"))),
            List.of(author("1001")), List.of(new OutputDetail.Institution("2001", "示例大学")),
            List.of("0812"), keywords, Instant.parse("2026-12-01T00:00:00Z"));
    }

    private static StubPort portWith(OutputSnapshot... snapshots) {
        StubPort port = new StubPort();
        for (OutputSnapshot snapshot : snapshots) {
            port.snapshots.put(snapshot.id(), snapshot);
        }
        return port;
    }

    @Test
    @DisplayName("四类成果详情判别字段一致，缺失字段返回 null 而非编造")
    void fourTypesKeepOwnFieldsAndMissingValues() {
        OutputDetail.Paper paper = (OutputDetail.Paper) new OutputReadService(portWith(
            snapshot(1, OutputType.PAPER,
                new OutputDetail.Paper("paper", null, null, List.of("数据治理"), null), true, List.of())))
            .detail("1", null).typeDetails();
        assertNull(paper.doi());
        assertNull(paper.venue());

        OutputDetail.Patent patent = (OutputDetail.Patent) new OutputReadService(portWith(
            snapshot(2, OutputType.PATENT,
                new OutputDetail.Patent("patent", "CN123", List.of(), List.of(),
                    OutputDetail.RelatedDate.unknown(), OutputDetail.RelatedDate.unknown(), null),
                true, List.of())))
            .detail("2", null).typeDetails();
        assertEquals("CN123", patent.patentNumber());
        assertEquals(OutputDetail.RelatedDate.UNKNOWN, patent.applicationDate().precision());

        OutputDetail.Project project = (OutputDetail.Project) new OutputReadService(portWith(
            snapshot(3, OutputType.PROJECT,
                new OutputDetail.Project("project", null, null, null, null,
                    OutputDetail.RelatedDate.unknown(), OutputDetail.RelatedDate.unknown()),
                true, List.of())))
            .detail("3", null).typeDetails();
        assertNull(project.projectNumber());
        assertNull(project.institution());

        OutputDetail detail = new OutputReadService(portWith(
            snapshot(4, OutputType.AWARD,
                new OutputDetail.Award("award", "示例奖", null, 2024, List.of("示例学者"), null, List.of()),
                true, List.of())))
            .detail("4", null);
        OutputDetail.Award award = assertInstanceOf(OutputDetail.Award.class, detail.typeDetails());
        assertEquals("示例奖", award.awardName());
        assertEquals("award", detail.summary().type());
    }

    @Test
    @DisplayName("非公开成果：匿名 403，署名学者与治理角色可读")
    void privateOutputRequiresObjectPermission() {
        OutputReadService service = new OutputReadService(portWith(
            snapshot(10, OutputType.PAPER,
                new OutputDetail.Paper("paper", "10.1/x", "示例期刊", List.of(), 3), false, List.of())));

        assertEquals(403, assertThrows(ApiException.class, () -> service.detail("10", null)).status());
        assertEquals(403, assertThrows(ApiException.class, () -> service.detail("10",
            new Identity("9001", "other", Set.of(), "8888"))).status());

        assertEquals("示例成果 10", service.detail("10",
            new Identity("9002", "owner", Set.of(), "1001")).summary().title());
        assertEquals("示例成果 10", service.detail("10",
            new Identity("9003", "admin", Set.of("data:govern"), null)).summary().title());
    }

    @Test
    @DisplayName("成果不存在返回 404，与无对象权限可区分")
    void missingOutputIsNotFound() {
        OutputReadService service = new OutputReadService(portWith());
        assertEquals(404, assertThrows(ApiException.class, () -> service.detail("77", null)).status());
    }

    @Test
    @DisplayName("相关成果最多 10 条且 basis 固定为 publicTitleAndKeywords")
    void relatedIsBoundedAndExplainable() {
        StubPort port = portWith(snapshot(20, OutputType.PAPER,
            new OutputDetail.Paper("paper", null, null, List.of("数据治理"), null), true, List.of("数据治理")));
        port.related = List.of(
            new OutputDetail.Summary("21", "paper", "相关成果", List.of(), year(), null),
            new OutputDetail.Summary("22", "paper", "相关成果二", List.of(), year(), null));

        RelatedResults results = new OutputReadService(port).related("20", null);
        assertEquals(RelatedResults.BASIS_PUBLIC_TITLE_AND_KEYWORDS, results.basis());
        assertEquals(2, results.items().size());
        assertEquals(10, port.lastLimit, "调用方必须按契约上限取数");
    }

    @Test
    @DisplayName("来源完整度报告缺失字段与已登记来源数")
    void sourceCompletenessReportsMissingFields() {
        SourceCompleteness completeness = new OutputReadService(portWith(
            new OutputSnapshot(30, OutputType.PAPER, "无摘要成果",
                OutputDetail.RelatedDate.unknown(), null, true, null, List.of(), 0,
                new OutputDetail.Paper("paper", null, null, List.of(), null),
                List.of(), List.of(), List.of(), List.of(), List.of(), null)))
            .sourceCompleteness("30", null);

        assertTrue(completeness.missingFields().contains("abstract"));
        assertTrue(completeness.missingFields().contains("sources"));
        assertTrue(completeness.missingFields().contains("summary.relatedDate"));
        assertEquals(0, completeness.sourceCount());
        assertEquals("SRC-COMP-1", completeness.ruleVersion());
    }

    /** 桩端口：按标识返回快照，并记录相关成果请求上限。 */
    private static class StubPort implements OutputReadPort {
        private final Map<Long, OutputSnapshot> snapshots = new LinkedHashMap<>();
        private List<OutputDetail.Summary> related = List.of();
        private int lastLimit;

        @Override
        public Optional<OutputSnapshot> load(long outputId) {
            return Optional.ofNullable(snapshots.get(outputId));
        }

        @Override
        public List<OutputDetail.Summary> related(OutputSnapshot source, int limit) {
            lastLimit = limit;
            return related.stream().limit(limit).toList();
        }
    }
}
