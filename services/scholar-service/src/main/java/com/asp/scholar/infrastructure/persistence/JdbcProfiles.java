package com.asp.scholar.infrastructure.persistence;

import com.asp.scholar.application.ReadScholarPortal.Profiles;
import com.asp.scholar.domain.ScholarPortal.Forbidden;
import com.asp.scholar.domain.ScholarPortal.MissingItem;
import com.asp.scholar.domain.ScholarPortal.Profile;
import com.asp.scholar.domain.ScholarPortal.Scholar;
import com.asp.scholar.domain.ScholarPortal.Unavailable;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 从本域学者档案、分类和有效认领授权读取门户事实。 */
@Repository
class JdbcProfiles implements Profiles {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private static final String FIND = """
            SELECT s.display_name, s.orcid, s.updated_at, g.account_id, g.id AS grant_id,
                   s.portal_visibility,
                   i.name AS institution_name
              FROM sch_scholar s
              LEFT JOIN clm_portal_grant g ON g.scholar_id=s.id AND g.active_marker=1
              LEFT JOIN sch_scholar_institution si ON si.scholar_id=s.id
              LEFT JOIN sch_institution i ON i.id=si.institution_id
             WHERE s.id=? ORDER BY i.id
            """;
    private final String url;
    private final Properties connection = new Properties();
    private final ObjectMapper json;

    JdbcProfiles(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                 @Value("${asp.mysql.password}") String password, ObjectMapper json) {
        this.url = url;
        this.json = json;
        connection.setProperty("user", user);
        connection.setProperty("password", password);
        connection.setProperty("connectTimeout", "2000");
        connection.setProperty("socketTimeout", "3000");
    }

    @Override
    public Optional<Profile> find(String id) {
        if (!id.matches("[1-9][0-9]{0,19}") || new BigInteger(id).compareTo(MAX_ID) > 0) {
            return Optional.empty();
        }
        try (var db = DriverManager.getConnection(url, connection);
             var command = db.prepareStatement(FIND)) {
            command.setBigDecimal(1, new BigDecimal(id));
            try (var result = command.executeQuery()) {
                if (!result.next()) {
                    return Optional.empty();
                }
                String name = result.getString("display_name");
                String orcid = result.getString("orcid");
                String owner = result.getString("account_id");
                String grant = result.getString("grant_id");
                String visibility = result.getString("portal_visibility");
                boolean restricted = visibility != null
                        && "restricted".equals(json.readTree(visibility).path("portalInformation").asText());
                var updated = result.getObject("updated_at", LocalDateTime.class).toInstant(ZoneOffset.UTC);
                long version = updated.getEpochSecond() * 1_000_000 + updated.getNano() / 1_000;
                var institutions = new ArrayList<String>();
                do {
                    String institution = result.getString("institution_name");
                    if (institution != null) {
                        institutions.add(institution);
                    }
                } while (result.next());
                var scholar = new Scholar(id, name, List.copyOf(institutions), owner == null ? "unclaimed" : "claimed", orcid);
                return Optional.of(new Profile(scholar, version, restricted, owner, grant));
            }
        } catch (SQLException | JsonProcessingException failure) {
            throw new Unavailable("学者基础档案不可用", failure);
        }
    }

    @Override
    public List<String> fields(Profile profile) {
        try (var db = DriverManager.getConnection(url, connection);
             var command = db.prepareStatement("""
                     SELECT DISTINCT f.code
                       FROM sch_scholar s
                       LEFT JOIN sch_scholar_field sf ON sf.scholar_id=s.id
                       LEFT JOIN sch_field f ON f.id=sf.field_id
                      WHERE s.id=? AND s.updated_at=? ORDER BY f.code
                     """)) {
            command.setBigDecimal(1, new BigDecimal(profile.scholar().id()));
            command.setObject(2, LocalDateTime.ofInstant(profile.updatedAt(), ZoneOffset.UTC));
            try (var result = command.executeQuery()) {
                if (!result.next()) {
                    throw new Unavailable("门户档案已更新，请重新读取");
                }
                var codes = new ArrayList<String>();
                do {
                    String code = result.getString(1);
                    if (code != null) {
                        codes.add(code);
                    }
                } while (result.next());
                return List.copyOf(codes);
            }
        } catch (SQLException failure) {
            throw new Unavailable("学者研究领域不可用", failure);
        }
    }

