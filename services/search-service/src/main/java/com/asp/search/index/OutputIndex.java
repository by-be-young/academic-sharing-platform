package com.asp.search.index;

import com.asp.search.event.OutputIngestedEvent;
import com.asp.search.model.OutputDoc;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 内存投影：把 output.ingested 事件落到可检索文档。
 *
 * <p>幂等边界：同一 eventId 只生效一次；同一 outputId 的旧 outputVersion 不覆盖新版本。
 * 生产环境由 ES 的 {@code _id=outputId} + {@code version_type=external_gte} 与事件去重表承担。
 */
public class OutputIndex {

    private final Map<String, OutputDoc> docs = new ConcurrentHashMap<>();
    private final Map<String, Long> appliedEventIds = new ConcurrentHashMap<>();

    public ApplyResult apply(OutputIngestedEvent event) {
        if (event.eventId() != null && appliedEventIds.putIfAbsent(event.eventId(), event.outputVersion()) != null) {
            return ApplyResult.IGNORED_DUPLICATE;
        }
        if ("removed".equals(event.change())) {
            docs.remove(event.outputId());
            return ApplyResult.APPLIED;
        }
        OutputDoc incoming = new OutputDoc(
                event.outputId(), event.type(), event.title(),
                event.fieldCodes() == null ? Set.of() : Set.copyOf(event.fieldCodes()),
                event.institutionIds() == null ? Set.of() : Set.copyOf(event.institutionIds()),
                event.publishYear(),
                event.datePrecision() == null ? "year" : event.datePrecision(),
                event.citationCount(),
                java.util.List.of(),
                event.outputVersion());
        final ApplyResult[] result = {ApplyResult.APPLIED};
        docs.compute(event.outputId(), (id, existing) -> {
            if (existing != null && existing.outputVersion() >= incoming.outputVersion()) {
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
