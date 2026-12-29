package com.asp.output.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.output.domain.OutputRead;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** SQL 注入回归：恶意标识与纠错文本只按字面值处理，不改变查询语义或表结构。 */
public class SqlInjectionRegressionTest {
    private static final List<String> PAYLOADS = List.of(
            "101' OR '1'='1",
            "101 OR 1=1",
            "101; DROP TABLE out_output;--",
            "101' UNION SELECT id,title FROM out_output--",
            "101/**/OR/**/1=1",
            "0x313031",
            "101' AND SLEEP(5)--");
    private static final Set<String> TABLES = Set.of("sch_scholar", "sch_institution", "col_source", "out_output",
            "out_paper", "out_patent", "out_project", "out_award", "out_award_recipient", "out_award_output",
            "out_output_author", "out_output_author_institution", "out_source_ref",
            "out_source_record", "out_output_source");
    private static final Pattern CREATE = Pattern.compile("CREATE TABLE (\\w+) \\(");
    private static final String URL = "jdbc:h2:mem:sqli_regression_reader;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
    private static JdbcOutputs reader;

    @BeforeAll
    static void prepare() throws Exception {
        String baseline = Files.readString(Path.of("../../infra/db/migration/V1__baseline.sql"));
        try (var connection = DriverManager.getConnection(URL, "sa", "");
             var statement = connection.createStatement()) {
            for (String sql : statements(baseline)) {
                var table = CREATE.matcher(sql.trim());
                if (table.find() && TABLES.contains(table.group(1))) statement.execute(h2(sql));
            }
            String migration = Files.readString(Path.of("db/migration/V3__portal_output_fields.sql"));
            for (String sql : statements(migration)) {
                if (!sql.isBlank()) {
                    statement.execute(h2(sql).replace(
                            "MODIFY COLUMN principal_id BIGINT UNSIGNED NULL COMMENT '历史已匹配项目负责人'",
                            "ALTER COLUMN principal_id DROP NOT NULL"));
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
        reader = new JdbcOutputs(URL, "sa", "", new ObjectMapper());
    }

    @Test
    void maliciousOutputIdsAreRejectedWithoutLeakingOrChangingFacts() throws Exception {
        assertEquals("专利标题", reader.detail("101").core().head().title());
        for (String payload : PAYLOADS) {
            assertThrows(OutputRead.Missing.class, () -> reader.detail(payload), payload);
            assertThrows(OutputRead.Missing.class, () -> reader.related(payload), payload);
            assertThrows(OutputRead.Missing.class, () -> reader.relatedCandidates(payload), payload);
            assertThrows(OutputRead.Missing.class, () -> reader.sources(payload), payload);
            assertThrows(OutputRead.Missing.class, () -> reader.relatedByIds(payload, List.of("101")), payload);
            assertTrue(reader.relatedByIds("101", List.of(payload)).isEmpty(), payload);
        }
        var found = reader.relatedByIds("101", List.of("103", "' OR '1'='1", "101 OR 1=1", "101; DROP TABLE out_output;--"));
        assertEquals(List.of("103"), found.stream().map(core -> core.head().id()).toList());
        assertEquals(3, scalar(URL, "SELECT COUNT(*) FROM out_output"));
        assertEquals("专利标题", reader.detail("101").core().head().title());
    }

    @Test
    void correctionPayloadStoredLiterallyAndSchemaSurvives() throws Exception {
        String url = "jdbc:h2:mem:sqli_regression_corr_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE ALIAS GET_LOCK FOR 'com.asp.output.infrastructure.persistence.SqlInjectionRegressionTest.acquire'");
            statement.execute("CREATE ALIAS RELEASE_LOCK FOR 'com.asp.output.infrastructure.persistence.SqlInjectionRegressionTest.release'");
            statement.execute("CREATE TABLE out_output(id BIGINT PRIMARY KEY,deleted BOOLEAN,merged_into BIGINT)");
            statement.execute("INSERT INTO out_output VALUES(1,FALSE,NULL)");
            statement.execute("""
                    CREATE TABLE out_correction(id BIGINT PRIMARY KEY,output_id BIGINT,submitter_id BIGINT,
                        description TEXT,source_references TEXT,status VARCHAR(32))
                    """);
            statement.execute("""
                    CREATE TABLE sys_audit_log(id BIGINT PRIMARY KEY,trace_id VARCHAR(64),
                        actor_type VARCHAR(32),actor_id BIGINT,action VARCHAR(64),object_type VARCHAR(64),
                        object_id VARCHAR(128),detail TEXT,before_value TEXT,after_value TEXT,result VARCHAR(32),
                        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                    """);
        }
        var store = new JdbcCorrections(url, "sa", "", new ObjectMapper());
        String description = "标题有误'); DROP TABLE out_output; --";
        String source = "https://example.org/?id=1' OR '1'='1";
        var receipt = store.submit("1", null, description, List.of(source), "trace-sqli", "key-sqli");
        assertEquals("submitted", receipt.status());
        var replay = store.submit("1", null, description, List.of(source), "trace-sqli-2", "key-sqli");
        assertEquals(receipt, replay);
        var badOutput = assertThrows(ApiException.class,
                () -> store.submit("1 OR 1=1", null, "x", List.of(), "trace-bad", "key-bad"));
        assertEquals(404, badOutput.status());

        try (var connection = DriverManager.getConnection(url, "sa", "");
             var query = connection.prepareStatement("SELECT description,source_references FROM out_correction")) {
            try (var rows = query.executeQuery()) {
                assertTrue(rows.next());
                assertEquals(description, rows.getString(1));
                assertTrue(rows.getString(2).contains("OR '1'='1"));
                assertFalse(rows.next());
            }
        }
        assertEquals(1, scalar(url, "SELECT COUNT(*) FROM out_output"));
        assertEquals(1, scalar(url, "SELECT COUNT(*) FROM out_correction"));
        assertEquals(1, scalar(url, "SELECT COUNT(*) FROM sys_audit_log"));
    }

    private static int scalar(String url, String sql) throws Exception {
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            rows.next();
            return rows.getInt(1);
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

    public static int acquire(String name, int timeout) { return 1; }
    public static int release(String name) { return 1; }
}