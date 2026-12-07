package com.asp.output.infrastructure;

import com.asp.output.application.OutputReadPort;
import com.asp.output.domain.OutputDetail;
import com.asp.output.domain.OutputSnapshot;
import com.asp.output.domain.OutputType;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 成果只读适配器：按 out_output 判别列取扩展表与署名、领域、来源。
 * 维护类字段（快照键、审核信息）不进入查询列；相关成果只返回可公开成果。
 */
public class JdbcOutputReadAdapter implements OutputReadPort {

    private static final String NO_LIMIT_ORDER = " order by coalesce(a.author_order, 2147483647), a.id";

    private final JdbcTemplate jdbc;

    public JdbcOutputReadAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<OutputSnapshot> load(long outputId) {
        Optional<OutputRow> row = jdbc.query("""
            select o.id, o.output_type, o.title, o.related_year, o.related_month, o.related_date,
                   o.date_precision, o.is_public, o.updated_at, p.citation_count
              from out_output o
              left join out_paper p on p.output_id = o.id
             where o.id = ? and o.deleted = 0 and o.merged_into is null
            """, (rs, rowNum) -> new OutputRow(
                rs.getLong("id"),
                OutputType.fromCode(rs.getString("output_type")),
                rs.getString("title"),
                rs.getString("date_precision"),
                (Integer) rs.getObject("related_year", Integer.class),
                (Integer) rs.getObject("related_month", Integer.class),
                localDate(rs.getDate("related_date")),
                rs.getBoolean("is_public"),
                rs.getTimestamp("updated_at"),
                (Integer) rs.getObject("citation_count", Integer.class)), outputId)
            .stream().findFirst();
        if (row.isEmpty()) {
            return Optional.empty();
        }
        OutputRow output = row.get();
        List<String> keywords = keywords(output.id());
        TypeResult details = typeDetails(output, keywords);

        List<OutputDetail.Source> sources = new ArrayList<>();
        int[] registered = new int[1];
        jdbc.query("""
            select r.id, r.source_url, r.collected_at, r.external_id, c.license, r.attribution,
                   c.permission_status
              from out_output_source os
              join out_source_ref r on r.id = os.source_ref_id
              join col_source c on c.id = r.source_id
             where os.output_id = ?
             order by r.collected_at
            """, (rs, rowNum) -> {
                Timestamp collected = rs.getTimestamp("collected_at");
                sources.add(new OutputDetail.Source(
                    String.valueOf(rs.getLong("id")),
                    rs.getString("source_url"),
                    collected == null ? null : collected.toInstant(),
                    rs.getString("external_id"),
                    rs.getString("license"),
                    rs.getString("attribution")));
                if ("approved".equals(rs.getString("permission_status"))) {
                    registered[0]++;
                }
                return null;
            }, output.id());

        return Optional.of(new OutputSnapshot(
            output.id(), output.type(), output.title(), relatedDate(output), output.citationCount(),
            output.publicVisible(), details.abstractText(), List.copyOf(sources), registered[0],
            details.details(), authorships(output.id()), authorCards(output.id()),
            institutions(output.id()),
            jdbc.queryForList("""
                select f.code from out_output_field fld join sch_field f on f.id = fld.field_id
                 where fld.output_id = ? order by f.code
                """, String.class, output.id()),
            keywords,
            output.updatedAt() == null ? null : output.updatedAt().toInstant()));
    }

    private record TypeResult(OutputDetail.TypeDetails details, String abstractText) {
    }