    /** 只使用仍有效授权所对应的已核验认领佐证，避免按姓名猜测关联。 */
    private List<String> verifiedCandidates(Profile profile) {
        try (var db = DriverManager.getConnection(url, connection);
             var command = db.prepareStatement("""
                     SELECT c.selected_output_ids
                       FROM clm_portal_grant g JOIN clm_claim_request c ON c.id=g.claim_id
                      WHERE g.id=? AND g.active_marker=1 AND c.status='approved'
                     """)) {
            command.setBigDecimal(1, new BigDecimal(profile.grantId()));
            try (var rows = command.executeQuery()) {
                if (!rows.next()) {
                    throw new Forbidden();
                }
                String value = rows.getString(1);
                if (value == null) {
                    return List.of();
                }
                var candidates = json.readTree(value);
                return candidates.valueStream().filter(node -> node.isTextual() || node.isIntegralNumber())
                        .map(node -> node.asText()).filter(id -> id.matches("[1-9][0-9]{0,19}")
                                && new BigInteger(id).compareTo(MAX_ID) <= 0).distinct().toList();
            }
        } catch (SQLException | JsonProcessingException failure) {
            throw new Unavailable("门户认证佐证不可用", failure);
        }
    }

    /** 完善度读取 MySQL 当前事实，使维护后的关联和来源提示即时更新。 */
    @Override
    public List<MissingItem> outputMaintenance(Profile profile) {
        var items = new ArrayList<MissingItem>();
        var candidates = verifiedCandidates(profile);
        try (var db = DriverManager.getConnection(url, connection)) {
            for (String id : candidates) {
                try (var command = db.prepareStatement("""
                        SELECT o.id FROM out_output o WHERE o.id=? AND o.is_public=TRUE
                         AND o.deleted=0 AND o.`merged_into` IS NULL
                         AND NOT EXISTS (SELECT 1 FROM out_output_author a WHERE a.output_id=o.id AND a.scholar_id=?)
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(id));
                    command.setBigDecimal(2, new BigDecimal(profile.scholar().id()));
                    try (var result = command.executeQuery()) {
                        if (result.next()) items.add(new MissingItem("unlinkedOutput", null, id));
                    }
                }
            }
            try (var command = db.prepareStatement("""
                    SELECT DISTINCT o.id, r.source_url FROM out_output o
                      JOIN out_output_author a ON a.output_id=o.id
                      LEFT JOIN out_output_source os ON os.output_id=o.id
                      LEFT JOIN out_source_ref r ON r.id=os.source_ref_id
                     WHERE a.scholar_id=? AND o.deleted=0 AND o.`merged_into` IS NULL AND o.is_public=TRUE
                     ORDER BY o.id
                    """)) {
                command.setBigDecimal(1, new BigDecimal(profile.scholar().id()));
                var usable = new java.util.LinkedHashMap<String, Boolean>();
                try (var rows = command.executeQuery()) {
                    while (rows.next()) {
                        usable.merge(rows.getString(1), com.asp.commons.http.PublicSourceUrl.isUsable(rows.getString(2)), Boolean::logicalOr);
                    }
                }
                usable.forEach((id, valid) -> {
                    if (!valid) items.add(new MissingItem("missingSource", null, id));
                });
            }
            return List.copyOf(items);
        } catch (SQLException failure) {
            throw new Unavailable("门户完善度事实不可用", failure);
        }
    }

    /** 成果署名取已发布快照，认领状态按本域当前有效授权批量读取。 */
    @Override
    public Map<String, String> claimStates(Set<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String markers = String.join(",", Collections.nCopies(ids.size(), "?"));
        try (var db = DriverManager.getConnection(url, connection);
             var command = db.prepareStatement("""
                     SELECT s.id, g.id IS NOT NULL AS claimed
                       FROM sch_scholar s LEFT JOIN clm_portal_grant g ON s.id=g.scholar_id AND g.active_marker=1
                      WHERE s.id IN (%s)
                     """.formatted(markers))) {
            int position = 1;
            for (String id : ids) {
                command.setBigDecimal(position++, new BigDecimal(id));
            }
            try (var rows = command.executeQuery()) {
                Map<String, String> states = new HashMap<>();
                while (rows.next()) {
                    states.put(rows.getString("id"), rows.getBoolean("claimed") ? "claimed" : "unclaimed");
                }
                return states;
            }
        } catch (SQLException | NumberFormatException failure) {
            throw new Unavailable("作者认领状态不可用", failure);
        }
    }
}
