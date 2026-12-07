package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OutputIndexTest {

    private static OutputIngestedEvent ev(String eventId, String outputId, long version) {
        return new OutputIngestedEvent(eventId, outputId, version, "paper", List.of("sch-1"),
                List.of("src-1"), "created", "标题" + version, Set.of("F01"), Set.of("inst-1"),
                2024, "year", 10);
    }

    @Test
    @DisplayName("重复 output.ingested 不产生重复文档")
    void duplicateEventDoesNotDuplicateDocument() {
        OutputIndex index = new OutputIndex();
        assertThat(index.apply(ev("evt-1", "out-1", 1))).isEqualTo(ApplyResult.APPLIED);
        assertThat(index.apply(ev("evt-1", "out-1", 1))).isEqualTo(ApplyResult.IGNORED_DUPLICATE);
        assertThat(index.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("旧版本不覆盖新版本")
    void staleVersionIsIgnored() {
        OutputIndex index = new OutputIndex();
        index.apply(ev("evt-2", "out-2", 3));
        assertThat(index.apply(ev("evt-1", "out-2", 2))).isEqualTo(ApplyResult.IGNORED_STALE);
        assertThat(index.get("out-2").outputVersion()).isEqualTo(3);
        assertThat(index.get("out-2").title()).isEqualTo("标题3");
    }

    @Test
    @DisplayName("新版本覆盖旧版本")
    void newerVersionWins() {
        OutputIndex index = new OutputIndex();
        index.apply(ev("evt-3", "out-3", 1));
        assertThat(index.apply(ev("evt-4", "out-3", 2))).isEqualTo(ApplyResult.APPLIED);
        assertThat(index.get("out-3").outputVersion()).isEqualTo(2);
    }

    @Test
    @DisplayName("removed 变更从索引移除")
    void removedChangeDeletesDocument() {
        OutputIndex index = new OutputIndex();
        index.apply(ev("evt-5", "out-5", 1));
        OutputIngestedEvent removed = new OutputIngestedEvent("evt-6", "out-5", 2, "paper",
                List.of(), List.of(), "removed", null, Set.of(), Set.of(), null, "year", null);
        assertThat(index.apply(removed)).isEqualTo(ApplyResult.APPLIED);
        assertThat(index.get("out-5")).isNull();
    }
}