    /** 依据判别列读取对应扩展表；未知值按字段约定返回 null，不推测。 */
    private TypeResult typeDetails(OutputRow row, List<String> keywords) {
        long id = row.id();
        return switch (row.type()) {
            case PAPER -> jdbc.query("""
                select doi, venue, abstract, citation_count from out_paper where output_id = ?
                """, (rs, rowNum) -> new TypeResult(new OutputDetail.Paper("paper",
                    rs.getString("doi"), rs.getString("venue"), keywords,
                    (Integer) rs.getObject("citation_count", Integer.class)),
                    rs.getString("abstract")), id).stream().findFirst()
                .orElse(new TypeResult(new OutputDetail.Paper("paper", null, null, keywords, null), null));
            case PATENT -> jdbc.query("""
                select patent_no, applicants, application_date, grant_date, legal_status
                  from out_patent where output_id = ?
                """, (rs, rowNum) -> new TypeResult(new OutputDetail.Patent("patent",
                    rs.getString("patent_no"), inventorsOf(id),
                    parseJsonArray(rs.getString("applicants")),
                    dateOrUnknown(rs.getDate("application_date")),
                    dateOrUnknown(rs.getDate("grant_date")),
                    rs.getString("legal_status")), null), id).stream().findFirst()
                .orElse(new TypeResult(new OutputDetail.Patent("patent", null, List.of(), List.of(),
                    OutputDetail.RelatedDate.unknown(), OutputDetail.RelatedDate.unknown(), null), null));
            case PROJECT -> jdbc.query("""
                select p.project_no, p.institution_id, i.name as institution_name, p.category,
                       p.starts_on, p.ends_on, s.display_name as principal_name
                  from out_project p
                  left join sch_scholar s on s.id = p.principal_id
                  left join sch_institution i on i.id = p.institution_id
                 where p.output_id = ?
                """, (rs, rowNum) -> new TypeResult(new OutputDetail.Project("project",
                    rs.getString("project_no"), rs.getString("principal_name"),
                    rs.getObject("institution_id") == null ? null
                        : new OutputDetail.Institution(String.valueOf(rs.getLong("institution_id")),
                            rs.getString("institution_name")),
                    rs.getString("category"), dateOrUnknown(rs.getDate("starts_on")),
                    dateOrUnknown(rs.getDate("ends_on"))), null), id).stream().findFirst()
                .orElse(new TypeResult(new OutputDetail.Project("project", null, null, null, null,
                    OutputDetail.RelatedDate.unknown(), OutputDetail.RelatedDate.unknown()), null));
            case AWARD -> jdbc.query("""
                select a.award_name, a.award_level, a.institution_id, i.name as institution_name
                  from out_award a
                  left join sch_institution i on i.id = a.institution_id
                 where a.output_id = ?
                """, (rs, rowNum) -> new TypeResult(new OutputDetail.Award("award",
                    rs.getString("award_name"), rs.getString("award_level"), row.relatedYear(),
                    recipientsOf(id),
                    rs.getObject("institution_id") == null ? null
                        : new OutputDetail.Institution(String.valueOf(rs.getLong("institution_id")),
                            rs.getString("institution_name")),
                    relatedAwardOutputs(id)), null), id).stream().findFirst()
                .orElse(new TypeResult(new OutputDetail.Award("award", null, null,
                    row.relatedYear(), List.of(), null, List.of()), null));
        };
    }

    private List<String> keywords(long outputId) {
        // keywords 列为 JSON 数组且允许为 NULL；先滤掉空值再解析，避免把缺失当成空数组语义。
        return jdbc.queryForList("select keywords from out_paper where output_id = ?",
                String.class, outputId)
            .stream().filter(java.util.Objects::nonNull).findFirst()
            .map(JdbcOutputReadAdapter::parseJsonArray).orElse(List.of());
    }

    private List<String> inventorsOf(long outputId) {
        return jdbc.queryForList("""
            select s.display_name
              from out_output_author a
              join sch_scholar s on s.id = a.scholar_id
             where a.output_id = ? and a.author_role = 'inventor'
            """
            + NO_LIMIT_ORDER, String.class, outputId);
    }

    private List<String> recipientsOf(long awardId) {
        return jdbc.queryForList("select recipient_name from out_award_recipient where award_id = ? order by id",
            String.class, awardId);
    }

    private List<String> relatedAwardOutputs(long awardId) {
        return jdbc.queryForList("select cast(output_id as char) from out_award_output where award_id = ? order by output_id",
            String.class, awardId);
    }

    private List<OutputDetail.Author> authorships(long outputId) {
        Map<Long, List<String>> institutionIds = new LinkedHashMap<>();
        jdbc.query("""
            select ai.author_id, ai.institution_id
              from out_output_author_institution ai
              join out_output_author a on a.id = ai.author_id
             where a.output_id = ?
             order by ai.institution_id
            """, (rs, rowNum) -> institutionIds
            .computeIfAbsent(rs.getLong("author_id"), key -> new ArrayList<>())
            .add(String.valueOf(rs.getLong("institution_id"))), outputId);
        return jdbc.query("""
            select a.id, a.scholar_id, s.display_name, a.author_order, a.author_role
              from out_output_author a
              join sch_scholar s on s.id = a.scholar_id
             where a.output_id = ?
            """
            + NO_LIMIT_ORDER, (rs, rowNum) -> new OutputDetail.Author(
            String.valueOf(rs.getLong("scholar_id")),
            rs.getString("display_name"),
            (Integer) rs.getObject("author_order", Integer.class),
            rs.getString("author_role"),
            institutionIds.getOrDefault(rs.getLong("id"), List.of())), outputId);
    }

    /** 成果级机构清单由署名机构去重得到；不做机构名的推测补全。 */
    private List<OutputDetail.Institution> institutions(long outputId) {
        return jdbc.query("""
            select distinct i.id, i.name
              from out_output_author_institution ai
              join out_output_author a on a.id = ai.author_id
              join sch_institution i on i.id = ai.institution_id
             where a.output_id = ?
             order by i.name
            """, (rs, rowNum) -> new OutputDetail.Institution(
            String.valueOf(rs.getLong("id")), rs.getString("name")), outputId);
    }

