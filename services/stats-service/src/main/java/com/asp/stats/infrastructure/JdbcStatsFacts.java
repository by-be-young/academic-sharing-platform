package com.asp.stats.infrastructure;

import com.asp.stats.domain.StatsDataset;
import com.asp.stats.domain.StatsFactStore;
import com.asp.stats.domain.StatsUnavailable;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 从 MySQL 事实表读取一次性统计数据集；不跨服务写库，也不把 ES 当事实源。 */
@Repository
class JdbcStatsFacts implements StatsFactStore {
    private final String url;
    private final Properties properties = new Properties();

    JdbcStatsFacts(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                   @Value("${asp.mysql.password}") String password) {
        this.url = url;
        properties.setProperty("user", user);
        properties.setProperty("password", password);
        properties.setProperty("connectTimeout", "2000");
        properties.setProperty("socketTimeout", "10000");
    }

    @Override
    public StatsDataset load() {
        try (Connection db = DriverManager.getConnection(url, properties)) {
            db.setReadOnly(true);
            db.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            db.setAutoCommit(false);
            try {
                var result = read(db);
                db.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                db.rollback();
                throw failure;
            }
        } catch (SQLException failure) {
            throw new StatsUnavailable("统计事实读取失败", failure);
        }
    }

    private StatsDataset read(Connection db) throws SQLException {
        Map<Long, OutputBuilder> outputs = new LinkedHashMap<>();
        Instant dataAsOf = null;
        boolean mock = false;

        try (var statement = db.prepareStatement("""
                SELECT o.id, o.output_type, o.related_year, o.is_simulated, o.updated_at
                  FROM out_output o
                 WHERE o.deleted=0 AND o.`merged_into` IS NULL
                 ORDER BY o.id
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                long id = rows.getLong(1);
                var yearValue = (Number) rows.getObject(3);
                var output = new OutputBuilder(id, rows.getString(2),
                        yearValue == null ? null : yearValue.intValue(), rows.getBoolean(4));
                outputs.put(id, output);
                mock |= output.simulated;
                var updated = rows.getTimestamp(5);
                if (updated != null) {
                    Instant instant = updated.toInstant();
                    if (dataAsOf == null || instant.isAfter(dataAsOf)) {
                        dataAsOf = instant;
                    }
                }
            }
        }

        try (var statement = db.prepareStatement("""
                SELECT f.output_id, f.field_id
                  FROM out_output_field f
                 ORDER BY f.output_id, f.field_id
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                var output = outputs.get(rows.getLong(1));
                if (output != null) {
                    output.fieldIds.add(rows.getLong(2));
                }
            }
        }

        try (var statement = db.prepareStatement("""
                SELECT a.output_id, a.scholar_id, s.display_name, ai.institution_id
                  FROM out_output_author a
                  JOIN sch_scholar s ON s.id=a.scholar_id
                  LEFT JOIN out_output_author_institution ai ON ai.author_id=a.id
                 ORDER BY a.output_id, a.id, ai.institution_id
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                var output = outputs.get(rows.getLong(1));
                if (output == null) {
                    continue;
                }
                long scholarId = rows.getLong(2);
                String name = rowsString(rows, 3);
                var author = output.authors.computeIfAbsent(scholarId,
                        ignored -> new AuthorBuilder(scholarId, name));
                long institutionId = rows.getLong(4);
                if (!rows.wasNull()) {
                    author.institutionIds.add(institutionId);
                }
            }
        }

        Map<Long, String> institutions = new LinkedHashMap<>();
        try (var statement = db.prepareStatement("""
                SELECT id, name FROM sch_institution ORDER BY id
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                institutions.put(rows.getLong(1), rows.getString(2));
            }
        }

        Map<Long, String> fieldCodes = new LinkedHashMap<>();
        try (var statement = db.prepareStatement("""
                SELECT id, code FROM sch_field ORDER BY id
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                fieldCodes.put(rows.getLong(1), rows.getString(2));
            }
        }

        Set<Long> claimed = new LinkedHashSet<>();
        try (var statement = db.prepareStatement("""
                SELECT DISTINCT scholar_id FROM clm_portal_grant WHERE revoked_at IS NULL
                """); var rows = statement.executeQuery()) {
            while (rows.next()) {
                claimed.add(rows.getLong(1));
            }
        }

        long metricRows;
        try (var statement = db.prepareStatement("SELECT COUNT(*) FROM sta_metric_daily");
             var rows = statement.executeQuery()) {
            rows.next();
            metricRows = rows.getLong(1);
        }

        List<StatsDataset.OutputFact> facts = new ArrayList<>(outputs.size());
        for (var output : outputs.values()) {
            var authors = output.authors.values().stream()
                    .map(author -> new StatsDataset.Authorship(author.scholarId, author.name,
                            author.institutionIds.isEmpty() ? null : author.institutionIds.iterator().next()))
                    .toList();
            facts.add(new StatsDataset.OutputFact(output.id, output.type, output.year,
                    output.simulated, authors, List.copyOf(output.fieldIds)));
        }

        return new StatsDataset(List.copyOf(facts),
                institutions.entrySet().stream()
                        .map(entry -> new StatsDataset.Institution(entry.getKey(), entry.getValue()))
                        .toList(),
                Map.copyOf(fieldCodes), Set.copyOf(claimed),
                dataAsOf == null ? Instant.now() : dataAsOf,
                mock, metricRows > 0 || !facts.isEmpty());
    }

    private static String rowsString(ResultSet rows, int column) throws SQLException {
        String value = rows.getString(column);
        return value == null ? "" : value;
    }

    private static final class OutputBuilder {
        private final long id;
        private final String type;
        private final Integer year;
        private final boolean simulated;
        private final Set<Long> fieldIds = new LinkedHashSet<>();
        private final Map<Long, AuthorBuilder> authors = new LinkedHashMap<>();

        private OutputBuilder(long id, String type, Integer year, boolean simulated) {
            this.id = id;
            this.type = type;
            this.year = year;
            this.simulated = simulated;
        }
    }

    private static final class AuthorBuilder {
        private final long scholarId;
        private final String name;
        private final Set<Long> institutionIds = new LinkedHashSet<>();

        private AuthorBuilder(long scholarId, String name) {
            this.scholarId = scholarId;
            this.name = name;
        }
    }
}