package com.asp.output.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 相关成果 TF-IDF 排序：Top10、排除自身、同分稳定、冷启动 no_related。 */
class RelatedOutputRankerTest {

    private static final RelatedOutputRanker.Document SOURCE =
        new RelatedOutputRanker.Document(1, "数据治理与学术画像", List.of("数据治理", "学术画像"), List.of("0812"));

    @Test
    @DisplayName("相关成果按标题关键词和领域计算 TF-IDF 余弦，无共同词项排除")
    void ranksPositiveCandidates() {
        List<RelatedOutputRanker.Document> candidates = List.of(
            new RelatedOutputRanker.Document(2, "数据治理方法", List.of("数据治理"), List.of("0812")),
            new RelatedOutputRanker.Document(3, "材料科学", List.of("材料科学"), List.of("0805")),
            new RelatedOutputRanker.Document(4, "数据治理与学术画像研究", List.of("数据治理", "学术画像"), List.of("0812")),
            new RelatedOutputRanker.Document(5, "学术画像构建", List.of("学术画像"), List.of("0812")));

        List<Long> ranked = new RelatedOutputRanker().rank(SOURCE, candidates, 10);

        assertEquals(4L, ranked.get(0));
        assertTrue(ranked.contains(2L));
        assertTrue(ranked.contains(5L));
        assertFalse(ranked.contains(3L));
    }

    @Test
    @DisplayName("同分按成果标识升序，返回不超过上限")
    void stableTieOrder() {
        List<RelatedOutputRanker.Document> candidates = List.of(
            new RelatedOutputRanker.Document(8, "数据治理", List.of(), List.of()),
            new RelatedOutputRanker.Document(7, "数据治理", List.of(), List.of()));

        List<Long> ranked = new RelatedOutputRanker().rank(
            new RelatedOutputRanker.Document(1, "数据治理", List.of(), List.of()), candidates, 10);

        assertEquals(List.of(7L, 8L), ranked);
    }

    @Test
    @DisplayName("不足两条有共同词项的候选返回 no_related 空列表")
    void coldStartReturnsNoRelated() {
        List<RelatedOutputRanker.Document> candidates = List.of(
            new RelatedOutputRanker.Document(2, "数据治理", List.of(), List.of()),
            new RelatedOutputRanker.Document(3, "材料科学", List.of(), List.of()));

        assertTrue(new RelatedOutputRanker().rank(
            new RelatedOutputRanker.Document(1, "数据治理", List.of(), List.of()), candidates, 10).isEmpty());
    }
}
