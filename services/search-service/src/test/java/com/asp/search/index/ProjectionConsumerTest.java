package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class ProjectionConsumerTest {

    private static OutputIngestedEvent ev(String eventId, String outputId, long version) {
        return new OutputIngestedEvent(eventId, outputId, version, "paper", List.of("sch-1"),
                List.of("src-1"), "created", "标题", Set.of("F01"), Set.of("inst-1"), 2024, "year", 10);
    }

    /** 前两次 apply 抛异常、第三次成功的索引桩，用于验证重试路径。 */
    private static OutputIndex flakyIndex(AtomicInteger calls) {
        return new OutputIndex() {
            @Override
            public ApplyResult apply(OutputIngestedEvent event) {
                if (calls.incrementAndGet() < 3) {
                    throw new IllegalStateException("模拟写入失败");
                }
                return super.apply(event);
            }
        };
    }

    @Test
    @DisplayName("失败重试后成功，不进入死信")
    void retryUntilSuccess() {
        AtomicInteger calls = new AtomicInteger();
        ProjectionConsumer consumer = new ProjectionConsumer(flakyIndex(calls), 3);
        assertThat(consumer.consume(ev("evt-1", "out-1", 1))).isTrue();
        assertThat(calls.get()).isEqualTo(3);
        assertThat(consumer.deadLetters()).isEmpty();
        assertThat(consumer.delivered()).isEqualTo(1);
    }

    @Test
    @DisplayName("重试耗尽后进入死信队列")
    void exhaustedRetriesGoToDeadLetter() {
        AtomicInteger calls = new AtomicInteger();
        OutputIndex alwaysFail = new OutputIndex() {
            @Override
            public ApplyResult apply(OutputIngestedEvent event) {
                calls.incrementAndGet();
                throw new IllegalStateException("持续失败");
            }
        };
        ProjectionConsumer consumer = new ProjectionConsumer(alwaysFail, 2);
        assertThat(consumer.consume(ev("evt-2", "out-2", 1))).isFalse();
        assertThat(calls.get()).isEqualTo(2);
        assertThat(consumer.deadLetters()).hasSize(1);
        assertThat(consumer.failed()).isEqualTo(1);
    }

    @Test
    @DisplayName("重复事件不重复计数为失败")
    void duplicateIsSuccess() {
        OutputIndex index = new OutputIndex();
        ProjectionConsumer consumer = new ProjectionConsumer(index, 2);
        consumer.consume(ev("evt-3", "out-3", 1));
        assertThat(consumer.consume(ev("evt-3", "out-3", 1))).isTrue();
        assertThat(consumer.deadLetters()).isEmpty();
        assertThat(index.size()).isEqualTo(1);
    }
}
