package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import com.asp.search.model.OutputDoc;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存投影实现：把 output.ingested 事件落到可检索文档。
 *
 * <p>幂等边界：同一 eventId 只生效一次；同一 outputId 的旧 version 不覆盖新 version。
 * 生产环境由 ES 侧 external version + 事件去重表承担，本类为同语义的本地实现，
 * 便于无中间件环境下验证语义（见 README）。
 */
public class OutputIndex {

    private final Map<String, OutputDoc> docs = new ConcurrentHashMap<>();
    private final Map<String, Long> appliedEventIds = new ConcurrentHashMap<>();

    public ApplyResult apply(OutputIngestedEvent event) {
        if (event.eventId() != null && appliedEventIds.putIfAbsent(event.eventId(), event.version()) != null) {
            return ApplyResult.IGNORED_DUPLICATE;
        }
        OutputDoc incoming = new OutputDoc(
                event.outputId(), event.type(), event.title(),
                event.fields() == null ? Set.of() : Set.copyOf(event.fields()),
                event.institutionIds() == null ? Set.of() : Set.copyOf(event.institutionIds()),
                event.year(), event.citationCount(), event.version());
        final ApplyResult[] result = {ApplyResult.APPLIED};
        docs.compute(event.outputId(), (id, existing) -> {
            if (existing != null && existing.version() >= incoming.version()) {
                result[0] = ApplyResult.IGNORED_STALE;
                return existing;
            }
            return incoming;
        });
        return result[0];
    }

    public Collection<OutputDoc> snapshot() {
        return new LinkedHashMap<>(docs).values();
    }

    public OutputDoc get(String id) {
        return docs.get(id);
    }

    public int size() {
        return docs.size();
    }
}
