package com.asp.output.application;

import static com.asp.output.domain.OutputRead.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 验证归属署名、公开追溯、日期精度及来源完整度响应。 */
class ReadOutputsTest {
    private static final References REFS = new References(
            Map.of("20", new Person("作者乙", "unclaimed"), "10", new Person("作者甲", "claimed")),
            Map.of("1", "发表机构一", "2", "发表机构二"), Map.of("5", "数据治理"), Map.of("1", "CC BY 4.0"));
    private static final List<SourceFact> SOURCES = List.of(
            new SourceFact("1", "https://example.org/paper", "2026-12-06T00:00:00Z", "item-1", "示例库"),
            new SourceFact("1", "https://example.org/paper-v2", "2026-12-06T01:00:00Z", "item-2", "示例库"),
            new SourceFact("2", "obs://internal/snapshot", "2026-12-06T01:00:00Z", "hidden", null));

    @Test
    void keepsAuthorshipsDistinctAndExposesOnlyPublicSources() {
        var service = outputs("paper", Map.of("abstract", "样本摘要", "keywords", List.of("署名", "署名")));
        var result = service.detail("101");
        var detail = result.detail();
        assertEquals("4", result.version());
        assertEquals(List.of("10", "20"), detail.summary().authors().stream().map(Author::id).toList());
        assertEquals(List.of("发表机构一", "发表机构二"), detail.summary().authors().getFirst().institutionNames());
        assertEquals(List.of("claimed", "unclaimed"), detail.summary().authors().stream().map(Author::claimState).toList());
        assertEquals(List.of(1L, 2L), detail.authorships().stream().map(Authorship::authorOrder).toList());
        assertEquals(List.of("数据治理"), detail.fields());
        assertEquals(List.of("署名"), detail.keywords());
        assertEquals(2, detail.sources().size());
        assertEquals("CC BY 4.0", detail.sources().getFirst().license());
        assertEquals(new Completeness(3, 2, List.of("url", "license", "attribution"), "rule-1"), service.completeness("101"));
    }

    @Test
    void exposesPatentDatesWithTheirTruePrecision() {
        var type = (Map<?, ?>) outputs("patent", Map.of("endDate", "2024-03-07")).detail("101").detail().typeDetails();
        assertEquals(new RelatedDate(null, "unknown"), type.get("applicationDate"));
        assertEquals(new RelatedDate("2024-03-07", "day"), type.get("grantDate"));
        assertEquals(List.of("作者甲", "作者乙"), type.get("inventors"));
    }

    @Test
    void distinguishesExplicitLinksFromRecommendationsAndPreservesUnpublishedMetadata() {
        var service = outputs("award", Map.of("name", "样本奖", "institutionId", "2"));
        var detail = service.detail("101").detail();
        assertEquals(List.of("获得者"), ((Map<?, ?>) detail.typeDetails()).get("recipients"));
        assertEquals(List.of(), detail.relatedOutputs());
        assertEquals("publicTitleAndKeywords", service.related("101").basis());
        var supplement = service.supplement("101");
        assertFalse(supplement.generated());
        assertTrue(supplement.questions().isEmpty());
        assertEquals(2, supplement.links().size());
    }

    @Test
    void maintainedNamesAndPartialDatesPreserveContractValuesWithoutChangingAuthorships() {
        for (var date : List.of(new RelatedDate("2025", "year"), new RelatedDate("2025-06", "month"),
                new RelatedDate("2025-06-07", "day"), new RelatedDate(null, "unknown"))) {
            var extension = new java.util.LinkedHashMap<String, Object>();
            extension.put("inventors", List.of("未建档发明人", "作者乙"));
            extension.put("grantValue", date.value());
            extension.put("grantPrecision", date.precision());
            var detail = outputs("patent", extension).detail("101").detail();
            assertEquals(date, ((Map<?, ?>) detail.typeDetails()).get("grantDate"));
            assertEquals(List.of("未建档发明人", "作者乙"), ((Map<?, ?>) detail.typeDetails()).get("inventors"));
            assertEquals(List.of("10", "20"), detail.authorships().stream().map(Authorship::scholarId).toList());
        }
        var principal = (Map<?, ?>) outputs("project", Map.of("principalName", "未建档负责人")).detail("101").detail().typeDetails();
        assertEquals("未建档负责人", principal.get("principal"));
        var oldPrincipal = (Map<?, ?>) outputs("project", Map.of("principalId", "20")).detail("101").detail().typeDetails();
        assertEquals("作者乙", oldPrincipal.get("principal"));
        var award = (Map<?, ?>) outputs("award", Map.of("awardYearSet", "1", "awardYear", "2023")).detail("101").detail().typeDetails();
        assertEquals(2023, award.get("awardYear"));
        var cleared = (Map<?, ?>) outputs("award", Map.of("awardYearSet", "1")).detail("101").detail().typeDetails();
        assertNull(cleared.get("awardYear"));
        var legacy = (Map<?, ?>) outputs("award", Map.of()).detail("101").detail().typeDetails();
        assertEquals(2024, legacy.get("awardYear"));
    }

    private static ReadOutputs outputs(String type, Map<String, Object> extension) {
        var head = new Head("101", type, "样本", new RelatedDate("2024", "year"), "2024", "4", true);
        var core = new Core(head, List.of(new Signature("10", 1L, "作者", List.of("1", "2")),
                new Signature("20", 2L, null, List.of())), null);
        ReadOutputs.Store storage = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                return new Details(core, extension, List.of("5"), SOURCES, List.of("获得者"), List.of());
            }
            @Override public List<Core> related(String id) { return List.of(core); }
            @Override public List<SourceFact> sources(String id) { return SOURCES; }
        };
        return new ReadOutputs(storage, () -> REFS, "rule-1");
    }
}
