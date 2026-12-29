package com.asp.scholar.infrastructure.persistence;

import com.asp.commons.web.ApiException;
import com.asp.scholar.application.ScholarWriteStore;
import com.asp.scholar.application.ClaimPorts.Replay;
import com.asp.scholar.infrastructure.PrivateCipher;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ScholarWrite.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 门户维护写事务：先锁档案/成果并核验有效授权，再写入事实与审计。 */
@Repository
class JdbcScholarWrites implements ScholarWriteStore {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private static final SecureRandom IDS = new SecureRandom();

    private final HikariDataSource pool = new HikariDataSource();
    private final ObjectMapper json;
    private final PrivateCipher cipher;

    JdbcScholarWrites(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                      @Value("${asp.mysql.password}") String password, ObjectMapper json,
                      @Value("${asp.claim.private-key}") String key) {
        this.json = json;
        this.cipher = new PrivateCipher(key);
        pool.setJdbcUrl(url);
        pool.setUsername(user);
        pool.setPassword(password);
        pool.addDataSourceProperty("connectTimeout", "2000");
        pool.addDataSourceProperty("socketTimeout", "5000");
        pool.setMaximumPoolSize(12);
        pool.setMinimumIdle(0);
        pool.setConnectionTimeout(5000);
        pool.setInitializationFailTimeout(-1);
        pool.setTransactionIsolation("TRANSACTION_READ_COMMITTED");
        pool.setAutoCommit(false);
    }

    @PreDestroy
    void close() {
        pool.close();
    }

    @Override
    public Receipt updatePortal(String scholarId, String accountId, PortalCommand command, String key, String trace) {
        return write(scholarId, accountId, key, "updateScholarPortal:" + scholarId, command, trace, (c, profile) -> {
            requireVersion(profile.version(), command.version());
            var before = portalSnapshot(c, scholarId);
            StringBuilder sql = new StringBuilder("UPDATE sch_scholar SET updated_at=?");
            List<Object> values = new ArrayList<>();
            values.add(nextTimestamp(profile.version()));
            if (command.namePresent()) {
                sql.append(", display_name=?, name_norm=?");
                values.add(command.name().trim());
                values.add(normalize(command.name()));
            }
            if (command.orcidPresent()) {
                sql.append(", orcid=?");
                values.add(command.orcid());
            }
            sql.append(" WHERE id=?");
            values.add(new BigDecimal(scholarId));
            update(c, sql.toString(), values.toArray());
            if (command.fieldsPresent()) {
                replaceFields(c, scholarId, command.researchFields());
            }
            var after = portalSnapshot(c, scholarId);
            audit(c, trace, accountId, "scholar.portal.update", "scholar", scholarId,
                    before, after);
            return new Receipt(scholarId, lockVersion(c, scholarId));
        });
    }

