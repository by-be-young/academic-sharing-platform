package com.asp.scholar.infrastructure.persistence;

import com.asp.commons.web.ApiException;
import com.asp.scholar.application.ScholarWriteStore;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.domain.ScholarWrite.*;
import com.asp.scholar.domain.ScholarWriteProblem;
import com.asp.scholar.infrastructure.PrivateCipher;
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
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 门户维护写事务：先锁档案/成果并核验有效授权，再写入事实与审计。 */
@Repository
class JdbcScholarWrites implements ScholarWriteStore {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private static final SecureRandom IDS = new SecureRandom();

    private final String url;
    private final Properties connection = new Properties();
    private final ObjectMapper json;
    private final PrivateCipher cipher;

    JdbcScholarWrites(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                      @Value("${asp.mysql.password}") String password, ObjectMapper json,
                      @Value("${asp.claim.private-key}") String privateKey) {
        this.url = url;
        this.json = json;
        this.cipher = new PrivateCipher(privateKey);
        connection.setProperty("user", user);
        connection.setProperty("password", password);
        connection.setProperty("connectTimeout", "2000");
        connection.setProperty("socketTimeout", "5000");
    }

    @Override
    public Receipt updatePortal(String scholarId, String accountId, PortalCommand command, String key, String trace) {
        return tx(c -> {
            var profile = lockProfile(c, scholarId, accountId);
            String digest = fingerprint(List.of(scholarId, command));
            return once(c, accountId, "scholar.portal.update", key, digest, 200, null, () -> {
                requireVersion(profile.version(), command.version());
                Instant updatedAt = nextUpdate(profile.updatedAt());
                StringBuilder sql = new StringBuilder("UPDATE sch_scholar SET updated_at=?");
                List<Object> values = new ArrayList<>();
                values.add(Timestamp.from(updatedAt));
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
                // 审计字段可能为空（如尚未填写 ORCID），不能用不允许 null 的 Map.of。
                Map<String, Object> before = new LinkedHashMap<>();
                before.put("name", profile.name());
                before.put("orcid", profile.orcid());
                before.put("researchFields", profile.fieldCodes());
                Map<String, Object> after = new LinkedHashMap<>();
                after.put("name", command.namePresent() ? command.name().trim() : profile.name());
                after.put("orcid", command.orcidPresent() ? command.orcid() : profile.orcid());
                after.put("researchFields", command.fieldsPresent() ? command.researchFields() : profile.fieldCodes());
                audit(c, trace, accountId, "scholar.portal.update", "scholar", scholarId, before, after);
                return new Receipt(scholarId, versionOf(updatedAt));
            });
        });
    }

    @Override
    public Receipt setVisibility(String scholarId, String accountId, VisibilityCommand command, String key,
                                 String trace) {
        return tx(c -> {
            var profile = lockProfile(c, scholarId, accountId);
            String digest = fingerprint(List.of(scholarId, command));
            return once(c, accountId, "scholar.visibility.update", key, digest, 200, null, () -> {
                requireVersion(profile.version(), command.version());
                Instant updatedAt = nextUpdate(profile.updatedAt());
                update(c, "UPDATE sch_scholar SET portal_visibility=?, updated_at=? WHERE id=?",
                        write(Map.of("portalInformation", command.portalInformation(),
                                "claimEvidence", command.claimEvidence())),
                        Timestamp.from(updatedAt), new BigDecimal(scholarId));
                Map<String, Object> before = new LinkedHashMap<>();
                before.put("portalInformation", profile.restricted() ? "restricted" : "public");
                before.put("claimEvidence", "authorized_only");
                Map<String, Object> after = new LinkedHashMap<>();
                after.put("portalInformation", command.portalInformation());
                after.put("claimEvidence", command.claimEvidence());
                audit(c, trace, accountId, "scholar.visibility.update", "scholar", scholarId, before, after);
                return new Receipt(scholarId, versionOf(updatedAt));
            });
        });
    }

