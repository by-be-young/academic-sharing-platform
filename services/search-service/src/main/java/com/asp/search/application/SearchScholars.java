package com.asp.search.application;

import com.asp.search.domain.OutputSearch.Author;
import com.asp.search.domain.OutputSearch.InvalidQuery;
import org.springframework.stereotype.Service;

import java.util.List;

/** 公开学者目录只支持页码，不复用成果游标和排序规则。 */
@Service
public class SearchScholars {
    public record Query(String name, List<String> institutions, List<String> fields, String sort,
                        List<String> facets, int page, int size, boolean includeMock, String claimState) {
        public Query(String name, List<String> institutions, List<String> fields, String sort,
                     List<String> facets, int page, int size) {
            this(name, institutions, fields, sort, facets, page, size, true, null);
        }

        public Query(String name, List<String> institutions, List<String> fields, String sort,
                     List<String> facets, int page, int size, boolean includeMock) {
            this(name, institutions, fields, sort, facets, page, size, includeMock, null);
        }
    }
    public record Bucket(String key, long count) {}
    public record Facet(String name, List<Bucket> buckets) {}
    public record Page(List<Author> items, long total, int page, int size, String nextCursor, List<Facet> facets) {}

    public interface Index {
        Page search(Query query);
    }

    private final Index index;

    SearchScholars(Index index) {
        this.index = index;
    }

    /** 先截断每页大小，再校验实际查询窗口。 */
    public Page execute(Query query) {
        if (query.name().isBlank()) throw new InvalidQuery("q", "required");
        if (!List.of("name", "relevance").contains(query.sort())) throw new InvalidQuery("sort", "invalid_sort");
        if (query.size() < 1) throw new InvalidQuery("size", "positive_integer_required");
        if (query.claimState() != null && !List.of("claimed", "unclaimed").contains(query.claimState())) {
            throw new InvalidQuery("claimState", "invalid_claim_state");
        }
        int size = Math.min(query.size(), 100);
        if (query.page() < 1 || (long) query.page() * size > 10000) throw new InvalidQuery("page", "invalid_page");
        return index.search(new Query(query.name().strip(), query.institutions(), query.fields(),
                query.sort(), query.facets(), query.page(), size, query.includeMock(), query.claimState()));
    }
}