    @Override
    public Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String key, String trace) {
        return write(scholarId, accountId, key, "setPortalVisibility:" + scholarId, command, trace, (c, profile) -> {
            requireVersion(profile.version(), command.version());
            update(c, "UPDATE sch_scholar SET portal_visibility=?, updated_at=? WHERE id=?",
                    write(Map.of("portalInformation", command.portalInformation(), "claimEvidence", command.claimEvidence())),
                    nextTimestamp(profile.version()), new BigDecimal(scholarId));
            audit(c, trace, accountId, "scholar.visibility.update", "scholar", scholarId,
                    Map.of("portalInformation", profile.restricted() ? "restricted" : "public", "claimEvidence", "authorized_only"),
                    Map.of("portalInformation", command.portalInformation(),
                            "claimEvidence", command.claimEvidence()));
            return new Receipt(scholarId, lockVersion(c, scholarId));
        });
    }

    @Override
    public Receipt createOutput(String scholarId, String accountId, OutputCreate command, String key, String trace) {
        return write(scholarId, accountId, key, "createOutput:" + scholarId, command, trace, (c, profile) -> {
            BigDecimal outputId = BigDecimal.valueOf(id());
            var date = dateParts(command.relatedDate());
            insertOutput(c, outputId, command, date);
            insertAuthor(c, outputId, scholarId);
            applyType(c, outputId, command.type(), command.typeDetails(), command.abstractText(),
                    command.keywords(), scholarId, false);
            linkSources(c, outputId, command.sourceReferences());
            audit(c, trace, accountId, "output.create", "output", outputId.toPlainString(),
                    null, outputSnapshot(c, outputId.toPlainString(), scholarId));
            return new Receipt(outputId.toPlainString(), 1);
        });
    }

    @Override
    public Receipt updateOutput(String scholarId, String outputId, String accountId, OutputUpdate command,
                                String key, String trace) {
        return write(scholarId, accountId, key, "updateOutput:" + scholarId + ":" + outputId, command, trace, (c, profile) -> {
            var output = lockOutput(c, outputId);
            requireOwner(c, outputId, scholarId);
            requireVersion(output.version(), command.version());
            var before = outputSnapshot(c, outputId, scholarId);
            String title = command.title() == null ? output.title() : command.title().trim();
            var date = command.relatedDate() == null ? output.date() : dateParts(command.relatedDate());
            update(c, """
                    UPDATE out_output SET title=?, title_norm=?, related_year=?, related_month=?, related_date=?,
                           date_precision=?, content_hash=?, version=version+1, updated_at=?
                     WHERE id=?
                    """, title, normalize(title), date.year(), date.month(), date.date(), date.precision(),
                    contentHash(output.type(), title, date.year()), nextTimestamp(0), new BigDecimal(outputId));
            if (command.typeDetails() != null) {
                if (!output.type().equals(command.typeDetails().path("type").asText())) {
                    throw new ApiException(400, "typeDetails.type 必须与现有成果一致");
                }
                String abstractText = command.abstractText();
                List<String> keywords = command.keywords();
                if ("paper".equals(output.type())) {
                    var paper = rows(c, "SELECT * FROM out_paper WHERE output_id=?", outputId).getFirst();
                    if (!command.abstractPresent()) abstractText = (String) paper.get("abstract");
                    if (keywords == null && !command.typeDetails().has("keywords") && paper.get("keywords") != null) {
                        keywords = strings(readJson(paper.get("keywords").toString()), null);
                    }
                }
                applyType(c, parseId(outputId), output.type(), command.typeDetails(),
                        abstractText, keywords, scholarId, true);
            } else if ("paper".equals(output.type())
                    && (command.abstractPresent() || command.keywords() != null)) {
                updatePaperText(c, parseId(outputId), command.abstractText(), command.keywords(), command.abstractPresent());
            }
            if (command.sourceReferences() != null) {
                update(c, "DELETE FROM out_output_source WHERE output_id=?", new BigDecimal(outputId));
                linkSources(c, parseId(outputId), command.sourceReferences());
            }
            if (!"paper".equals(output.type())) {
                // 非论文的摘要与关键词属于公共输入，独立于类型扩展保存。
                if (command.abstractPresent()) {
                    update(c, "UPDATE out_output SET abstract_text=? WHERE id=?", command.abstractText(), parseId(outputId));
                }
                if (command.keywords() != null) {
                    update(c, "UPDATE out_output SET keywords=? WHERE id=?", jsonArray(command.keywords()), parseId(outputId));
                }
            }
            audit(c, trace, accountId, "output.update", "output", outputId,
                    before, outputSnapshot(c, outputId, scholarId));
            return new Receipt(outputId, output.version() + 1);
        });
    }

    @Override
    public Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String key, String trace) {
        return write(scholarId, accountId, key, "unlinkScholarOutput:" + scholarId + ":" + outputId, version, trace, (c, profile) -> {
            var output = lockOutput(c, outputId);
            requireOwner(c, outputId, scholarId);
            requireVersion(output.version(), version);
            var before = outputSnapshot(c, outputId, scholarId);
            try (var authors = c.prepareStatement(
                    "SELECT id FROM out_output_author WHERE output_id=? AND scholar_id=?")) {
                authors.setBigDecimal(1, new BigDecimal(outputId));
                authors.setBigDecimal(2, new BigDecimal(scholarId));
                List<BigDecimal> ids = new ArrayList<>();
                try (var rows = authors.executeQuery()) {
                    while (rows.next()) {
                        ids.add(rows.getBigDecimal(1));
                    }
                }
                for (BigDecimal authorId : ids) {
                    update(c, "DELETE FROM out_output_author_institution WHERE author_id=?", authorId);
                    update(c, "DELETE FROM out_output_author WHERE id=?", authorId);
                }
            }
            update(c, "UPDATE out_output SET version=version+1, updated_at=? WHERE id=?",
                    nextTimestamp(0), new BigDecimal(outputId));
            audit(c, trace, accountId, "output.unlink", "output", outputId,
                    before, outputSnapshot(c, outputId, scholarId));
            return new Receipt(outputId, version + 1);
        });
    }

    private ProfileRow lockProfile(Connection c, String scholarId, String accountId) throws SQLException {
        BigDecimal id = parseId(scholarId);
        Instant updated;
        boolean restricted;
        try (var command = c.prepareStatement(
                "SELECT updated_at, portal_visibility FROM sch_scholar WHERE id=? FOR UPDATE")) {
            command.setBigDecimal(1, id);
            try (var row = command.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.notFound("学者不存在");
                }
                updated = row.getTimestamp("updated_at").toInstant();
                String visibility = row.getString("portal_visibility");
                restricted = visibility != null && "restricted".equals(readJson(visibility).path("portalInformation").asText());
            }
        }
        try (var grant = c.prepareStatement(
                "SELECT 1 FROM clm_portal_grant WHERE scholar_id=? AND account_id=? AND active_marker=1 FOR UPDATE")) {
            grant.setBigDecimal(1, id);
            grant.setBigDecimal(2, new BigDecimal(accountId));
            try (var row = grant.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.forbidden("没有门户维护授权");
                }
            }
        }
        return new ProfileRow(versionOf(updated), restricted);
    }

    private static List<String> fieldCodes(Connection c, String scholarId) throws SQLException {
        try (var command = c.prepareStatement("""
                SELECT f.code FROM sch_scholar_field sf JOIN sch_field f ON f.id=sf.field_id
                 WHERE sf.scholar_id=? ORDER BY f.code
                """)) {
            command.setBigDecimal(1, new BigDecimal(scholarId));
            try (var rows = command.executeQuery()) {
                List<String> codes = new ArrayList<>();
                while (rows.next()) {
                    codes.add(rows.getString(1));
                }
                return List.copyOf(codes);
            }
        }
    }

    private OutputRow lockOutput(Connection c, String outputId) throws SQLException {
        try (var command = c.prepareStatement("""
                SELECT output_type, title, related_year, related_month, related_date, date_precision, version
                  FROM out_output WHERE id=? AND deleted=0 AND `merged_into` IS NULL FOR UPDATE
                """)) {
            command.setBigDecimal(1, parseId(outputId));
            try (var row = command.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.notFound("成果不存在");
                }
                return new OutputRow(row.getString("output_type"), row.getString("title"),
                        new DateParts(intOrNull(row, "related_year"), intOrNull(row, "related_month"),
                                row.getDate("related_date") == null ? null : row.getDate("related_date").toLocalDate(),
                                row.getString("date_precision")),
                        row.getLong("version"));
            }
        }
    }

    private static void requireOwner(Connection c, String outputId, String scholarId) throws SQLException {
        try (var command = c.prepareStatement("""
                SELECT 1 FROM out_output_author a JOIN clm_portal_grant g
                  ON g.scholar_id=a.scholar_id AND g.active_marker=1
                 WHERE a.output_id=? AND a.scholar_id=? AND g.account_id IS NOT NULL LIMIT 1
                """)) {
            command.setBigDecimal(1, new BigDecimal(outputId));
            command.setBigDecimal(2, new BigDecimal(scholarId));
            try (var row = command.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.forbidden("没有该成果的门户维护授权");
                }
            }
        }
    }

    private void insertOutput(Connection c, BigDecimal outputId, OutputCreate output, DateParts date)
            throws SQLException {
        String type = output.type();
        String title = output.title();
        boolean paper = "paper".equals(type);
        try (var command = c.prepareStatement("""
                INSERT INTO out_output(id,output_type,title,related_year,related_month,related_date,date_precision,
                                       title_norm,content_hash,is_public,version,abstract_text,keywords)
                VALUES(?,?,?,?,?,?,?,?,?,TRUE,1,?,?)
                """)) {
            command.setBigDecimal(1, outputId);
            command.setString(2, type);
            command.setString(3, title.trim());
            setInteger(command, 4, date.year());
            setInteger(command, 5, date.month());
            if (date.date() == null) {
                command.setNull(6, Types.DATE);
            } else {
                command.setDate(6, java.sql.Date.valueOf(date.date()));
            }
            command.setString(7, date.precision());
            command.setString(8, normalize(title));
            command.setString(9, contentHash(type, title, date.year()));
            command.setString(10, paper ? null : output.abstractText());
            command.setString(11, paper ? null : jsonArray(output.keywords()));
            command.executeUpdate();
        }
    }

    private void insertAuthor(Connection c, BigDecimal outputId, String scholarId) throws SQLException {
        long authorId = id();
        try (var command = c.prepareStatement("""
                INSERT INTO out_output_author(id,output_id,scholar_id,author_order,author_role)
                VALUES(?,?,?,1,NULL)
                """)) {
            command.setBigDecimal(1, new BigDecimal(authorId));
            command.setBigDecimal(2, outputId);
            command.setBigDecimal(3, new BigDecimal(scholarId));
            command.executeUpdate();
        }
        update(c, """
                INSERT INTO out_output_author_institution(author_id,institution_id)
                SELECT ?,institution_id FROM sch_scholar_institution WHERE scholar_id=? ORDER BY institution_id
                """, new BigDecimal(authorId), new BigDecimal(scholarId));
    }

    private void applyType(Connection c, BigDecimal outputId, String type, JsonNode details, String abstractText,
                           List<String> keywords, String scholarId, boolean replace) throws SQLException {
        switch (type) {
            case "paper" -> {
                if (replace) delete(c, "DELETE FROM out_paper WHERE output_id=?", outputId);
                try (var command = c.prepareStatement("""
                        INSERT INTO out_paper(output_id,output_type,doi,venue,abstract,keywords,citation_count)
                        VALUES(?,'paper',?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, outputId);
                    command.setString(2, normalizeDoi(text(details, "doi")));
                    command.setString(3, text(details, "venue"));
                    command.setString(4, abstractText);
                    command.setString(5, jsonArray(keywords == null ? strings(details, "keywords") : keywords));
                    if (details.has("citationCount") && details.get("citationCount").isNumber()) {
                        command.setInt(6, details.get("citationCount").asInt());
                    } else {
                        command.setNull(6, Types.INTEGER);
                    }
                    command.executeUpdate();
                }
            }
            case "patent" -> {
                if (replace) delete(c, "DELETE FROM out_patent WHERE output_id=?", outputId);
                try (var command = c.prepareStatement("""
                        INSERT INTO out_patent(output_id,output_type,patent_no,applicants,application_date,
                                               grant_date,legal_status,inventor_names,grant_date_value,grant_date_precision)
                        VALUES(?,'patent',?,?,?,?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, outputId);
                    command.setString(2, text(details, "patentNumber"));
                    command.setString(3, jsonArray(strings(details, "applicants")));
                    setDate(command, 4, day(details.path("applicationDate")));
                    setDate(command, 5, day(details.path("grantDate")));
                    command.setString(6, text(details, "legalStatus"));
                    command.setString(7, details.has("inventors") ? write(strings(details, "inventors")) : null);
                    command.setString(8, text(details.path("grantDate"), "value"));
                    command.setString(9, text(details.path("grantDate"), "precision"));
                    command.executeUpdate();
                }
            }
            case "project" -> {
                if (replace) delete(c, "DELETE FROM out_project WHERE output_id=?", outputId);
                BigDecimal institution = institutionId(c, details.path("institution"));
                try (var command = c.prepareStatement("""
                        INSERT INTO out_project(output_id,output_type,project_no,principal_id,institution_id,
                                                category,starts_on,ends_on,principal_name)
                        VALUES(?,'project',?,?,?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, outputId);
                    command.setString(2, text(details, "projectNumber"));
                    command.setNull(3, Types.BIGINT);
                    if (institution == null) {
                        command.setNull(4, Types.BIGINT);
                    } else {
                        command.setBigDecimal(4, institution);
                    }
                    command.setString(5, text(details, "category"));
                    setDate(command, 6, day(details.path("startDate")));
                    setDate(command, 7, day(details.path("endDate")));
                    command.setString(8, text(details, "principal"));
                    command.executeUpdate();
                }
            }
            case "award" -> {
                if (replace) {
                    delete(c, "DELETE FROM out_award_recipient WHERE award_id=?", outputId);
                    delete(c, "DELETE FROM out_award_output WHERE award_id=?", outputId);
                    delete(c, "DELETE FROM out_award WHERE output_id=?", outputId);
                }
                BigDecimal institution = institutionId(c, details.path("institution"));
                try (var command = c.prepareStatement("""
                        INSERT INTO out_award(output_id,output_type,award_name,award_level,institution_id)
                        VALUES(?,'award',?,?,?)
                        """)) {
                    command.setBigDecimal(1, outputId);
                    command.setString(2, text(details, "awardName"));
                    command.setString(3, text(details, "level"));
                    if (institution == null) {
                        command.setNull(4, Types.BIGINT);
                    } else {
                        command.setBigDecimal(4, institution);
                    }
                    command.executeUpdate();
                }
                update(c, "UPDATE out_award SET award_year=?,award_year_set=? WHERE output_id=?",
                        details.hasNonNull("awardYear") ? details.get("awardYear").intValue() : null,
                        details.has("awardYear"), outputId);
                int recipientOrder = 0;
                for (String recipient : strings(details, "recipients")) {
                    try (var command = c.prepareStatement("""
                            INSERT INTO out_award_recipient(id,award_id,scholar_id,recipient_name,recipient_order)
                            VALUES(?,?,NULL,?,?)
                            """)) {
                        command.setBigDecimal(1, new BigDecimal(id()));
                        command.setBigDecimal(2, outputId);
                        command.setString(3, recipient);
                        command.setInt(4, ++recipientOrder);
                        command.executeUpdate();
                    }
                }
                for (String related : strings(details, "relatedOutputIds")) {
                    if (related.equals(outputId.toPlainString())) {
                        continue;
                    }
                    try (var command = c.prepareStatement("""
                            INSERT IGNORE INTO out_award_output(award_id,output_id) VALUES(?,?)
                            """)) {
                        command.setBigDecimal(1, outputId);
                        command.setBigDecimal(2, parseId(related));
                        command.executeUpdate();
                    }
                }
            }
            default -> throw new ApiException(400, "成果类型无效");
        }
    }

    private static void updatePaperText(Connection c, BigDecimal outputId, String abstractText, List<String> keywords, boolean abstractPresent)
            throws SQLException {
        if (abstractPresent) {
            update(c, "UPDATE out_paper SET abstract=? WHERE output_id=?", abstractText, outputId);
        }
        if (keywords != null) {
            update(c, "UPDATE out_paper SET keywords=? WHERE output_id=?",
                    jsonArrayStatic(keywords), outputId);
        }
    }

    private void linkSources(Connection c, BigDecimal outputId, List<String> sources) throws SQLException {
        if (sources == null) {
            return;
        }
        for (String value : sources) {
            URI uri = URI.create(value);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            BigDecimal sourceId = sourceId(c, host);
            String externalId = sha256(value);
            BigDecimal refId = BigDecimal.valueOf(id());
            try (var command = c.prepareStatement("""
                    INSERT INTO out_source_ref(id,source_id,external_id,source_url,collected_at)
                    VALUES(?,?,?,?,?)
                    ON DUPLICATE KEY UPDATE id=out_source_ref.id
                    """)) {
                command.setBigDecimal(1, refId);
                command.setBigDecimal(2, sourceId);
                command.setString(3, externalId);
                command.setString(4, value);
                command.setTimestamp(5, Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS)));
                command.executeUpdate();
            }
            try (var command = c.prepareStatement("SELECT id FROM out_source_ref WHERE source_id=? AND external_id=?")) {
                command.setBigDecimal(1, sourceId);
                command.setString(2, externalId);
                try (var result = command.executeQuery()) {
                    if (!result.next()) throw new SQLException("来源引用写入后不存在");
                    refId = result.getBigDecimal(1);
                }
            }
            try (var command = c.prepareStatement(
                    "INSERT IGNORE INTO out_output_source(output_id,source_ref_id) VALUES(?,?)")) {
                command.setBigDecimal(1, outputId);
                command.setBigDecimal(2, refId);
                command.executeUpdate();
            }
        }
    }

    private static BigDecimal sourceId(Connection c, String host) throws SQLException {
        try (var command = c.prepareStatement("SELECT id FROM col_source WHERE name=? ORDER BY id LIMIT 1")) {
            command.setString(1, host);
            try (var row = command.executeQuery()) {
                if (row.next()) {
                    return row.getBigDecimal(1);
                }
            }
        }
        BigDecimal id = BigDecimal.valueOf(id());
        try (var command = c.prepareStatement("""
                INSERT INTO col_source(id,name,config_version,status,permission_status)
                VALUES(?,?,'portal-v1','active','pending')
                """)) {
            command.setBigDecimal(1, id);
            command.setString(2, host);
            command.executeUpdate();
        }
        return id;
    }

    private void replaceFields(Connection c, String scholarId, List<String> codes) throws SQLException {
        update(c, "DELETE FROM sch_scholar_field WHERE scholar_id=?", new BigDecimal(scholarId));
        for (String code : new LinkedHashSet<>(codes)) {
            Long fieldId;
            try (var command = c.prepareStatement(
                    "SELECT id FROM sch_field WHERE code=? ORDER BY taxonomy_version DESC LIMIT 1")) {
                command.setString(1, code);
                try (var row = command.executeQuery()) {
                    if (!row.next()) {
                        throw new ApiException(422, "未知研究领域代码：" + code);
                    }
                    fieldId = row.getLong(1);
                }
            }
            try (var command = c.prepareStatement(
                    "INSERT INTO sch_scholar_field(scholar_id,field_id) VALUES(?,?)")) {
                command.setBigDecimal(1, new BigDecimal(scholarId));
                command.setBigDecimal(2, new BigDecimal(fieldId));
                command.executeUpdate();
            }
        }
    }

    private BigDecimal institutionId(Connection c, JsonNode node) throws SQLException {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        String idText = node.path("id").asText(null);
        String name = node.path("name").asText(null);
        String sql = idText != null && idText.matches("[1-9][0-9]{0,19}")
                ? "SELECT id FROM sch_institution WHERE id=?"
                : name != null && !name.isBlank() ? "SELECT id FROM sch_institution WHERE name=? ORDER BY id LIMIT 1" : null;
        if (sql == null) {
            throw new ApiException(422, "机构引用无效");
        }
        try (var command = c.prepareStatement(sql)) {
            if (sql.contains("id=?")) {
                command.setBigDecimal(1, new BigDecimal(idText));
            } else {
                command.setString(1, name);
            }
            try (var row = command.executeQuery()) {
                if (row.next()) {
                    return row.getBigDecimal(1);
                }
            }
        }
        throw new ApiException(422, "机构不存在");
    }

    private void audit(Connection c, String trace, String accountId, String action, String objectType,
                       String objectId, Object before, Object after) throws SQLException {
        audit(c, trace, accountId, action, objectType, objectId, before, after, "success");
    }

    private void audit(Connection c, String trace, String accountId, String action, String objectType,
                       String objectId, Object before, Object after, String result) throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                                          detail,before_value,after_value,result)
                VALUES(?,?,'account',?,?,?,?,?,?,?,?)
                """)) {
            command.setBigDecimal(1, new BigDecimal(id()));
            command.setString(2, trace == null ? "unspecified" : trace);
            command.setBigDecimal(3, new BigDecimal(accountId));
            command.setString(4, action);
            command.setString(5, objectType);
            command.setString(6, objectId);
            command.setString(7, result.equals("success") ? action : "对象版本已变化，请重新读取");
            command.setString(8, before == null ? null : write(before));
            command.setString(9, after == null ? null : write(after));
            command.setString(10, result);
            command.executeUpdate();
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private long lockVersion(Connection c, String scholarId) throws SQLException {
        try (var command = c.prepareStatement("SELECT updated_at FROM sch_scholar WHERE id=?")) {
            command.setBigDecimal(1, new BigDecimal(scholarId));
            try (var row = command.executeQuery()) {
                row.next();
                return versionOf(row.getTimestamp(1).toInstant());
            }
        }
    }

    private static long versionOf(Instant instant) {
        return instant.getEpochSecond() * 1_000_000 + instant.getNano() / 1_000;
    }

    private static void requireVersion(long actual, long requested) {
        if (actual != requested) {
            throw new VersionConflict();
        }
    }

    private static BigDecimal parseId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,19}") || new BigInteger(value).compareTo(MAX_ID) > 0) {
            throw ApiException.notFound("资源不存在");
        }
        return new BigDecimal(value);
    }

    private static long id() {
        return IDS.nextLong(1, Long.MAX_VALUE);
    }

    private static String normalize(String value) {
        return value == null ? null : value.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String normalizeDoi(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT).replaceFirst("^https?://(dx\\.)?doi\\.org/", "");
    }

    private static String contentHash(String type, String title, Integer year) {
        return sha256(type + "|" + normalize(title) + "|" + (year == null ? "" : year));
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static DateParts dateParts(DateInput input) {
        if (input == null) {
            throw new ApiException(400, "relatedDate 必填");
        }
        return switch (input.precision()) {
            case "year" -> new DateParts(Integer.parseInt(input.value()), null, null, "year");
            case "month" -> new DateParts(Integer.parseInt(input.value().substring(0, 4)),
                    Integer.parseInt(input.value().substring(5, 7)), null, "month");
            case "day" -> {
                LocalDate date = LocalDate.parse(input.value());
                yield new DateParts(date.getYear(), date.getMonthValue(), date, "day");
            }
            default -> new DateParts(null, null, null, "unknown");
        };
    }

    private static LocalDate day(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()
                || !"day".equals(node.path("precision").asText())) {
            return null;
        }
        return LocalDate.parse(node.path("value").asText());
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) {
            return null;
        }
        String value = node.get(field).asText();
        return value.isBlank() ? null : value;
    }

    private static List<String> strings(JsonNode node, String field) {
        if (node == null || (field != null && !node.has(field)) || !(field == null ? node : node.get(field)).isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        (field == null ? node : node.get(field)).forEach(item -> {
            if (item.isTextual() && !item.asText().isBlank()) {
                values.add(item.asText());
            }
        });
        return List.copyOf(values);
    }

    private String jsonArray(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return write(values);
    }

    private static String jsonArrayStatic(List<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        try {
            return new ObjectMapper().writeValueAsString(values);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static void setInteger(PreparedStatement command, int index, Integer value) throws SQLException {
        if (value == null) {
            command.setNull(index, Types.SMALLINT);
        } else {
            command.setInt(index, value);
        }
    }

    private static void setDate(PreparedStatement command, int index, LocalDate value) throws SQLException {
        if (value == null) {
            command.setNull(index, Types.DATE);
        } else {
            command.setDate(index, java.sql.Date.valueOf(value));
        }
    }

    private static Integer intOrNull(ResultSet row, String column) throws SQLException {
        int value = row.getInt(column);
        return row.wasNull() ? null : value;
    }

    private static void update(Connection c, String sql, Object... values) throws SQLException {
        try (var command = c.prepareStatement(sql)) {
            for (int i = 0; i < values.length; i++) {
                command.setObject(i + 1, values[i]);
            }
            command.executeUpdate();
        }
    }

    private static void delete(Connection c, String sql, BigDecimal id) throws SQLException {
        update(c, sql, id);
    }

    /** 幂等回执和维护事实共享同一个事务，授权撤销后重放仍拒绝。 */
    private Receipt write(String scholarId, String accountId, String key, String operation, Object payload, String trace,
                          PortalWork work) {
        String scope = sha256(accountId + "|" + operation + "|" + key);
        String digest = sha256(write(canonical(json.valueToTree(payload))));
        WriteResult outcome = tx(scope, (c, session) -> {
            var profile = lockProfile(c, scholarId, accountId);
            Replay replay = session.replay(scope);
            Instant now = Instant.now();
            if (replay != null && replay.expiresAt().isAfter(now)) {
                if (!replay.digest().equals(digest)) throw new ClaimProblem(40902, "幂等键对应的载荷不同");
                JsonNode receipt = readJson(replay.data());
                return new WriteResult(new Receipt(receipt.path("id").asText(), receipt.path("version").asLong()), null);
            }
            Receipt result;
            try {
                result = work.run(c, profile);
            } catch (VersionConflict conflict) {
                String action = operation.substring(0, operation.indexOf(':'));
                boolean output = action.equals("updateOutput") || action.equals("unlinkScholarOutput");
                String objectId = output ? operation.substring(operation.lastIndexOf(':') + 1) : scholarId;
                audit(c, trace, accountId, action + ".rejected", output ? "output" : "scholar", objectId,
                        null, null, "version_conflict");
                return new WriteResult(null, conflict);
            }
            session.remember(scope, new Replay(digest, operation.startsWith("createOutput:") ? 201 : 200,
                    null, write(result), now.plus(24, ChronoUnit.HOURS)));
            return new WriteResult(result, null);
        });
        if (outcome.conflict() != null) throw outcome.conflict();
        return outcome.receipt();
    }

    private JsonNode canonical(JsonNode value) {
        if (value.isObject()) {
            var sorted = json.createObjectNode();
            var names = new java.util.TreeSet<String>();
            value.fieldNames().forEachRemaining(names::add);
            names.forEach(name -> sorted.set(name, canonical(value.get(name))));
            return sorted;
        }
        if (value.isArray()) {
            var array = json.createArrayNode();
            value.forEach(item -> array.add(canonical(item)));
            return array;
        }
        return value;
    }

    private JsonNode readJson(String value) {
        try {
            return json.readTree(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("持久化 JSON 无效", failure);
        }
    }

    private static Timestamp nextTimestamp(long previous) {
        long next = Math.max(versionOf(Instant.now()), previous + 1);
        return Timestamp.from(Instant.ofEpochSecond(next / 1_000_000, next % 1_000_000 * 1_000));
    }

    private Map<String, Object> portalSnapshot(Connection c, String scholarId) throws SQLException {
        var snapshot = new LinkedHashMap<String, Object>();
        var profileRows = rows(c, "SELECT display_name,orcid,updated_at,portal_visibility FROM sch_scholar WHERE id=?", scholarId);
        var fields = fieldCodes(c, scholarId);
        snapshot.put("profile", profileRows);
        snapshot.put("researchFields", fields);
        // 保留契约要求的顶层摘要字段，兼容门户维护审计的两种读取方式。
        var profile = profileRows.isEmpty() ? Map.<String, Object>of() : profileRows.getFirst();
        snapshot.put("name", profile.get("display_name"));
        snapshot.put("orcid", profile.get("orcid"));
        return snapshot;
    }

    /** 审计包含主表、类型扩展、署名和来源关联，支持核对每项维护的前后值。 */
    private Map<String, Object> outputSnapshot(Connection c, String outputId, String scholarId) throws SQLException {
        var snapshot = new LinkedHashMap<String, Object>();
        var outputs = rows(c, "SELECT * FROM out_output WHERE id=?", outputId);
        snapshot.put("out_output", outputs);
        // 类型外键保证只有匹配判别列的扩展行，审计仍保留其他类型的空数组。
        Object type = outputs.getFirst().get("output_type");
        for (String table : List.of("out_paper", "out_patent", "out_project", "out_award")) {
            snapshot.put(table, table.equals("out_" + type)
                    ? rows(c, "SELECT * FROM " + table + " WHERE output_id=?", outputId) : List.of());
        }
        var authors = rows(c, "SELECT * FROM out_output_author WHERE output_id=?", outputId);
        snapshot.put("out_output_author", authors);
        snapshot.put("out_output_source", rows(c, "SELECT * FROM out_output_source WHERE output_id=?", outputId));
        for (String table : List.of("out_award_recipient", "out_award_output")) {
            snapshot.put(table, "award".equals(type)
                    ? rows(c, "SELECT * FROM " + table + " WHERE award_id=?", outputId) : List.of());
        }
        snapshot.put("out_output_author_institution", rows(c, """
                SELECT ai.* FROM out_output_author_institution ai
                  JOIN out_output_author a ON a.id=ai.author_id WHERE a.output_id=?
                """, outputId));
        snapshot.put("out_source_ref", rows(c, """
                SELECT r.* FROM out_source_ref r JOIN out_output_source s ON s.source_ref_id=r.id
                 WHERE s.output_id=?
                """, outputId));
        snapshot.put("type", type);
        snapshot.put("title", outputs.getFirst().get("title"));
        snapshot.put("version", outputs.getFirst().get("version"));
        String id = new BigInteger(scholarId).toString();
        snapshot.put("linked", authors.stream().anyMatch(row -> id.equals(String.valueOf(row.get("scholar_id")))));
        return snapshot;
    }

    private static List<Map<String, Object>> rows(Connection c, String sql, String id) throws SQLException {
        try (var command = c.prepareStatement(sql)) {
            command.setBigDecimal(1, new BigDecimal(id));
            try (var result = command.executeQuery()) {
                var rows = new ArrayList<Map<String, Object>>();
                while (result.next()) {
                    var row = new LinkedHashMap<String, Object>();
                    var metadata = result.getMetaData();
                    for (int i = 1; i <= metadata.getColumnCount(); i++) {
                        Object value = result.getObject(i);
                        row.put(metadata.getColumnLabel(i).toLowerCase(Locale.ROOT),
                                value instanceof java.sql.Timestamp ? value.toString() : value);
                    }
                    rows.add(row);
                }
                return rows;
            }
        }
    }

    private WriteResult tx(String scope, Transaction work) {
        try (Connection c = pool.getConnection()) {
            var session = new JdbcClaimSession(c, json, cipher);
            session.lockRequest(scope);
            try {
                var result = work.run(c, session);
                c.commit();
                return result;
            } catch (RuntimeException failure) {
                c.rollback();
                throw failure;
            } catch (SQLException failure) {
                c.rollback();
                throw map(failure);
            } finally {
                // GET_LOCK 属于物理连接，提交和回滚都不会释放，归还连接前必须核实。
                try (var release = c.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                    release.setString(1, scope);
                    try (var result = release.executeQuery()) {
                        if (!result.next() || result.getInt(1) != 1) throw new SQLException("幂等锁释放失败");
                    }
                } catch (SQLException failure) {
                    pool.evictConnection(c);
                    throw failure;
                }
            }
        } catch (SQLException failure) {
            throw map(failure);
        }
    }

    private static ApiException map(SQLException failure) {
        if (failure.getSQLState() != null && failure.getSQLState().startsWith("23")) {
            return new ApiException(409, "数据冲突：唯一键或引用约束不满足");
        }
        return new ApiException(503, "门户写操作暂不可用");
    }

    @FunctionalInterface
    private interface Transaction {
        WriteResult run(Connection connection, JdbcClaimSession session) throws SQLException;
    }

    @FunctionalInterface
    private interface PortalWork {
        Receipt run(Connection connection, ProfileRow profile) throws SQLException;
    }

    private record ProfileRow(long version, boolean restricted) {}

    private record DateParts(Integer year, Integer month, LocalDate date, String precision) {}

    private record OutputRow(String type, String title, DateParts date, long version) {}

    private record WriteResult(Receipt receipt, VersionConflict conflict) {}

    /** 版本拒绝在事实写入之前发生，独立保留拒绝原因后向调用方返回 409。 */
    private static final class VersionConflict extends ApiException {
        private VersionConflict() {
            super(409, "对象版本已变化，请重新读取");
        }
    }
}