    @Override
    public Receipt createOutput(String scholarId, String accountId, OutputCreate command, String key, String trace) {
        return tx(c -> {
            lockProfile(c, scholarId, accountId);
            String digest = fingerprint(List.of(scholarId, command));
            return once(c, accountId, "output.create", key, digest, 201, null, () -> {
                long outputId = id();
                var date = dateParts(command.relatedDate());
                insertOutput(c, outputId, command.type(), command.title(), date);
                insertAuthor(c, outputId, scholarId);
                applyType(c, outputId, command.type(), command.typeDetails(), command.abstractText(),
                        command.keywords(), scholarId);
                linkSources(c, outputId, command.sourceReferences());
                audit(c, trace, accountId, "output.create", "output", Long.toString(outputId),
                        null, Map.of("type", command.type(), "title", command.title(), "version", 1));
                return new Receipt(Long.toString(outputId), 1);
            });
        });
    }

    @Override
    public Receipt updateOutput(String scholarId, String outputId, String accountId, OutputUpdate command,
                                String key, String trace) {
        return tx(c -> {
            lockProfile(c, scholarId, accountId);
            var output = lockOutput(c, outputId);
            String digest = fingerprint(List.of(scholarId, outputId, command));
            return once(c, accountId, "output.update", key, digest, 200, null, () -> {
                requireOwner(c, outputId, scholarId);
                requireVersion(output.version(), command.version());
                if (!"paper".equals(output.type()) && (command.abstractPresent() || command.keywords() != null)) {
                    throw new ApiException(400, "摘要和关键词仅适用于论文成果");
                }
                String title = command.title() == null ? output.title() : command.title().trim();
                var date = command.relatedDate() == null ? output.date() : dateParts(command.relatedDate());
                Instant updatedAt = Instant.now().truncatedTo(ChronoUnit.MICROS);
                update(c, """
                        UPDATE out_output SET title=?, title_norm=?, related_year=?, related_month=?, related_date=?,
                               date_precision=?, content_hash=?, version=version+1, updated_at=?
                         WHERE id=?
                        """, title, normalize(title), date.year(), date.month(), date.date(), date.precision(),
                        contentHash(output.type(), title, date.year()), Timestamp.from(updatedAt),
                        new BigDecimal(outputId));
                if (command.typeDetails() != null) {
                    if (!output.type().equals(command.typeDetails().path("type").asText())) {
                        throw new ApiException(400, "typeDetails.type 必须与现有成果一致");
                    }
                    if ("paper".equals(output.type())) {
                        updatePaper(c, Long.parseLong(outputId), command.typeDetails(), command);
                    } else {
                        applyType(c, Long.parseLong(outputId), output.type(), command.typeDetails(),
                                null, null, scholarId);
                    }
                } else if ("paper".equals(output.type())) {
                    if (command.abstractPresent()) {
                        update(c, "UPDATE out_paper SET abstract=? WHERE output_id=?",
                                command.abstractText(), Long.parseLong(outputId));
                    }
                    if (command.keywords() != null) {
                        update(c, "UPDATE out_paper SET keywords=? WHERE output_id=?",
                                jsonArray(command.keywords()), Long.parseLong(outputId));
                    }
                }
                if (command.sourceReferences() != null) {
                    update(c, "DELETE FROM out_output_source WHERE output_id=?", new BigDecimal(outputId));
                    linkSources(c, Long.parseLong(outputId), command.sourceReferences());
                }
                Map<String, Object> before = new LinkedHashMap<>();
                before.put("type", output.type());
                before.put("title", output.title());
                before.put("relatedDate", dateValue(output.date()));
                before.put("version", output.version());
                Map<String, Object> after = new LinkedHashMap<>();
                after.put("type", output.type());
                after.put("title", title);
                after.put("relatedDate", dateValue(date));
                after.put("version", output.version() + 1);
                audit(c, trace, accountId, "output.update", "output", outputId, before, after);
                return new Receipt(outputId, output.version() + 1);
            });
        });
    }

