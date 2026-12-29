package com.asp.search.application;

import com.asp.search.domain.OutputSearch.*;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** 在同一个查询快照内完成结果、分面与游标推进。 */
@Service
public class SearchOutputs {
    private final Index index;
    private final SearchCursor cursors;

    SearchOutputs(Index index, SearchCursor cursors) {
        this.index = index;
        this.cursors = cursors;
    }

    public Result execute(Request request) {
        return execute(request, false).result();
    }

    public record Page(Result result, String tag) {}

    /** 仅为匿名首屏生成验证器。续页仍按原游标校验与推进。 */
    public Page execute(Request request, boolean anonymous) {
        var queryKey = cursors.key(request.criteria());
        var now = Instant.now();
        var previous = request.cursor() == null ? null : cursors.decode(request.cursor(), queryKey, now);
        String pit = previous == null ? index.open() : previous.pit();
        int offset = previous == null ? (request.page() - 1) * request.size() : 0;
        long seen = previous == null ? offset : previous.seen();
        try {
            var slice = index.search(pit, request, offset, previous == null ? null : previous.after());
            pit = slice.pit();
            seen += slice.items().size();
            String next = null;
            if (!slice.items().isEmpty() && seen < slice.total()) {
                var first = previous == null ? now : previous.first();
                next = cursors.encode(new SearchCursor.State(pit, queryKey, slice.after(), seen, first, now));
            } else {
                index.close(pit);
            }
            var result = new Result(slice.items(), slice.total(), request.page(), request.size(), next,
                    request.criteria().sort(), slice.facets());
            String tag = anonymous && previous == null && request.page() == 1
                    ? cursors.pageTag(request, slice, now) : null;
            return new Page(result, tag);
        } catch (RuntimeException failure) {
            if (previous == null) {
                index.close(pit);
            }
            throw failure;
        }
    }

    public interface Index {
        String open();
        Slice search(String pit, Request request, int offset, JsonNode after);
        void close(String pit);
    }

    public record Slice(String pit, List<Item> items, long total, JsonNode after, Map<Facet, List<Bucket>> facets) {}

    public static class Unavailable extends RuntimeException {
        public Unavailable(String message, Throwable cause) {
            super(message, cause);
        }

        public Unavailable(String message) {
            super(message);
        }
    }
}
