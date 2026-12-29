package com.asp.search.application;

import java.util.List;
import org.springframework.stereotype.Service;

/** 公开成果标题与学者姓名联想的应用编排。 */
@Service
public class SearchSuggestions {
    public record Query(String prefix, int limit, boolean includeMock) {
        public Query(String prefix, int limit) {
            this(prefix, limit, true);
        }
    }
    public record Suggestion(String text, String entityType, String entityId) {}

    public interface Index {
        List<Suggestion> search(Query query);
    }

    private final Index index;

    SearchSuggestions(Index index) {
        this.index = index;
    }

    /** 联想使用公开索引，硬上限与契约保持一致；零命中由索引返回空列表。 */
    public List<Suggestion> execute(Query query) {
        if (query.prefix() == null || query.prefix().isBlank()) {
            throw new InvalidQuery("prefix", "required");
        }
        if (query.limit() < 1) {
            throw new InvalidQuery("limit", "positive_integer_required");
        }
        int limit = Math.min(query.limit(), 20);
        return index.search(new Query(query.prefix().strip(), limit, query.includeMock())).stream().limit(limit).toList();
    }

    /** 与成果检索共用 40001 业务错误类型，保持匿名公开接口的错误信封一致。 */
    public static final class InvalidQuery extends RuntimeException {
        private final String field;
        private final String reason;

        public InvalidQuery(String field, String reason) {
            super(reason);
            this.field = field;
            this.reason = reason;
        }

        public String field() {
            return field;
        }

        public String reason() {
            return reason;
        }
    }
}
