package com.asp.search.domain;

import java.util.List;
import java.util.Map;

/** 成果检索的查询与结果模型。 */
public final class OutputSearch {
    private OutputSearch() {}

    public enum Sort { relevance, citations, recency }

    /** 关键词检索范围：all 为跨字段默认检索，其余限定单一目标。 */
    public enum SearchIn { all, title, author, keyword, institution }

    public enum Facet { type, field, institutionId, year }

    public record Criteria(String q, List<String> types, List<String> fields, List<String> institutions,
                           Integer yearFrom, Integer yearTo, Sort sort, SearchIn searchIn, boolean includeMock) {
        public Criteria(String q, List<String> types, List<String> fields, List<String> institutions,
                        Integer yearFrom, Integer yearTo, Sort sort, SearchIn searchIn) {
            this(q, types, fields, institutions, yearFrom, yearTo, sort, searchIn, true);
        }

        public Criteria(String q, List<String> types, List<String> fields, List<String> institutions,
                        Integer yearFrom, Integer yearTo, Sort sort) {
            this(q, types, fields, institutions, yearFrom, yearTo, sort, SearchIn.all, true);
        }
    }

    public record Request(Criteria criteria, List<Facet> facets, Integer page, int size, String cursor) {}

    public record Result(List<Item> items, long total, Integer page, int size, String nextCursor,
                         Sort effectiveSort, Map<Facet, List<Bucket>> facets) {}

    public record Item(String id, String type, String title, List<Author> authors, RelatedDate relatedDate,
                       Integer citationCount, int sourceCount, String sourceCompleteness) {}

    public record Author(String id, String name, List<String> institutionNames, String claimState) {}

    public record RelatedDate(String value, String precision) {}

    public record Bucket(String value, long count) {}

    public static final class InvalidQuery extends RuntimeException {
        private final String field;
        private final String reason;

        public InvalidQuery(String field, String reason) {
            super("Invalid search parameter: " + field);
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
