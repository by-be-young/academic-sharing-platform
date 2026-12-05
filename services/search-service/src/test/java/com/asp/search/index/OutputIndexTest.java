package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class OutputIndexTest {

    private static OutputIngestedEvent event(String eventId, String id, long version) {
        return new OutputIngestedEvent(eventId, id, version, "paper", "标题" + version,
                Set.of("计算机"), Set.of("inst-1"), 2024, 10);
    }

    @Test
    @DisplayName("重复 output.ingested 不产生重复文档")
    void duplicateEventDoesNotDuplicateDocument() {
        OutputIndex index = new OutputIndex();
        assertThat(index.apply(event("evt-1", "out-1", 1))).isEqualTo(ApplyResult.APPLIED);
        assertThat(index.apply(event("evt-1", "out-1", 1))).isEqualTo(ApplyResult.IGNORED_DUPLICATE);
        assertThat(index.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("旧版本不覆盖新版本")
    void staleVersionIsIgnored() {
        OutputIndex index = new OutputIndex();
        index.apply(event("evt-2", "out-2", 3));
        assertThat(index.apply(event("evt-1", "out-2", 2))).isEqualTo(ApplyResult.IGNORED_STALE);
        assertThat(index.get("out-2").version()).isEqualTo(3);
        assertThat(index.get("out-2").title()).isEqualTo("标题3");
    }

    @Test
    @DisplayName("新版本覆盖旧版本")
    void newerVersionWins() {
        OutputIndex index = new OutputIndex();
        index.apply(event("evt-3", "out-3", 1));
        assertThat(index.apply(event("evt-4", "out-3", 2))).isEqualTo(ApplyResult.APPLIED);
        assertThat(index.get("out-3").version()).isEqualTo(2);
    }
}
