package com.asp.scholar;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Set;
import java.util.regex.Pattern;

/** 默认复用基线相关表的约束。指定独立 MySQL 空库时执行完整迁移。 */
public final class ClaimSchema {
    private static final Path BASELINE = Path.of("../../infra/db/migration/V1__baseline.sql");
    private static final Path MIGRATION = Path.of("db/migration/V2__claim_workflow.sql");
    private static final Path OUTPUT_MIGRATION = Path.of("../output-service/db/migration/V3__portal_output_fields.sql");
    private static final Set<String> MIGRATED = new java.util.HashSet<>();
    private static final Set<String> TABLES = Set.of("sys_user", "sch_scholar", "sch_institution", "sch_scholar_institution", "sch_field", "sch_scholar_field",
            "col_source", "out_output", "out_paper", "out_patent", "out_project", "out_award",
            "out_award_recipient", "out_award_output", "out_output_author", "out_output_author_institution",
            "out_source_ref", "out_source_record", "out_output_source",
            "clm_claim_request", "clm_claim_material", "clm_claim_review", "clm_portal_grant", "sys_audit_log", "evt_outbox");
    private static final Pattern CREATE = Pattern.compile("CREATE TABLE (\\w+) \\(");

    private ClaimSchema() {}

    static synchronized void migrate(Connection connection, boolean mysql) throws Exception {
        try (Statement run = connection.createStatement()) {
            String baseline = Files.readString(BASELINE).replace("\r\n", "\n");
            String migration = Files.readString(MIGRATION).replace("\r\n", "\n");
            String outputMigration = Files.readString(OUTPUT_MIGRATION).replace("\r\n", "\n");
            if (mysql) {
                String database = connection.getMetaData().getURL();
                if (MIGRATED.contains(database)) return;
                String schema = connection.getCatalog();
                if (schema == null || !schema.startsWith("c108_test_")
                        || !connection.getMetaData().getURL().startsWith("jdbc:mysql://127.0.0.1:")) {
                    throw new IllegalArgumentException("MySQL 测试仅接受本机空库 c108_test_*");
                }
                try (var existing = run.executeQuery("SHOW TABLES")) {
                    if (existing.next()) {
                        throw new IllegalArgumentException("MySQL 验证需要全新的空库");
                    }
                }
                execute(run, baseline);
                execute(run, migration);
                execute(run, outputMigration);
                MIGRATED.add(database);
                return;
            }
            try (var reused = run.executeQuery(
                    "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME='CLM_CLAIM_REQUEST'")) {
                if (reused.next() && reused.getInt(1) > 0) {
                    return;
                }
            }
            for (String sql : statements(baseline)) {
                var name = CREATE.matcher(sql);
                if (name.find() && TABLES.contains(name.group(1))) {
                    run.execute(h2(sql));
                }
            }
            execute(run, h2(migration).replace(
                    ",\n  ADD KEY idx_clm_material_object_key (object_key)",
                    ";\nCREATE INDEX idx_clm_material_object_key ON clm_claim_material (object_key)"));
            run.execute("CREATE ALIAS RELEASE_LOCK FOR 'com.asp.scholar.ClaimSchema.fixtureRelease'");
            run.execute("CREATE ALIAS GET_LOCK FOR 'com.asp.scholar.ClaimSchema.fixtureLock'");
            execute(run, h2(outputMigration).replace(
                    "MODIFY COLUMN principal_id BIGINT UNSIGNED NULL COMMENT '历史已匹配项目负责人'",
                    "ALTER COLUMN principal_id DROP NOT NULL"));
        }
    }

    private static String h2(String sql) {
        return sql.replaceAll("(?m) ENGINE=InnoDB(?: COMMENT='[^']*')?", "")
                .replaceAll(" CHARACTER SET \\w+ COLLATE \\w+", "")
                .replace(") STORED", ")")
                .replace("IF(revoked_at IS NULL, 1, NULL)", "CASE WHEN revoked_at IS NULL THEN 1 ELSE NULL END")
                .replace(" JSON ", " TEXT ");
    }

    /** MySQL 专属命名锁由真实 MySQL 场景验证，H2 保留账号、队列及资格行锁。 */
    public static int fixtureLock(String key, int timeout) {
        return 1;
    }

    public static int fixtureRelease(String key) {
        return 1;
    }

    private static String[] statements(String script) {
        return script.replaceFirst("^\uFEFF", "").replaceAll("(?m)^--.*$", "").trim().split(";\\s*(?:\\R|$)");
    }

    private static void execute(Statement statement, String script) throws SQLException {
        for (String sql : statements(script)) {
            if (!sql.isBlank()) {
                statement.execute(sql);
            }
        }
    }
}
