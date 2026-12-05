package com.asp.search.query;

import com.asp.search.event.OutputIngestedEvent;
import com.asp.search.index.IndexAliasRegistry;
import com.asp.search.index.OutputIndex;
import com.asp.search.model.OutputDoc;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OutputSearchEngineTest {

    private OutputIndex index;
    private OutputSearchEngine engine;

    private static OutputIngestedEvent ev(String eventId, String outputId, String type, String title,
                                          Set<String> fields, Set<String> institutions,
                                          Integer publishYear, Integer citationCount) {
        return new OutputIngestedEvent(eventId, outputId, 1, type, List.of("sch-1"), List.of("src-1"),
                "created", title, fields, institutions, publishYear, "year", citationCount);
    }

    @BeforeEach
    void setUp() {
        index = new OutputIndex();
        engine = new OutputSearchEngine(index, IndexAliasRegistry.defaults());
        index.apply(ev("e1", "o1", "paper", "学术成果治理研究", Set.of("F01", "F02"), Set.of("inst-1"), 2024, 30));
        index.apply(ev("e2", "o2", "patent", "成果治理专利", Set.of("F01"), Set.of("inst-2"), 2023, 5));
        index.apply(ev("e3", "o3", "paper", "推荐系统综述", Set.of("F01"), Set.of("inst-1"), 2022, 100));
        index.apply(ev("e4", "o4", "project", "数据治理项目", Set.of("F02"), Set.of("inst-3"), 2024, null));
    }

    private static SearchQuery query(List<String> types, List<String> fields, List<String> inst,
                                     Integer from, Integer to, String sort, int page, int size, String cursor) {
        return new SearchQuery("", types, fields, inst, from, to, sort, page, size, cursor);
    }

    @Test
    @DisplayName("同一字段多值按 OR 匹配")
    void multiValueIsOr() {
        SearchPage page = engine.search(query(List.of("paper", "patent"), List.of(), List.of(),
                null, null, "relevance", 1, 20, null), Set.of());
        assertThat(page.items()).extracting(OutputDoc::outputId).containsExactlyInAnyOrder("o1", "o2", "o3");
        assertThat(page.total()).isEqualTo(3);
    }

    @Test
    @DisplayName("跨字段按 AND 组合")
    void crossFieldIsAnd() {
        SearchPage page = engine.search(query(List.of("paper", "patent"), List.of("F01"), List.of("inst-1"),
                null, null, "relevance", 1, 20, null), Set.of());
        assertThat(page.items()).extracting(OutputDoc::outputId).containsExactlyInAnyOrder("o1", "o3");
    }

    @Test
    @DisplayName("年份范围过滤包含边界")
    void yearRangeInclusive() {
        SearchPage page = engine.search(query(List.of(), List.of(), List.of(),
                2023, 2024, "relevance", 1, 20, null), Set.of());
        assertThat(page.items()).extracting(OutputDoc::outputId).containsExactlyInAnyOrder("o1", "o2", "o4");
    }

    @Test
    @DisplayName("分面计数与筛选结果一致")
    void facetsMatchFilteredResult() {
        SearchPage page = engine.search(query(List.of("paper"), List.of(), List.of(),
                null, null, "relevance", 1, 20, null), Set.of("type", "field", "year", "institutionId"));
        assertThat(OutputSearchEngine.facetCounts(page.facets().get("type"))).containsEntry("paper", 2L);
        long fieldSum = page.facets().get("field").stream().mapToLong(FacetValue::count).sum();
        assertThat(fieldSum).isEqualTo(3);
        long yearSum = page.facets().get("year").stream().mapToLong(FacetValue::count).sum();
        assertThat(yearSum).isEqualTo(page.total());
    }

    @Test
    @DisplayName("翻页无重复且覆盖全量")
    void paginationHasNoDuplicatesAndCoversAll() {
        List<String> seen = new ArrayList<>();
        int pageNo = 1;
        String cursor = null;
        while (true) {
            SearchPage page = engine.search(query(List.of(), List.of(), List.of(),
                    2000, null, "relevance", pageNo, 2, cursor), Set.of());
            page.items().forEach(i -> seen.add(i.outputId()));
            if (page.nextCursor() == null) {
                break;
            }
            cursor = page.nextCursor();
            pageNo++;
        }
        assertThat(seen).hasSize(4);
        assertThat(new HashSet<>(seen)).hasSize(4);
    }

    @Test
    @DisplayName("排序稳定：分页之间不串页")
    void sortingIsStableAcrossPages() {
        SearchPage first = engine.search(query(List.of(), List.of(), List.of(),
                2000, null, "citations", 1, 2, null), Set.of());
        SearchPage second = engine.search(query(List.of(), List.of(), List.of(),
                2000, null, "citations", 2, 2, null), Set.of());
        List<String> ids = new ArrayList<>();
        first.items().forEach(i -> ids.add(i.outputId()));
        second.items().forEach(i -> ids.add(i.outputId()));
        assertThat(ids).containsExactly("o3", "o1", "o2", "o4");
        assertThat(ids).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("游标绑定查询指纹，换条件后失效")
    void cursorIsBoundToQuery() {
        SearchPage first = engine.search(query(List.of(), List.of(), List.of(),
                2000, null, "relevance", 1, 2, null), Set.of());
        String cursor = first.nextCursor();
        assertThatThrownBy(() -> engine.search(query(List.of("paper"), List.of(), List.of(),
                2020, null, "relevance", 2, 2, cursor), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("空条件返回 40001")
    void emptyQueryRejected() {
        assertThatThrownBy(() -> engine.search(query(List.of(), List.of(), List.of(),
                null, null, "relevance", 1, 20, null), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("yearTo 小于 yearFrom 返回参数错误")
    void invalidYearRangeRejected() {
        assertThatThrownBy(() -> engine.search(query(List.of(), List.of(), List.of(),
                2025, 2020, "relevance", 1, 20, null), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("size 超上限截断为 100")
    void sizeIsTruncated() {
        SearchPage page = engine.search(query(List.of(), List.of(), List.of(),
                2000, null, "relevance", 1, 500, null), Set.of());
        assertThat(page.size()).isEqualTo(100);
    }

    @Test
    @DisplayName("页码窗口超过 10000 条要求改用游标")
    void deepPagingRejected() {
        assertThatThrownBy(() -> engine.search(query(List.of(), List.of(), List.of(),
                null, null, "relevance", 200, 100, null), Set.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("查询不依赖物理索引名：别名切换后结果不变")
    void queryDoesNotDependOnPhysicalIndexName() {
        IndexAliasRegistry registry = IndexAliasRegistry.defaults();
        OutputSearchEngine bound = new OutputSearchEngine(index, registry);
        SearchPage before = bound.search(query(List.of("paper"), List.of(), List.of(),
                null, null, "relevance", 1, 20, null), Set.of());
        registry.registerPhysical("asp_outputs_v2");
        registry.switchTo("asp_outputs_v2");
        SearchPage after = bound.search(query(List.of("paper"), List.of(), List.of(),
                null, null, "relevance", 1, 20, null), Set.of());
        assertThat(after.total()).isEqualTo(before.total());
        assertThat(after.items()).extracting(OutputDoc::outputId)
                .containsExactlyElementsOf(before.items().stream().map(OutputDoc::outputId).toList());
    }
}
