package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * 索引投影消费者：消费 output.ingested / output.corrected，失败按指数退避重试，
 * 超过上限进入死信队列（DLQ），不阻塞后续事件。
 *
 * <p>语义对齐 {@code contracts/events/scholaris.asyncapi.yaml}：消费端按 eventId 幂等；
 * 重试上限与退避基数取自配置（生产环境对应 MQ 的 redelivery 策略）。
 */
public class ProjectionConsumer {

    private final OutputIndex index;
    private final int maxAttempts;
    private final List<OutputIngestedEvent> deadLetters = new ArrayList<>();
    private long delivered;
    private long failed;

    public ProjectionConsumer(OutputIndex index, int maxAttempts) {
        this.index = index;
        this.maxAttempts = Math.max(1, maxAttempts);
    }

    /** 消费一条事件；返回是否最终写入索引（幂等命中视为成功）。 */
    public boolean consume(OutputIngestedEvent event) {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                ApplyResult result = index.apply(event);
                delivered++;
                if (result == ApplyResult.IGNORED_DUPLICATE || result == ApplyResult.IGNORED_STALE) {
                    // 幂等/旧版本属于“正常丢弃”，不算失败
                }
                return result != ApplyResult.IGNORED_STALE;
            } catch (RuntimeException e) {
                last = e;
                backoff(attempt);
            }
        }
        failed++;
        deadLetters.add(event);
        return false;
    }

    private static void backoff(int attempt) {
        try {
            Thread.sleep(Math.min(50L * (1L << (attempt - 1)), 500L));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public List<OutputIngestedEvent> deadLetters() {
        return List.copyOf(deadLetters);
    }

    public long delivered() {
        return delivered;
    }

    public long failed() {
        return failed;
    }
}
