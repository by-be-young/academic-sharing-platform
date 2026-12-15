package com.asp.output.domain;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;

/**
 * 四类成果详情读模型，字段与 output.openapi.yaml 的 OutputDetail 一致。
 * 缺失字段一律返回 null 或未知精度，不编造值；相关成果最多 10 条且来源可解释。
 */
public record OutputDetail(
    Summary summary,
    @JsonProperty("abstract") String abstractText,
    List<Source> sources,
    TypeDetails typeDetails,
    List<Author> authorships,
    List<Institution> institutions,
    List<String> fields,
    List<String> keywords,
    List<Summary> relatedOutputs
) {

    /** 成果摘要；citationCount 未知为 null，日期未知用 precision=unknown。 */
    public record Summary(
        String id,
        String type,
        String title,
        List<ScholarCard> authors,
        RelatedDate relatedDate,
        Integer citationCount
    ) {
    }

    /** 契约 ScholarCard：作者卡只含公开身份字段。 */
    public record ScholarCard(String id, String name, List<String> institutionNames, String claimState) {
    }

    /** 契约 RelatedDate：保留来源精度，未知必须是 value=null、precision=unknown。 */
    public record RelatedDate(String value, String precision) {
        public static final String UNKNOWN = "unknown";

        public static RelatedDate unknown() {
            return new RelatedDate(null, UNKNOWN);
        }
    }

    public record Author(String scholarId, String name, Integer authorOrder, String role,
                         List<String> institutionIds) {
    }

    public record Institution(String id, String name) {
    }

    /** 公开来源引用；维护类字段（快照键等）不进入读模型。 */
    public record Source(String sourceId, String url, Instant collectedAt, String externalId,
                         String license, String attribution) {
    }

    /** 类型专属字段：判别字段 type 与 summary.type 必须一致。 */
    public sealed interface TypeDetails permits Paper, Patent, Project, Award {
        String type();
    }

    /** 论文：doi、venue 缺失为 null；keywords 为空数组时不代表没有关键词。 */
    public record Paper(String type, String doi, String venue, List<String> keywords,
                        Integer citationCount) implements TypeDetails {
    }

    /** 专利：专属 DATE 字段只接受 day 精度，缺失为 unknown。 */
    public record Patent(String type, String patentNumber, List<String> inventors,
                         List<String> applicants, RelatedDate applicationDate, RelatedDate grantDate,
                         String legalStatus) implements TypeDetails {
    }

    /** 科研项目：负责人与依托机构缺失为 null，不虚构。 */
    public record Project(String type, String projectNumber, String principal,
                          Institution institution, String category, RelatedDate startDate,
                          RelatedDate endDate) implements TypeDetails {
    }

    /** 获奖：年份取成果公共日期；recipients 按来源记载顺序。 */
    public record Award(String type, String awardName, String level, Integer awardYear,
                        List<String> recipients, Institution institution,
                        List<String> relatedOutputIds) implements TypeDetails {
    }
}
