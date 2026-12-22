package com.asp.search.application;

import com.asp.search.domain.OutputSearch.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** 校验页码转游标后的快照生命周期，避免跨快照重复或漏读。 */
class SearchOutputsTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final RecordingIndex index = new RecordingIndex();
    private final SearchOutputs service = new SearchOutputs(index, new SearchCursor(json, "isolated-test-key"));
    private final Criteria filter = new Criteria("", List.of("paper"), List.of(), List.of(),
            null, null, Sort.recency);
    private final Request page = new Request(filter, List.of(), 2, 1, null);

    /** 记录真实调用参数，续页只有沿用首个切片的定位键才可成功。 */
    private final class RecordingIndex implements SearchOutputs.Index {
        private final com.fasterxml.jackson.databind.JsonNode after = json.createArrayNode().add(2025).add("2").add(42);
        private RuntimeException failure;
        private String closed;
        private int opened;

        public String open() {
            opened++;
            return "initial";
        }

        public SearchOutputs.Slice search(String pit, Request request, int offset,
                                          com.fasterxml.jackson.databind.JsonNode key) {
            if (failure != null) throw failure;
            boolean first = request.cursor() == null;
            assertEquals(first ? "initial" : "updated", pit);
            assertEquals(first ? 1 : 0, offset);
            assertEquals(first ? null : after, key);
            var item = new Item(first ? "2" : "3", "paper", "合成论文", List.of(), null, 0, 1, "unknown");
            return new SearchOutputs.Slice(first ? "updated" : "last", List.of(item), 3, after, Map.of());
        }

        public void close(String pit) {
            closed = pit;
        }
    }

    /** 第二页从偏移 1 开始，续页必须沿用更新后的 PIT 和排序键。 */
    @Test
    void resumesAndClosesLatestSnapshot() {
        var result = service.execute(page);
        assertNotNull(result.nextCursor());
        assertNull(index.closed);
        var next = new Request(filter, List.of(), null, 1, result.nextCursor());
        assertNull(service.execute(next).nextCursor());
        assertEquals(1, index.opened);
        assertEquals("last", index.closed);
    }

    /** 首次请求失败必须释放已打开的快照，并保留异常原因。 */
    @Test
    void releasesFailedFirstRequest() {
        var failure = new SearchOutputs.Unavailable("合成依赖故障");
        index.failure = failure;
        assertSame(failure, assertThrows(SearchOutputs.Unavailable.class, () -> service.execute(page)));
        assertEquals("initial", index.closed);
    }
}
