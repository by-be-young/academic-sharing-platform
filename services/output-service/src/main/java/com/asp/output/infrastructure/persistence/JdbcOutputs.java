package com.asp.output.infrastructure.persistence;

import static com.asp.output.domain.OutputRead.*;

import com.asp.output.application.ReadOutputs.Store;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 成果服务仅查询自身 out_* 事实，机构、领域和来源许可的名称由发布投影提供。 */
@Repository
class JdbcOutputs implements Store {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    // 相关成果候选必须有界：按同一领域取限量候选，字段缺失时再按关键词限量匹配，避免全量加载公开成果。
    private static final int CANDIDATES_PER_FIELD = 200;
    private static final int CANDIDATE_TOTAL = 600;
    private static final int KEYWORD_FALLBACK_LIMIT = 200;
    // 引用列名可避免 Connector/J 将 merged_into 的后缀误判为 SELECT INTO。
    private static final String HEAD = """
            SELECT o.id, o.output_type, o.title, o.related_year, o.related_month, o.related_date,
                   o.date_precision, o.version, o.is_public, p.citation_count
              FROM out_output o LEFT JOIN out_paper p ON p.output_id=o.id
             WHERE o.deleted=0 AND o.`merged_into` IS NULL
            """;
    private final String url;
    private final Properties properties = new Properties();
    private final ObjectMapper json;