    private List<OutputDetail.ScholarCard> authorCards(long outputId) {
        Map<Long, List<String>> names = new LinkedHashMap<>();
        jdbc.query("""
            select ai.author_id, i.name
              from out_output_author_institution ai
              join out_output_author a on a.id = ai.author_id
              join sch_institution i on i.id = ai.institution_id
             where a.output_id = ?
             order by i.name
            """, (rs, rowNum) -> names.computeIfAbsent(rs.getLong("author_id"), key -> new ArrayList<>())
            .add(rs.getString("name")), outputId);
        return jdbc.query("""
            select a.id, a.scholar_id, s.display_name,
                   exists(select 1 from clm_portal_grant g
                          where g.scholar_id = s.id and g.revoked_at is null) as claimed
              from out_output_author a
              join sch_scholar s on s.id = a.scholar_id
             where a.output_id = ?
            """
            + NO_LIMIT_ORDER, (rs, rowNum) -> new OutputDetail.ScholarCard(
            String.valueOf(rs.getLong("scholar_id")),
            rs.getString("display_name"),
            names.getOrDefault(rs.getLong("id"), List.of()),
            rs.getBoolean("claimed") ? "claimed" : "unclaimed"), outputId);
    }

    @Override
    public List<OutputDetail.Summary> related(OutputSnapshot source, int limit) {
        Set<Long> ids = new LinkedHashSet<>();
        ids.addAll(jdbc.queryForList("""
            select o.id
              from out_output o
             where o.id <> ? and o.deleted = 0 and o.merged_into is null and o.is_public = 1
               and exists (select 1 from out_output_field f
                            where f.output_id = o.id
                              and f.field_id in (select field_id from out_output_field where output_id = ?))
             order by o.related_year desc, o.id
             limit ?
            """, Long.class, source.id(), source.id(), limit));

        if (!source.keywords().isEmpty()) {
            String pattern = "%" + sanitizeLike(source.keywords().get(0).toLowerCase()) + "%";
            ids.addAll(jdbc.queryForList("""
                select o.id
                  from out_output o
                 where o.id <> ? and o.deleted = 0 and o.merged_into is null and o.is_public = 1
                   and (lower(o.title) like ?
                        or exists (select 1 from out_paper p
                                    where p.output_id = o.id and lower(cast(p.keywords as char)) like ?))
                 order by o.related_year desc, o.id
                 limit ?
                """, Long.class, source.id(), pattern, pattern, limit));
        }

        return ids.stream().limit(limit).map(this::summaryOf).flatMap(Optional::stream).toList();
    }

    private Optional<OutputDetail.Summary> summaryOf(long outputId) {
        return jdbc.query("""
            select o.id, o.output_type, o.title, o.related_year, o.related_month, o.related_date,
                   o.date_precision, p.citation_count
              from out_output o
              left join out_paper p on p.output_id = o.id
             where o.id = ? and o.deleted = 0 and o.merged_into is null and o.is_public = 1
            """, (rs, rowNum) -> new OutputDetail.Summary(
            String.valueOf(rs.getLong("id")),
            rs.getString("output_type"),
            rs.getString("title"),
            authorCards(rs.getLong("id")),
            relatedDate(new OutputRow(rs.getLong("id"),
                OutputType.fromCode(rs.getString("output_type")), rs.getString("title"),
                rs.getString("date_precision"),
                (Integer) rs.getObject("related_year", Integer.class),
                (Integer) rs.getObject("related_month", Integer.class),
                localDate(rs.getDate("related_date")), true, null,
                (Integer) rs.getObject("citation_count", Integer.class))),
            (Integer) rs.getObject("citation_count", Integer.class)), outputId)
            .stream().findFirst();
    }

    private static OutputDetail.RelatedDate relatedDate(OutputRow row) {
        String precision = row.datePrecision();
        if (precision == null || "unknown".equals(precision) || row.relatedYear() == null) {
            return OutputDetail.RelatedDate.unknown();
        }
        String year = String.valueOf(row.relatedYear());
        return switch (precision) {
            case "year" -> new OutputDetail.RelatedDate(year, "year");
            case "month" -> new OutputDetail.RelatedDate(
                year + "-" + String.format("%02d", row.relatedMonth()), "month");
            case "day" -> new OutputDetail.RelatedDate(row.relatedDate().toString(), "day");
            default -> OutputDetail.RelatedDate.unknown();
        };
    }

    private static LocalDate localDate(Date date) {
        return date == null ? null : date.toLocalDate();
    }

    private static OutputDetail.RelatedDate dateOrUnknown(Date date) {
        return date == null ? OutputDetail.RelatedDate.unknown()
            : new OutputDetail.RelatedDate(date.toLocalDate().toString(), "day");
    }

    private static String sanitizeLike(String raw) {
        return raw.replace("%", "").replace("_", "").replace("\\", "");
    }

    /** 关键词列是 JSON 数组；无法解析时返回空列表，不臆造关键词。 */
    private static List<String> parseJsonArray(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        String body = raw.trim();
        if (!body.startsWith("[") || !body.endsWith("]")) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        for (String part : body.substring(1, body.length() - 1).split(",")) {
            String value = part.trim();
            if (value.startsWith("\"") && value.endsWith("\"") && value.length() >= 2) {
                values.add(value.substring(1, value.length() - 1));
            }
        }
        return List.copyOf(values);
    }

    /** 公共列投影，避免在多处重复拼装。 */
    private record OutputRow(long id, OutputType type, String title, String datePrecision,
                             Integer relatedYear, Integer relatedMonth, LocalDate relatedDate,
                             boolean publicVisible, Timestamp updatedAt, Integer citationCount) {
    }
}
