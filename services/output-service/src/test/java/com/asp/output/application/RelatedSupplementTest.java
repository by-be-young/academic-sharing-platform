package com.asp.output.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.asp.output.domain.OutputRead.Core;
import com.asp.output.domain.OutputRead.Details;
import com.asp.output.domain.OutputRead.Head;
import com.asp.output.domain.OutputRead.References;
import com.asp.output.domain.OutputRead.RelatedDate;
import com.asp.output.domain.OutputRead.Signature;
import com.asp.output.domain.OutputRead.SourceFact;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** C2-06：相关成果 TF-IDF 排序、冷启动空列表与补充说明生成标记。 */
class RelatedSupplementTest {
    private static final References REFS = new References(Map.of(), Map.of(), Map.of(), Map.of());
    private static final List<SourceFact> SOURCES = List.of(
            new SourceFact("s1", "https://example.org/1", "2024-01-01", "e1", "来源一"));

    private static Core core(String id, String title) {
        var head = new Head(id, "paper", title, new RelatedDate("2024", "year"), "2024", "1", true);
        return new Core(head, List.of(), 0L);
    }

    private static ReadOutputs service(String sourceTitle, Map<String, Object> extension, List<Core> related) {
        var source = core("101", sourceTitle);
        ReadOutputs.Store store = new ReadOutputs.Store() {
            @Override public Details detail(String id) {
                return new Details(source, extension, List.of("5"), SOURCES, List.of(), List.of());
            }
            @Override public List<Core> related(String id) { return related; }
            @Override public List<SourceFact> sources(String id) { return SOURCES; }
        };
        return new ReadOutputs(store, () -> REFS, "rule-1");
    }

    @Test
    void coldStartReturnsEmptyRelatedList() {
        var service = service("深度学习图像识别", Map.of(),
                List.of(core("102", "深度学习图像识别")));
        var related = service.related("101");
        assertTrue(related.items().isEmpty());
        assertEquals("publicTitleAndKeywords", related.basis());
    }

    @Test
    void ranksMoreSimilarCandidateFirstAndLimitsToTen() {
        var candidates = List.of(
                core("201", "深度学习图像识别"),
                core("202", "深度学习"),
                core("203", "深度学习图像识别方法"));
        var service = service("深度学习图像识别", Map.of(), candidates);
        var related = service.related("101");
        assertFalse(related.items().isEmpty());
        assertTrue(related.items().size() <= 10);
        assertEquals("201", related.items().get(0).id());
        assertEquals("publicTitleAndKeywords", related.basis());
    }

    @Test
    void supplementMarksGeneratedWhenAbstractYieldsContent() {
        var service = service("样本", Map.of("abstract", "本文提出新方法。能否提高准确率？"), List.of());
        var supplement = service.supplement("101");
        assertTrue(supplement.generated());
        assertEquals(List.of("本文提出新方法。"), supplement.contributions());
        assertEquals(List.of("能否提高准确率？"), supplement.questions());
        assertEquals(1, supplement.links().size());
    }

    @Test
    void supplementNotGeneratedWithoutAbstract() {
        var service = service("样本", Map.of(), List.of());
        var supplement = service.supplement("101");
        assertFalse(supplement.generated());
        assertTrue(supplement.contributions().isEmpty());
        assertTrue(supplement.questions().isEmpty());
    }

    @Test
    void excludesSelfAndTruncatesThirteenTiedCandidates() {
        var candidates = java.util.stream.IntStream.rangeClosed(101, 114)
                .mapToObj(i -> core(Integer.toString(215 - i), "学术成果治理")).toList();
        var items = service("学术成果治理", Map.of(), candidates).related("101").items();
        assertEquals(java.util.stream.IntStream.rangeClosed(102, 111)
                .mapToObj(Integer::toString).toList(), items.stream().map(item -> item.id()).toList());
    }

    @Test
    void reportsMissingLicenseAndTheActiveRule() {
        var service = service("学术成果治理", Map.of(), List.of());
        var value = service.completeness("101");
        assertEquals(1, value.sourceCount());
        assertEquals(0, value.registeredSourceCount());
        assertEquals(List.of("authorships", "institutions", "abstract"), value.missingFields());
        assertEquals("rule-1", value.ruleVersion());
    }
}