    JdbcOutputs(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                @Value("${asp.mysql.password}") String password, ObjectMapper json) {
        this.url = url;
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "2000");
        properties.setProperty("socketTimeout", "3000");
        this.json = json;
    }

    @Override
    public Details detail(String id) {
        return read(db -> {
            var head = requirePublic(db, id);
            var facts = cores(db, List.of(head)).getFirst();
            var ownKey = key(id);
            var fields = query(db, """
                    SELECT field_id FROM out_output_field WHERE output_id=? ORDER BY is_primary DESC,field_id
                    """, List.of(ownKey), row -> row.getString(1));
            var extension = extension(db, head);
            var sources = sources(db, id);
            var recipients = head.head().type().equals("award") ? query(db, """
                    SELECT recipient_name FROM out_award_recipient WHERE award_id=? ORDER BY COALESCE(recipient_order,2147483647),id
                    """, List.of(ownKey), row -> row.getString(1)) : List.<String>of();
            var linked = query(db, HEAD + """
                     AND o.is_public=TRUE
                     AND EXISTS (SELECT 1 FROM out_award_output a
                         WHERE (a.award_id=? AND a.output_id=o.id) OR (a.output_id=? AND a.award_id=o.id))
                     ORDER BY o.id
                    """, List.of(ownKey, ownKey), JdbcOutputs::head);
            return new Details(facts, extension, fields, sources, recipients, cores(db, linked));
        });
    }

    @Override
    public List<Core> related(String id) {
        return read(db -> {
            var head = requirePublic(db, id);
            var entries = query(db, "SELECT keywords FROM out_paper WHERE output_id=?",
                    List.of(key(id)), row -> row.getString(1));
            String keywords = entries.isEmpty() || entries.getFirst() == null ? "[]" : entries.getFirst();
            // 公开标题与关键词组合参与相关度，关键词交集与标题精确匹配优先。
            var match = """
                     AND o.is_public=TRUE AND o.id<>?
                     AND (LOWER(TRIM(o.title))=LOWER(TRIM(?))
                          OR JSON_OVERLAPS(COALESCE(p.keywords, JSON_ARRAY()),CAST(? AS JSON))
                          OR EXISTS (SELECT 1 FROM out_output_field f WHERE f.output_id=o.id
                                     AND f.field_id IN (SELECT field_id FROM out_output_field WHERE output_id=?)))
                     ORDER BY LOWER(TRIM(o.title))=LOWER(TRIM(?)) DESC, o.id
                     LIMIT 50
                    """;
            String title = head.head().title();
            var heads = query(db, HEAD + match, List.of(key(id), title, keywords, key(id), title), JdbcOutputs::head);
            return cores(db, heads);
        });
    }

    @Override
    public List<RelatedCandidate> relatedCandidates(String id) {
        return read(db -> {
            requirePublic(db, id);
            var ownKey = key(id);
            Map<String, Core> heads = new LinkedHashMap<>();
            var fieldIds = query(db, """
                    SELECT field_id FROM out_output_field WHERE output_id=? ORDER BY is_primary DESC,field_id
                    """, List.of(ownKey), row -> row.getBigDecimal(1));
            for (var fieldId : fieldIds) {
                int remaining = CANDIDATE_TOTAL - heads.size();
                if (remaining <= 0) {
                    break;
                }
                int limit = Math.min(CANDIDATES_PER_FIELD, remaining);
                var fieldIdsInOutput = query(db,
                        "SELECT f.output_id FROM out_output_field f WHERE f.field_id=? LIMIT " + limit,
                        List.of(fieldId), row -> row.getBigDecimal(1));
                if (fieldIdsInOutput.isEmpty()) {
                    continue;
                }
                var marks = String.join(",", Collections.nCopies(fieldIdsInOutput.size(), "?"));
                var parameters = new ArrayList<Object>();
                parameters.add(ownKey);
                parameters.addAll(fieldIdsInOutput);
                var found = query(db, HEAD + " AND o.is_public=TRUE AND o.id<>? AND o.id IN (" + marks
                                + ") ORDER BY o.id", parameters, JdbcOutputs::head);
                found.forEach(core -> heads.putIfAbsent(core.head().id(), core));
            }
            if (heads.isEmpty()) {
                var keywordRows = query(db, "SELECT keywords FROM out_paper WHERE output_id=?",
                        List.of(ownKey), row -> row.getString(1));
                String sourceKeywords = keywordRows.isEmpty() || keywordRows.getFirst() == null
                        || keywordRows.getFirst().isBlank() ? "[]" : keywordRows.getFirst();
                if (sourceKeywords.startsWith("[")) {
                    // 仅在无领域候选时按关键词交集回退，结果同样限量。
                    var found = query(db, HEAD + """
                             AND o.is_public=TRUE AND o.id<>?
                             AND o.id IN (SELECT bounded.output_id FROM (
                                 SELECT p2.output_id FROM out_paper p2
                                  WHERE JSON_OVERLAPS(COALESCE(p2.keywords, JSON_ARRAY()), CAST(? AS JSON))
                                  LIMIT %d) bounded)
                             ORDER BY o.id LIMIT %d
                            """.formatted(KEYWORD_FALLBACK_LIMIT, KEYWORD_FALLBACK_LIMIT),
                            List.of(ownKey, sourceKeywords), JdbcOutputs::head);
                    found.forEach(core -> heads.putIfAbsent(core.head().id(), core));
                }
            }
            if (heads.isEmpty()) {
                return List.of();
            }
            Map<String, List<String>> keywords = new LinkedHashMap<>();
            var paperIds = heads.values().stream().filter(core -> "paper".equals(core.head().type()))
                    .map(core -> key(core.head().id())).toList();
            if (!paperIds.isEmpty()) {
                var marks = String.join(",", Collections.nCopies(paperIds.size(), "?"));
                query(db, "SELECT output_id,keywords FROM out_paper WHERE output_id IN (" + marks + ")",
                        paperIds, row -> {
                            keywords.put(row.getString("output_id"), readStrings(row.getString("keywords")));
                            return null;
                        });
            }
            Map<String, List<String>> fields = new LinkedHashMap<>();
            var candidateKeys = heads.values().stream().map(core -> key(core.head().id())).toList();
            var marks = String.join(",", Collections.nCopies(candidateKeys.size(), "?"));
            query(db, "SELECT output_id,field_id FROM out_output_field WHERE output_id IN (" + marks
                            + ") ORDER BY output_id,field_id", candidateKeys,
                    row -> {
                        fields.computeIfAbsent(row.getString("output_id"), ignored -> new ArrayList<>())
                                .add(row.getString("field_id"));
                        return null;
                    });
            return heads.values().stream().map(core -> new RelatedCandidate(core.head(),
                    keywords.getOrDefault(core.head().id(), List.of()), fields.getOrDefault(core.head().id(), List.of())))
                    .toList();
        });
    }

    @Override
    public List<Core> relatedByIds(String id, List<String> candidateIds) {
        return read(db -> {
            requirePublic(db, id);
            if (candidateIds.isEmpty()) {
                return List.of();
            }
            var ids = candidateIds.stream().map(JdbcOutputs::key).filter(java.util.Objects::nonNull).toList();
            if (ids.isEmpty()) {
                return List.of();
            }
            var marks = String.join(",", Collections.nCopies(ids.size(), "?"));
            var selected = query(db, HEAD + " AND o.is_public=TRUE AND o.id IN (" + marks + ") ORDER BY o.id",
                    ids, JdbcOutputs::head);
            var byId = new LinkedHashMap<String, Core>();
            cores(db, selected).forEach(core -> byId.put(core.head().id(), core));
            return candidateIds.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        });
    }

    @Override
    public List<SourceFact> sources(String id) {
        return read(db -> {
            requirePublic(db, id);
            return sources(db, id);
        });
    }

    @Override
    public SupplementFacts supplementFacts(String id) {
        return read(db -> {
            var head = requirePublic(db, id);
            var extension = extension(db, head);
            String abstractText = extension.get("abstract") instanceof String text ? text : null;
            return new SupplementFacts(abstractText, sources(db, id));
        });
    }

    /** 在同一个数据库读事务中核对可见性与读取详情，来源和署名不会跨事实版本拼接。 */
    private <T> T read(SqlRead<T> task) {
        try (Connection db = DriverManager.getConnection(url, properties)) {
            db.setReadOnly(true);
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setAutoCommit(false);
            T result = task.read(db);
            db.commit();
            return result;
        } catch (SQLException failure) {
            throw new Unavailable("成果事实读取失败", failure);
        }
    }

    private static Core requirePublic(Connection db, String id) throws SQLException {
        BigDecimal target = key(id);
        if (target == null) {
            throw new Missing();
        }
        var rows = query(db, HEAD + " AND o.id=?", List.of(target), JdbcOutputs::head);
        if (rows.isEmpty()) {
            throw new Missing();
        }
        var result = rows.getFirst();
        if (!result.head().published()) {
            throw new Forbidden();
        }
        return result;
    }

    private static Core head(ResultSet row) throws SQLException {
        String precision = row.getString("date_precision");
        var rawYear = row.getObject("related_year", Integer.class);
        String year = rawYear == null ? null : String.format(Locale.ROOT, "%04d", rawYear);
        String day = switch (precision) {
            case "day" -> row.getString("related_date");
            case "month" -> String.format(Locale.ROOT, "%s-%02d", year, row.getInt("related_month"));
            case "year" -> year;
            default -> null;
        };
        var head = new Head(row.getString("id"), row.getString("output_type"), row.getString("title"),
                new RelatedDate(day, precision), year, row.getString("version"), row.getBoolean("is_public"));
        return new Core(head, List.of(), row.getObject("citation_count", Long.class));
    }

    private static List<Core> cores(Connection db, List<Core> heads) throws SQLException {
        if (heads.isEmpty()) {
            return List.of();
        }
        var ids = heads.stream().map(core -> key(core.head().id())).toList();
        var marks = String.join(",", Collections.nCopies(ids.size(), "?"));
        var rows = query(db, """
                SELECT a.output_id, a.id, a.scholar_id, a.author_order, a.author_role, ai.institution_id
                  FROM out_output_author a
                  LEFT JOIN out_output_author_institution ai ON ai.author_id=a.id
                 WHERE a.output_id IN (%s)
                 ORDER BY a.output_id, a.author_order IS NULL, a.author_order, a.id, ai.institution_id
                """.formatted(marks), ids, row -> new Signed(row.getString("output_id"), row.getString("id"),
                row.getString("scholar_id"), row.getObject("author_order", Long.class), row.getString("author_role"),
                row.getString("institution_id")));
        Map<String, Map<String, Signature>> byOutput = new LinkedHashMap<>();
        for (var row : rows) {
            var bySignature = byOutput.computeIfAbsent(row.outputId(), unused -> new LinkedHashMap<>());
            var signature = bySignature.computeIfAbsent(row.id(), unused ->
                    new Signature(row.scholarId(), row.order(), row.role(), new ArrayList<>()));
            if (row.institutionId() != null) {
                signature.institutionIds().add(row.institutionId());
            }
        }
        return heads.stream().map(core -> new Core(core.head(),
                List.copyOf(byOutput.getOrDefault(core.head().id(), Map.of()).values()), core.citations())).toList();
    }

    private Map<String, Object> extension(Connection db, Core core) throws SQLException {
        String sql = switch (core.head().type()) {
            case "paper" -> "SELECT doi, venue, abstract, keywords FROM out_paper WHERE output_id=?";
            case "patent" -> """
                    SELECT patent_no AS number, applicants, inventor_names AS inventors, application_date AS `startDate`,
                           grant_date AS `endDate`, grant_date_value AS `grantValue`, grant_date_precision AS `grantPrecision`,
                           legal_status AS `legalStatus` FROM out_patent WHERE output_id=?
                    """;
            case "project" -> """
                    SELECT project_no AS number, principal_id AS `principalId`, principal_name AS `principalName`, institution_id AS `institutionId`,
                           category, starts_on AS `startDate`, ends_on AS `endDate` FROM out_project WHERE output_id=?
                    """;
            case "award" -> """
                    SELECT award_name AS name, award_level AS level, institution_id AS `institutionId`,
                           award_year AS `awardYear`, award_year_set AS `awardYearSet`
                      FROM out_award WHERE output_id=?
                    """;
            default -> throw new Unavailable("成果类型无效");
        };
        var rows = query(db, sql, List.of(key(core.head().id())), row -> {
            var result = new LinkedHashMap<String, Object>();
            var columns = row.getMetaData();
            for (int pos = 1; pos <= columns.getColumnCount(); pos++) {
                String field = extensionField(columns.getColumnLabel(pos));
                String value = row.getString(pos);
                boolean array = field.equals("applicants") || field.equals("keywords") || field.equals("inventors");
                result.put(field, array && value != null ? readStrings(value) : value);
            }
            return result;
        });
        if (rows.isEmpty()) {
            throw new Unavailable("成果类型扩展缺失");
        }
        var extension = rows.getFirst();
        if (!core.head().type().equals("paper")) {
            try (var statement = db.prepareStatement("SELECT abstract_text,keywords FROM out_output WHERE id=?")) {
                statement.setBigDecimal(1, key(core.head().id()));
                try (var row = statement.executeQuery()) {
                    row.next();
                    extension.put("abstract", row.getString(1));
                    extension.put("keywords", readStrings(row.getString(2)));
                }
            }
        }
        return extension;
    }

    /** Makes JDBC column labels deterministic across MySQL and other compatible drivers. */
    private static String extensionField(String label) {
        return switch (label.toLowerCase(Locale.ROOT)) {
            case "startdate" -> "startDate";
            case "enddate" -> "endDate";
            case "grantvalue" -> "grantValue";
            case "grantprecision" -> "grantPrecision";
            case "legalstatus" -> "legalStatus";
            case "principalid" -> "principalId";
            case "principalname" -> "principalName";
            case "institutionid" -> "institutionId";
            case "awardyear" -> "awardYear";
            case "awardyearset" -> "awardYearSet";
            default -> label.toLowerCase(Locale.ROOT);
        };
    }

    private List<String> readStrings(String value) {
        try {
            if (value == null) {
                return List.of();
            }
            var decoded = json.readValue(value, new TypeReference<List<String>>() {});
            return decoded == null ? List.of() : decoded;
        } catch (JsonProcessingException invalid) {
            throw new Unavailable("成果扩展 JSON 无法读取", invalid);
        }
    }

    private static List<SourceFact> sources(Connection db, String id) throws SQLException {
        return query(db, """
                SELECT r.source_id, r.source_url, r.collected_at, r.external_id, r.attribution
                  FROM out_output_source os JOIN out_source_ref r ON r.id=os.source_ref_id
                 WHERE os.output_id=? ORDER BY r.collected_at DESC,r.id
                """, List.of(key(id)), row -> new SourceFact(row.getString("source_id"), row.getString("source_url"),
                row.getObject("collected_at", LocalDateTime.class).toInstant(ZoneOffset.UTC).toString(),
                row.getString("external_id"), row.getString("attribution")));
    }

    private static BigDecimal key(String id) {
        return id.matches("[1-9][0-9]{0,19}") && new BigInteger(id).compareTo(MAX_ID) <= 0 ? new BigDecimal(id) : null;
    }

    private static <T> List<T> query(Connection db, String sql, List<?> parameters, RowMapper<T> mapper)
            throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            for (int pos = 0; pos < parameters.size(); pos++) {
                statement.setObject(pos + 1, parameters.get(pos));
            }
            try (var result = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (result.next()) {
                    rows.add(mapper.map(result));
                }
                return rows;
            }
        }
    }

    @FunctionalInterface
    private interface SqlRead<T> { T read(Connection db) throws SQLException; }

    @FunctionalInterface
    private interface RowMapper<T> { T map(ResultSet row) throws SQLException; }

    private record Signed(String outputId, String id, String scholarId, Long order, String role, String institutionId) {}
}