    @Override
    public Receipt unlinkOutput(String scholarId, String outputId, String accountId, long version, String key,
                                String trace) {
        return tx(c -> {
            lockProfile(c, scholarId, accountId);
            var output = lockOutput(c, outputId);
            String digest = fingerprint(List.of(scholarId, outputId, version));
            return once(c, accountId, "output.unlink", key, digest, 200, null, () -> {
                requireOwner(c, outputId, scholarId);
                requireVersion(output.version(), version);
                try (var authors = c.prepareStatement(
                        "SELECT id FROM out_output_author WHERE output_id=? AND scholar_id=?")) {
                    authors.setBigDecimal(1, new BigDecimal(outputId));
                    authors.setBigDecimal(2, new BigDecimal(scholarId));
                    List<Long> ids = new ArrayList<>();
                    try (var rows = authors.executeQuery()) {
                        while (rows.next()) {
                            ids.add(rows.getLong(1));
                        }
                    }
                    for (long authorId : ids) {
                        update(c, "DELETE FROM out_output_author_institution WHERE author_id=?", authorId);
                        update(c, "DELETE FROM out_output_author WHERE id=?", authorId);
                    }
                }
                update(c, "UPDATE out_output SET version=version+1, updated_at=? WHERE id=?",
                        Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS)), new BigDecimal(outputId));
                audit(c, trace, accountId, "output.unlink", "output", outputId,
                        Map.of("linked", true, "version", version), Map.of("linked", false, "version", version + 1));
                return new Receipt(outputId, version + 1);
            });
        });
    }

    /** 共享幂等策略：认证/授权通过后检查键；首次受理记录与业务写入在同一事务提交。 */
    private Receipt once(Connection c, String accountId, String operation, String key, String digest,
                         int status, String location, WriteWork<Receipt> work) throws SQLException {
        if (key == null || key.isBlank()) {
            throw new ApiException(400, "缺少 Idempotency-Key");
        }
        String scope = fingerprint(List.of(accountId, operation, key));
        Integer locked = scalarInt(c, "SELECT GET_LOCK(?,0)", scope);
        if (locked == null || locked != 1) {
            throw new ScholarWriteProblem(40906, "相同幂等键的请求处理中");
        }
        Replay replay = replay(c, scope);
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        if (replay != null && now.isBefore(replay.expiresAt())) {
            if (!replay.digest().equals(digest)) {
                throw new ScholarWriteProblem(40902, "同一幂等键的请求内容不同");
            }
            try {
                return json.readValue(replay.data(), Receipt.class);
            } catch (JsonProcessingException failure) {
                throw new ApiException(503, "无法读取首次提交结果");
            }
        }
        Receipt receipt = work.run();
        String storedLocation = location;
        if (storedLocation == null && "output.create".equals(operation)) {
            storedLocation = "/api/v1/outputs/" + receipt.id();
        }
        remember(c, scope, digest, status, storedLocation, receipt,
                Instant.now().truncatedTo(ChronoUnit.MICROS).plus(Duration.ofHours(24)));
        return receipt;
    }

    private Replay replay(Connection c, String scope) throws SQLException {
        try (var command = c.prepareStatement(
                "SELECT payload_hash,response_data,expires_at FROM clm_idempotency WHERE scope_hash=?")) {
            command.setString(1, scope);
            try (var row = command.executeQuery()) {
                if (!row.next()) {
                    return null;
                }
                String data;
                try {
                    byte[] encrypted = Base64.getDecoder().decode(row.getString("response_data"));
                    data = new String(cipher.open(encrypted, "write-replay:" + scope), StandardCharsets.UTF_8);
                } catch (ClaimProblem | IllegalArgumentException failure) {
                    throw new ApiException(503, "无法读取首次提交结果");
                }
                return new Replay(row.getString("payload_hash"), data, row.getTimestamp("expires_at").toInstant());
            }
        }
    }

    private void remember(Connection c, String scope, String digest, int status, String location,
                          Receipt receipt, Instant expiresAt) throws SQLException {
        update(c, "DELETE FROM clm_idempotency WHERE scope_hash=?", scope);
        String data;
        try {
            data = Base64.getEncoder().encodeToString(
                    cipher.seal(json.writeValueAsBytes(receipt), "write-replay:" + scope));
        } catch (ClaimProblem failure) {
            throw new ApiException(503, failure.getMessage());
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
        update(c, """
                INSERT INTO clm_idempotency(scope_hash,payload_hash,http_status,location,response_data,expires_at)
                VALUES(?,?,?,?,?,?)
                """, scope, digest, status, location, data, Timestamp.from(expiresAt));
    }

    private static Integer scalarInt(Connection c, String sql, String parameter) throws SQLException {
        try (var command = c.prepareStatement(sql)) {
            command.setString(1, parameter);
            try (var row = command.executeQuery()) {
                return row.next() ? row.getInt(1) : null;
            }
        }
    }

    /** 规范化载荷摘要：对象字段按名称排序，数组保持顺序，空值也参与摘要。 */
    private String fingerprint(Object value) {
        try {
            JsonNode tree = json.valueToTree(value);
            StringBuilder canonical = new StringBuilder();
            canonical(tree, canonical);
            return sha256(canonical.toString());
        } catch (IllegalArgumentException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private void canonical(JsonNode node, StringBuilder out) {
        if (node.isObject()) {
            List<String> names = new ArrayList<>();
            node.fieldNames().forEachRemaining(names::add);
            Collections.sort(names);
            out.append('{');
            for (int i = 0; i < names.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                out.append(write(names.get(i))).append(':');
                canonical(node.get(names.get(i)), out);
            }
            out.append('}');
        } else if (node.isArray()) {
            out.append('[');
            for (int i = 0; i < node.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                canonical(node.get(i), out);
            }
            out.append(']');
        } else {
            out.append(node.toString());
        }
    }

    private ProfileRow lockProfile(Connection c, String scholarId, String accountId) throws SQLException {
        long id = parseId(scholarId);
        String name;
        String orcid;
        Instant updated;
        boolean restricted;
        try (var command = c.prepareStatement(
                "SELECT display_name, orcid, updated_at, portal_visibility FROM sch_scholar WHERE id=? FOR UPDATE")) {
            command.setBigDecimal(1, new BigDecimal(id));
            try (var row = command.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.notFound("学者不存在");
                }
                name = row.getString("display_name");
                orcid = row.getString("orcid");
                updated = row.getTimestamp("updated_at").toInstant();
                String visibility = row.getString("portal_visibility");
                restricted = visibility != null && !visibility.contains("\"public\"");
            }
        }
        try (var grant = c.prepareStatement(
                "SELECT 1 FROM clm_portal_grant WHERE scholar_id=? AND account_id=? AND active_marker=1")) {
            grant.setBigDecimal(1, new BigDecimal(id));
            grant.setBigDecimal(2, new BigDecimal(accountId));
            try (var row = grant.executeQuery()) {
                if (!row.next()) {
                    throw ApiException.forbidden("没有门户维护授权");
                }
            }
        }
        return new ProfileRow(name, orcid, updated, versionOf(updated), restricted, fieldCodes(c, scholarId));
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
                  FROM out_output WHERE id=? AND deleted=0 AND merged_into IS NULL FOR UPDATE
                """)) {
            command.setBigDecimal(1, new BigDecimal(parseId(outputId)));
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

    private void insertOutput(Connection c, long outputId, String type, String title, DateParts date)
            throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO out_output(id,output_type,title,related_year,related_month,related_date,date_precision,
                                       title_norm,content_hash,is_public,version)
                VALUES(?,?,?,?,?,?,?,?,?,TRUE,1)
                """)) {
            command.setBigDecimal(1, new BigDecimal(outputId));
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
            command.executeUpdate();
        }
    }

    private void insertAuthor(Connection c, long outputId, String scholarId) throws SQLException {
        long authorId = id();
        try (var command = c.prepareStatement("""
                INSERT INTO out_output_author(id,output_id,scholar_id,author_order,author_role)
                VALUES(?,?,?,1,NULL)
                """)) {
            command.setBigDecimal(1, new BigDecimal(authorId));
            command.setBigDecimal(2, new BigDecimal(outputId));
            command.setBigDecimal(3, new BigDecimal(scholarId));
            command.executeUpdate();
        }
        try (var command = c.prepareStatement(
                "SELECT institution_id FROM sch_scholar_institution WHERE scholar_id=? ORDER BY institution_id")) {
            command.setBigDecimal(1, new BigDecimal(scholarId));
            try (var rows = command.executeQuery()) {
                while (rows.next()) {
                    try (var link = c.prepareStatement(
                            "INSERT INTO out_output_author_institution(author_id,institution_id) VALUES(?,?)")) {
                        link.setBigDecimal(1, new BigDecimal(authorId));
                        link.setBigDecimal(2, rows.getBigDecimal(1));
                        link.executeUpdate();
                    }
                }
            }
        }
    }

    private void applyType(Connection c, long outputId, String type, JsonNode details, String abstractText,
                           List<String> keywords, String scholarId) throws SQLException {
        switch (type) {
            case "paper" -> {
                delete(c, "DELETE FROM out_paper WHERE output_id=?", outputId);
                try (var command = c.prepareStatement("""
                        INSERT INTO out_paper(output_id,output_type,doi,venue,abstract,keywords,citation_count)
                        VALUES(?,'paper',?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(outputId));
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
                delete(c, "DELETE FROM out_patent WHERE output_id=?", outputId);
                try (var command = c.prepareStatement("""
                        INSERT INTO out_patent(output_id,output_type,patent_no,applicants,application_date,
                                               grant_date,legal_status)
                        VALUES(?,'patent',?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(outputId));
                    command.setString(2, text(details, "patentNumber"));
                    command.setString(3, jsonArray(strings(details, "applicants")));
                    setDate(command, 4, day(details.path("applicationDate")));
                    setDate(command, 5, day(details.path("grantDate")));
                    command.setString(6, text(details, "legalStatus"));
                    command.executeUpdate();
                }
            }
            case "project" -> {
                delete(c, "DELETE FROM out_project WHERE output_id=?", outputId);
                Long institution = institutionId(c, details.path("institution"));
                try (var command = c.prepareStatement("""
                        INSERT INTO out_project(output_id,output_type,project_no,principal_id,institution_id,
                                                category,starts_on,ends_on)
                        VALUES(?,'project',?,?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(outputId));
                    command.setString(2, text(details, "projectNumber"));
                    command.setBigDecimal(3, new BigDecimal(scholarId));
                    if (institution == null) {
                        command.setNull(4, Types.BIGINT);
                    } else {
                        command.setBigDecimal(4, new BigDecimal(institution));
                    }
                    command.setString(5, text(details, "category"));
                    setDate(command, 6, day(details.path("startDate")));
                    setDate(command, 7, day(details.path("endDate")));
                    command.executeUpdate();
                }
            }
            case "award" -> {
                delete(c, "DELETE FROM out_award_recipient WHERE award_id=?", outputId);
                delete(c, "DELETE FROM out_award_output WHERE award_id=?", outputId);
                delete(c, "DELETE FROM out_award WHERE output_id=?", outputId);
                Long institution = institutionId(c, details.path("institution"));
                try (var command = c.prepareStatement("""
                        INSERT INTO out_award(output_id,output_type,award_name,award_level,institution_id)
                        VALUES(?,'award',?,?,?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(outputId));
                    command.setString(2, text(details, "awardName"));
                    command.setString(3, text(details, "level"));
                    if (institution == null) {
                        command.setNull(4, Types.BIGINT);
                    } else {
                        command.setBigDecimal(4, new BigDecimal(institution));
                    }
                    command.executeUpdate();
                }
                for (String recipient : strings(details, "recipients")) {
                    try (var command = c.prepareStatement("""
                            INSERT INTO out_award_recipient(id,award_id,scholar_id,recipient_name)
                            VALUES(?,?,NULL,?)
                            """)) {
                        command.setBigDecimal(1, new BigDecimal(id()));
                        command.setBigDecimal(2, new BigDecimal(outputId));
                        command.setString(3, recipient);
                        command.executeUpdate();
                    }
                }
                for (String related : strings(details, "relatedOutputIds")) {
                    if (related.equals(Long.toString(outputId))) {
                        continue;
                    }
                    try (var command = c.prepareStatement("""
                            INSERT IGNORE INTO out_award_output(award_id,output_id) VALUES(?,?)
                            """)) {
                        command.setBigDecimal(1, new BigDecimal(outputId));
                        command.setBigDecimal(2, new BigDecimal(related));
                        command.executeUpdate();
                    }
                }
            }
            default -> throw new ApiException(400, "成果类型无效");
        }
    }

    private void updatePaper(Connection c, long outputId, JsonNode details, OutputUpdate command)
            throws SQLException {
        try (var statement = c.prepareStatement(
                "UPDATE out_paper SET doi=?, venue=?, citation_count=? WHERE output_id=?")) {
            statement.setString(1, normalizeDoi(text(details, "doi")));
            statement.setString(2, text(details, "venue"));
            if (details.has("citationCount") && details.get("citationCount").isNumber()) {
                statement.setInt(3, details.get("citationCount").asInt());
            } else {
                statement.setNull(3, Types.INTEGER);
            }
            statement.setBigDecimal(4, new BigDecimal(outputId));
            statement.executeUpdate();
        }
        if (command.abstractPresent()) {
            update(c, "UPDATE out_paper SET abstract=? WHERE output_id=?", command.abstractText(), outputId);
        }
        if (command.keywords() != null) {
            update(c, "UPDATE out_paper SET keywords=? WHERE output_id=?",
                    jsonArray(command.keywords()), outputId);
        } else if (details.has("keywords")) {
            update(c, "UPDATE out_paper SET keywords=? WHERE output_id=?",
                    jsonArray(strings(details, "keywords")), outputId);
        }
    }

    private void linkSources(Connection c, long outputId, List<String> sources) throws SQLException {
        if (sources == null) {
            return;
        }
        for (String value : sources) {
            URI uri = URI.create(value);
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            long sourceId = sourceId(c, host);
            String externalId = sha256(value).substring(0, 64);
            Long refId = sourceRefId(c, sourceId, externalId);
            if (refId == null) {
                long created = id();
                try (var command = c.prepareStatement("""
                        INSERT INTO out_source_ref(id,source_id,external_id,source_url,collected_at)
                        VALUES(?,?,?,?,?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(created));
                    command.setBigDecimal(2, new BigDecimal(sourceId));
                    command.setString(3, externalId);
                    command.setString(4, value);
                    command.setTimestamp(5, Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS)));
                    command.executeUpdate();
                }
                refId = created;
            }
            try (var command = c.prepareStatement(
                    "INSERT IGNORE INTO out_output_source(output_id,source_ref_id) VALUES(?,?)")) {
                command.setBigDecimal(1, new BigDecimal(outputId));
                command.setBigDecimal(2, new BigDecimal(refId));
                command.executeUpdate();
            }
        }
    }

    /** 同一公开来源地址复用已有证据行，避免第二次关联同一来源时触发唯一键冲突。 */
    private static Long sourceRefId(Connection c, long sourceId, String externalId) throws SQLException {
        try (var command = c.prepareStatement(
                "SELECT id FROM out_source_ref WHERE source_id=? AND external_id=?")) {
            command.setBigDecimal(1, new BigDecimal(sourceId));
            command.setString(2, externalId);
            try (var row = command.executeQuery()) {
                return row.next() ? row.getLong(1) : null;
            }
        }
    }

    private static long sourceId(Connection c, String host) throws SQLException {
        try (var command = c.prepareStatement("SELECT id FROM col_source WHERE name=? ORDER BY id LIMIT 1")) {
            command.setString(1, host);
            try (var row = command.executeQuery()) {
                if (row.next()) {
                    return row.getLong(1);
                }
            }
        }
        long id = id();
        try (var command = c.prepareStatement("""
                INSERT INTO col_source(id,name,config_version,status,permission_status)
                VALUES(?,?,'portal-v1','active','pending')
                """)) {
            command.setBigDecimal(1, new BigDecimal(id));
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

    private Long institutionId(Connection c, JsonNode node) throws SQLException {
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
                    return row.getLong(1);
                }
            }
        }
        throw new ApiException(422, "机构不存在");
    }

    private void audit(Connection c, String trace, String accountId, String action, String objectType,
                       String objectId, Object before, Object after) throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                                          detail,before_value,after_value,result)
                VALUES(?,?,'account',?,?,?,?,?,?,?,'success')
                """)) {
            command.setBigDecimal(1, new BigDecimal(id()));
            command.setString(2, trace == null ? "unspecified" : trace);
            command.setBigDecimal(3, new BigDecimal(accountId));
            command.setString(4, action);
            command.setString(5, objectType);
            command.setString(6, objectId);
            command.setString(7, action);
            command.setString(8, before == null ? null : write(before));
            command.setString(9, after == null ? null : write(after));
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

    private static long versionOf(Instant instant) {
        return instant.getEpochSecond() * 1_000_000 + instant.getNano() / 1_000;
    }

    /** SPEC-PORT-001 §2.8 V：门户版本必须严格推进，不能因同一微秒或时钟回拨而原地不动。 */
    private static Instant nextUpdate(Instant current) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        return now.isAfter(current) ? now : current.plus(1, ChronoUnit.MICROS);
    }

    private static void requireVersion(long actual, long requested) {
        if (actual != requested) {
            throw new ApiException(409, "对象版本已变化，请重新读取");
        }
    }

    private static long parseId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,19}") || new BigInteger(value).compareTo(MAX_ID) > 0) {
            throw ApiException.notFound("资源不存在");
        }
        return Long.parseLong(value);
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

    /** 审计中的日期按原精度回显，避免把缺失月日补造成确定日期。 */
    private static Map<String, Object> dateValue(DateParts date) {
        Map<String, Object> value = new LinkedHashMap<>();
        String text = switch (date.precision()) {
            case "year" -> date.year() == null ? null : String.format("%04d", date.year());
            case "month" -> date.year() == null || date.month() == null ? null
                    : String.format("%04d-%02d", date.year(), date.month());
            case "day" -> date.date() == null ? null : date.date().toString();
            default -> null;
        };
        value.put("value", text);
        value.put("precision", date.precision());
        return value;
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
        if (node == null || !node.has(field) || !node.get(field).isArray()) {
            return List.of();
        }
        List<String> values = new ArrayList<>();
        node.get(field).forEach(item -> {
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

    private static void delete(Connection c, String sql, long id) throws SQLException {
        update(c, sql, id);
    }

    private <T> T tx(SqlWork<T> work) {
        try (Connection c = DriverManager.getConnection(url, connection)) {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (RuntimeException failure) {
                c.rollback();
                throw failure;
            } catch (SQLException failure) {
                c.rollback();
                throw map(failure);
            }
        } catch (SQLException failure) {
            throw map(failure);
        }
    }

    private static ApiException map(SQLException failure) {
        if ("23000".equals(failure.getSQLState())) {
            return new ApiException(409, "数据冲突：唯一键或引用约束不满足");
        }
        return new ApiException(503, "门户写操作暂不可用");
    }

    @FunctionalInterface
    private interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    @FunctionalInterface
    private interface WriteWork<T> {
        T run() throws SQLException;
    }

    private record Replay(String digest, String data, Instant expiresAt) {}

    private record ProfileRow(String name, String orcid, Instant updatedAt, long version, boolean restricted,
                              List<String> fieldCodes) {}

    private record DateParts(Integer year, Integer month, LocalDate date, String precision) {}

    private record OutputRow(String type, String title, DateParts date, long version) {}
}