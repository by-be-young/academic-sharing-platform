package com.asp.output.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Verifies the contract extensions through the production JDBC query mapping. */
class JdbcOutputsTest {
    private static final String URL = "jdbc:h2:mem:output_read;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    private static final Set<String> TABLES = Set.of("sch_scholar", "sch_institution", "col_source", "out_output",
            "out_paper", "out_patent", "out_project", "out_award", "out_award_recipient", "out_award_output",
            "out_output_author", "out_output_author_institution", "out_source_ref",
            "out_source_record", "out_output_source");
    private static final Pattern CREATE = Pattern.compile("CREATE TABLE (\\w+) \\(");

    @BeforeAll
    static void schemaAndFacts() throws Exception {
        prepare(URL, "sa", "", false);
    }

    @Test
    void readsMaintainedExtensionNamesPrecisionAndCommonTextFromMySqlSchema() {
        var reader = new JdbcOutputs(URL, "sa", "", new ObjectMapper());
        verify(reader);
    }

    @Test
    void readsMaintainedFieldsThroughTheRealMysqlDriverWhenConfigured() throws Exception {
        String mysqlUrl = System.getenv("ASP_C108_TEST_MYSQL_URL");
        Assumptions.assumeTrue(mysqlUrl != null, "optional real MySQL reader verification");
        String database = mysqlUrl.substring(0, mysqlUrl.indexOf('?') < 0 ? mysqlUrl.length() : mysqlUrl.indexOf('?'));
        Assumptions.assumeTrue(database.startsWith("jdbc:mysql://127.0.0.1:")
                && database.contains("/c108_test_"), "MySQL reader verification requires a local isolated c108_test_* schema");
        String username = System.getenv("ASP_C108_TEST_MYSQL_USER");
        String password = System.getenv().getOrDefault("ASP_C108_TEST_MYSQL_PASSWORD", "");
        try (var connection = DriverManager.getConnection(mysqlUrl, username, password);
             var statement = connection.createStatement();
             var tables = statement.executeQuery("SHOW TABLES")) {
            assertFalse(tables.next(), "MySQL reader verification requires a fresh empty schema");
        }
        prepare(mysqlUrl, username, password, true);
        verify(new JdbcOutputs(mysqlUrl, username, password, new ObjectMapper()));
    }

    private static void verify(JdbcOutputs reader) {

        var patent = reader.detail("101");
        assertEquals(List.of("未建档发明人", "已建档作者"), patent.extension().get("inventors"));
        assertEquals("2025-06", patent.extension().get("grantValue"), patent.extension().toString());
        assertEquals("month", patent.extension().get("grantPrecision"));
        assertEquals("共同摘要", patent.extension().get("abstract"));
        assertEquals(List.of("专属关键词"), patent.extension().get("keywords"));
        assertEquals(List.of("11"), patent.core().signatures().stream().map(signature -> signature.scholarId()).toList());

        var project = reader.detail("102");
        assertEquals("未建档负责人", project.extension().get("principalName"));
        assertNull(project.extension().get("principalId"));
        assertEquals("项目摘要", project.extension().get("abstract"));

        var award = reader.detail("103");
        assertEquals("2023", award.extension().get("awardYear"));
        assertEquals(List.of("获奖者乙", "获奖者甲"), award.recipients());
    }

    private static void prepare(String url, String username, String password, boolean mysql) throws Exception {
        String baseline = Files.readString(Path.of("../../infra/db/migration/V1__baseline.sql"));
        try (var connection = DriverManager.getConnection(url, username, password);
             var statement = connection.createStatement()) {
            for (String sql : statements(baseline)) {
                var table = CREATE.matcher(sql.trim());
                if (table.find() && TABLES.contains(table.group(1))) {
                    statement.execute(mysql ? sql : h2(sql));
                }
            }
            String migration = Files.readString(Path.of("db/migration/V3__portal_output_fields.sql"));
            for (String sql : statements(migration)) {
                if (!sql.isBlank()) {
                    String statementSql = mysql ? sql : h2(sql).replace(
                            "MODIFY COLUMN principal_id BIGINT UNSIGNED NULL COMMENT '历史已匹配项目负责人'",
                            "ALTER COLUMN principal_id DROP NOT NULL");
                    statement.execute(statementSql);
                }
            }
            statement.execute("CREATE TABLE out_output_field (output_id BIGINT, field_id BIGINT, is_primary BOOLEAN)");
            statement.executeUpdate("INSERT INTO sch_scholar(id,display_name,name_norm) VALUES(11,'已建档作者','已建档作者')");
            statement.executeUpdate("""
                    INSERT INTO out_output(id,output_type,title,related_year,related_month,date_precision,is_public,version,
                                           abstract_text,keywords)
                    VALUES (101,'patent','专利标题',2025,6,'month',TRUE,1,'共同摘要','["专属关键词"]'),
                           (102,'project','项目标题',2025,NULL,'year',TRUE,1,'项目摘要','["项目词"]'),
                           (103,'award','奖励标题',2025,NULL,'year',TRUE,1,'奖励摘要','["奖励词"]')
                    """);
            statement.executeUpdate("""
                    INSERT INTO out_patent(output_id,output_type,patent_no,applicants,application_date,grant_date,
                                           legal_status,inventor_names,grant_date_value,grant_date_precision)
                    VALUES (101,'patent','CN-101','["申请主体"]',NULL,NULL,'有效','["未建档发明人","已建档作者"]','2025-06','month')
                    """);
            statement.executeUpdate("""
                    INSERT INTO out_project(output_id,output_type,project_no,principal_id,institution_id,category,starts_on,ends_on,principal_name)
                    VALUES (102,'project','P-102',NULL,NULL,'基础研究',NULL,NULL,'未建档负责人')
                    """);
            statement.executeUpdate("""
                    INSERT INTO out_award(output_id,output_type,award_name,award_level,institution_id,award_year,award_year_set)
                    VALUES (103,'award','测试奖','一等奖',NULL,2023,TRUE)
                    """);
            statement.executeUpdate("""
                    INSERT INTO out_award_recipient(id,award_id,scholar_id,recipient_name,recipient_order)
                    VALUES (301,103,NULL,'获奖者乙',1),(302,103,NULL,'获奖者甲',2)
                    """);
            statement.executeUpdate("INSERT INTO out_output_author(id,output_id,scholar_id,author_order) VALUES(201,101,11,1)");
        }
    }

    private static String h2(String sql) {
        return sql.replaceAll("(?m) ENGINE=InnoDB(?: COMMENT='[^']*')?", "")
                .replaceAll(" CHARACTER SET \\w+ COLLATE \\w+", "")
                .replace(") STORED", ")")
                .replace("IF(revoked_at IS NULL, 1, NULL)", "CASE WHEN revoked_at IS NULL THEN 1 ELSE NULL END")
                .replace(" JSON ", " TEXT ");
    }

    private static String[] statements(String script) {
        return script.replaceFirst("^\\uFEFF", "").replaceAll("(?m)^--.*$", "").trim().split(";\\s*(?:\\R|$)");
    }
}
