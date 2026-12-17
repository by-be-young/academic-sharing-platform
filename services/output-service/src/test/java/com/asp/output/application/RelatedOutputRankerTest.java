package com.asp.output.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.math.BigInteger;
import org.junit.jupiter.api.Test;

/** 验证相关成果 TF-IDF、Top10、同分稳定排序和冷启动语义。 */
class RelatedOutputRankerTest {
    @Test
    void ranksByTitleKeywordsAndFieldAndExcludesUnrelated() {
        var source = new RelatedOutputRanker.Document(BigInteger.ONE, "数据治理与学术画像",
                List.of("数据治理", "学术画像"), List.of("0812"));
        var candidates = List.of(
                new RelatedOutputRanker.Document(BigInteger.TWO, "材料科学", List.of("材料科学"), List.of("0805")),
                new RelatedOutputRanker.Document(BigInteger.valueOf(3), "数据治理方法", List.of("数据治理"), List.of("0812")),
                new RelatedOutputRanker.Document(BigInteger.valueOf(4), "学术画像构建", List.of("学术画像"), List.of("0812")));
        var ranked = new RelatedOutputRanker().rank(source, candidates, 10);
        assertEquals(List.of(BigInteger.valueOf(3), BigInteger.valueOf(4)), ranked);
    }

    @Test
    void returnsAtMostTenAndStableIdOrderForTies() {
        var candidates = new ArrayList<RelatedOutputRanker.Document>();
        for (long id = 2; id <= 15; id++) {
            candidates.add(new RelatedOutputRanker.Document(BigInteger.valueOf(id), "数据治理", List.of(), List.of()));
        }
        var ranked = new RelatedOutputRanker().rank(
                new RelatedOutputRanker.Document(BigInteger.ONE, "数据治理", List.of(), List.of()), candidates, 10);
        assertEquals(10, ranked.size());
        assertEquals(List.of(2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L, 10L, 11L).stream()
                .map(BigInteger::valueOf).toList(), ranked);
    }

    @Test
    void coldStartHasNoRelatedResult() {
        var result = new RelatedOutputRanker().rank(
                new RelatedOutputRanker.Document(BigInteger.ONE, "数据治理", List.of(), List.of()),
                List.of(new RelatedOutputRanker.Document(BigInteger.TWO, "材料科学", List.of(), List.of())), 10);
        assertTrue(result.isEmpty());
    }
}
