package com.asp.output.application;

import static com.asp.output.domain.OutputRead.*;
import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;

/** 验证归属署名、公开追溯、日期精度及来源完整度响应。 */
class ReadOutputsTest {
    private static final References REFS = new References(
            Map.of("20", new Person("作者乙", "unclaimed"), "10", new Person("作者甲", "claimed")),
            Map.of("1", "发表机构一", "2", "发表机构二"), Map.of("5", "数据治理"), Map.of("1", "CC BY 4.0"),
            Map.of("1", true, "2", false));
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
        assertEquals(new Completeness(2, 1, List.of(), "rule-1"), service.completeness("101"));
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

    @Test
    void preservesYearOnlyDateAndReportsMissingSourceWithoutCallingItQuality() {
        var service = outputs("paper", Map.of("abstract", "摘要"));
        assertEquals(new RelatedDate("2024", "year"), service.detail("101").detail().summary().relatedDate());
        var noSources = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                var head = new Head("101", "paper", "样本", new RelatedDate("2024", "year"), "2024", "4", true);
                return new Details(new Core(head, List.of(), null), Map.of("abstract", ""), List.of(), List.of(), List.of(), List.of());
            }
            @Override public List<Core> related(String id) { return List.of(); }
            @Override public List<SourceFact> sources(String id) { return List.of(); }
        };
        var result = new ReadOutputs(noSources, () -> REFS, "SRC-COMP-1").completeness("101");
        assertEquals(new Completeness(0, 0,
                List.of("authorships", "institutions", "fields", "abstract", "sources"), "SRC-COMP-1"), result);
        var nextRule = new ReadOutputs(noSources, () -> REFS, "SRC-COMP-2").completeness("101");
        assertEquals(result.missingFields(), nextRule.missingFields());
        assertEquals("SRC-COMP-2", nextRule.ruleVersion());
    }

    @Test
    void ranksTopTenAndMarksNoRelated() {
        var source = new Core(new Head("101", "paper", "数据治理与学术画像",
                new RelatedDate("2024", "year"), "2024", "4", true), List.of(), null);
        var close = new Core(new Head("102", "paper", "数据治理方法",
                new RelatedDate("2024", "year"), "2024", "1", true), List.of(), null);
        var close2 = new Core(new Head("103", "paper", "学术画像构建",
                new RelatedDate("2024", "year"), "2024", "1", true), List.of(), null);
        ReadOutputs.Store storage = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                return new Details(source, Map.of("keywords", List.of("数据治理", "学术画像")), List.of(), List.of(), List.of(), List.of());
            }
            @Override public List<Core> related(String id) { return List.of(); }
            @Override public List<SourceFact> sources(String id) { return List.of(); }
            @Override public List<RelatedCandidate> relatedCandidates(String id) {
                return List.of(new RelatedCandidate(close.head(), List.of("数据治理"), List.of("0812")),
                        new RelatedCandidate(close2.head(), List.of("学术画像"), List.of("0812")));
            }
            @Override public List<Core> relatedByIds(String id, List<String> candidateIds) {
                return List.of(close, close2);
            }
        };
        var reader = new ReadOutputs(storage, () -> REFS, "rule-1");
        var before = storage.detail("101");
        var related = reader.related("101");
        assertEquals("publicTitleAndKeywords", related.basis());
        assertEquals(related, reader.related("101"));
        assertEquals(before, storage.detail("101"));
        assertEquals(List.of("102", "103"), related.items().stream().map(Summary::id).toList());
        assertTrue(new RelatedOutputRanker().rank(
                new RelatedOutputRanker.Document(BigInteger.valueOf(101), "无共同词项", List.of(), List.of()),
                List.of(new RelatedOutputRanker.Document(BigInteger.valueOf(102), "材料科学", List.of(), List.of())), 10).isEmpty());

        ReadOutputs.Store noMatches = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                return new Details(source, Map.of("keywords", List.of("数据治理")), List.of(), List.of(), List.of(), List.of());
            }
            @Override public List<Core> related(String id) { return List.of(); }
            @Override public List<SourceFact> sources(String id) { return List.of(); }
            @Override public List<RelatedCandidate> relatedCandidates(String id) {
                return List.of(new RelatedCandidate(new Head("104", "paper", "材料科学",
                        null, null, "1", true), List.of(), List.of()));
            }
        };
        assertEquals(List.of(), new ReadOutputs(noMatches, () -> REFS, "rule-1").related("101").items());
    }

    @Test
    void marksGeneratedSupplementAndKeepsSourceLinksTraceable() {
        var source = new Core(new Head("101", "paper", "样本", new RelatedDate("2024", "year"),
                "2024", "4", true), List.of(), null);
        ReadOutputs.Store storage = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                return new Details(source, Map.of(), List.of(), List.of(), List.of(), List.of());
            }
            @Override public List<Core> related(String id) { return List.of(); }
            @Override public List<SourceFact> sources(String id) { return SOURCES.subList(0, 1); }
            @Override public SupplementFacts supplementFacts(String id) {
                return new SupplementFacts("本文提出新方法。能否提高准确率？", SOURCES.subList(0, 1));
            }
        };
        var reader = new ReadOutputs(storage, () -> REFS, "rule-1");
        var before = storage.supplementFacts("101");
        var supplement = reader.supplement("101");
        assertEquals(supplement, reader.supplement("101"));
        assertEquals(reader.completeness("101"), reader.completeness("101"));
        assertEquals(before, storage.supplementFacts("101"));
        assertTrue(supplement.generated());
        assertEquals(List.of("本文提出新方法。"), supplement.contributions());
        assertEquals(List.of("能否提高准确率？"), supplement.questions());
        assertEquals("source", supplement.links().getFirst().kind());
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
