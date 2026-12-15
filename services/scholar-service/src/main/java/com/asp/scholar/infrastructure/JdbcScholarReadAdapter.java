package com.asp.scholar.infrastructure;

import com.asp.scholar.application.Dated;
import com.asp.scholar.application.ScholarReadPort;
import com.asp.scholar.domain.OutputCounts;
import com.asp.scholar.domain.ScholarProfile;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 门户只读适配器：只查本域表与前缀表，不改数据。
 * 标识按库内 BIGINT 解析，非数字标识按“不存在”处理，不向调用方暴露解析细节。
 */
public class JdbcScholarReadAdapter implements ScholarReadPort {

    private final JdbcTemplate jdbc;

    public JdbcScholarReadAdapter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static Optional<Long> parseId(String id) {
        try {
            return Optional.of(Long.parseLong(id));
        } catch (NumberFormatException notNumeric) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<ScholarProfile> profile(String scholarId) {
        return parseId(scholarId).flatMap(id -> {
            List<ScholarProfile> rows = jdbc.query("""
                select s.display_name, s.orcid,
                       exists(select 1 from clm_portal_grant g
                              where g.scholar_id = s.id and g.revoked_at is null) as claimed
                  from sch_scholar s
                 where s.id = ?
                """, (rs, row) -> new ScholarProfile(
                    scholarId,
                    rs.getString("display_name"),
                    institutions(id),
                    rs.getBoolean("claimed") ? ScholarProfile.CLAIMED : ScholarProfile.UNCLAIMED,
                    rs.getString("orcid")), id);
            return rows.stream().findFirst();
        });
    }

    private List<String> institutions(long scholarId) {
        return jdbc.queryForList("""
            select i.name
              from sch_scholar_institution si
              join sch_institution i on i.id = si.institution_id
             where si.scholar_id = ?
             order by i.name
            """, String.class, scholarId);
    }

    @Override
    public Dated<List<String>> researchFields(String scholarId) {
        Optional<Long> id = parseId(scholarId);
        if (id.isEmpty()) {
            return new Dated<>(List.of(), null);
        }
        List<String> codes = jdbc.queryForList("""
            select f.code
              from sch_scholar_field sf
              join sch_field f on f.id = sf.field_id
             where sf.scholar_id = ?
             order by f.code
            """, String.class, id.get());
        // 领域关联表没有更新时间列，dataAsOf 由用例按读取时刻兜底。
        return new Dated<>(codes, null);
    }

    @Override
    public Dated<OutputCounts> outputCounts(String scholarId) {
        Optional<Long> id = parseId(scholarId);
        if (id.isEmpty()) {
            return new Dated<>(OutputCounts.empty(), null);
        }
        int[] counters = new int[4];
        Instant[] newest = new Instant[1];
        jdbc.query("""
            select o.output_type, count(*) as total, max(o.updated_at) as asof
              from out_output o
              join out_output_author a on a.output_id = o.id
             where a.scholar_id = ?
               and o.deleted = 0
               and o.merged_into is null
               and o.is_public = 1
             group by o.output_type
            """, rs -> {
                int total = rs.getInt("total");
                switch (rs.getString("output_type")) {
                    case "paper" -> counters[0] = total;
                    case "patent" -> counters[1] = total;
                    case "project" -> counters[2] = total;
                    case "award" -> counters[3] = total;
                    default -> { }
                }
                Timestamp asOf = rs.getTimestamp("asof");
                if (asOf != null) {
                    Instant instant = asOf.toInstant();
                    if (newest[0] == null || instant.isAfter(newest[0])) {
                        newest[0] = instant;
                    }
                }
            }, id.get());
        return new Dated<>(new OutputCounts(counters[0], counters[1], counters[2], counters[3]), newest[0]);
    }
}
