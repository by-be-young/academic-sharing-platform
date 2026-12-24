package com.asp.output.domain;

import java.util.List;
import java.util.Map;

/** 成果事实和读接口返回结构。来源、署名与作品类型使用各自的数据语义。 */
public final class OutputRead {
    private OutputRead() {}

    public record RelatedDate(String value, String precision) {
        public static RelatedDate day(String value) {
            return new RelatedDate(value, value == null ? "unknown" : "day");
        }
    }
    public record Head(String id, String type, String title, RelatedDate relatedDate, String year, String version,
                       boolean published) {}
    public record Signature(String scholarId, Long order, String role, List<String> institutionIds) {}
    public record SourceFact(String sourceId, String url, String collectedAt, String externalId, String attribution) {}
    public record Core(Head head, List<Signature> signatures, Long citations) {}
    public record Details(Core core, Map<String, Object> extension, List<String> fieldIds,
                          List<SourceFact> sources, List<String> recipients, List<Core> linked) {}

    public record Person(String name, String claimState) {}
    public record References(Map<String, Person> scholars, Map<String, String> institutions,
                             Map<String, String> fields, Map<String, String> sourceLicenses,
                             Map<String, Boolean> approvedSources) {
        public References(Map<String, Person> scholars, Map<String, String> institutions,
                          Map<String, String> fields, Map<String, String> sourceLicenses) {
            this(scholars, institutions, fields, sourceLicenses, Map.of());
        }
        public References {
            approvedSources = approvedSources == null ? Map.of() : Map.copyOf(approvedSources);
        }
    }
    public record Author(String id, String name, List<String> institutionNames, String claimState) {}
    public record Summary(String id, String type, String title, List<Author> authors,
                          RelatedDate relatedDate, Long citationCount) {}
    public record Authorship(String scholarId, String name, Long authorOrder, String role,
                             List<String> institutionIds) {}
    public record Institution(String id, String name) {}
    public record Source(String sourceId, String url, String collectedAt, String externalId,
                         String license, String attribution) {}
    public record Detail(Summary summary, String abstractText, List<Source> sources, Object typeDetails,
                         List<Authorship> authorships, List<Institution> institutions, List<String> fields,
                         List<String> keywords, List<Summary> relatedOutputs) {}
    public record VersionedDetail(Detail detail, String version) {}
    /** 冻结契约以空 items 表示 no_related，避免增加未定义响应字段。 */
    public record Related(List<Summary> items, String basis) {}
    public record RelatedCandidate(Head head, List<String> keywords, List<String> fields) {
        public RelatedCandidate {
            keywords = keywords == null ? List.of() : List.copyOf(keywords);
            fields = fields == null ? List.of() : List.copyOf(fields);
        }
    }
    public record SupplementFacts(String abstractText, List<SourceFact> sources) {
        public SupplementFacts {
            sources = sources == null ? List.of() : List.copyOf(sources);
        }
    }
    public record Completeness(int sourceCount, long registeredSourceCount, List<String> missingFields,
                               String ruleVersion) {}
    public record Supplement(List<String> questions, List<String> contributions, List<Link> links, boolean generated) {}
    public record Link(String kind, String url) {}

    public static final class Missing extends RuntimeException {}
    public static final class Forbidden extends RuntimeException {}
    public static final class Unavailable extends RuntimeException {
        public Unavailable(String message) { super(message); }
        public Unavailable(String message, Throwable cause) { super(message, cause); }
    }
}
