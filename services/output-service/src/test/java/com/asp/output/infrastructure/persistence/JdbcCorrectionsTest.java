package com.asp.output.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.*;

import com.asp.commons.web.ApiException;
import com.asp.output.application.CorrectionStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** 用隔离 H2 库验证真实 JDBC 受理、审计回执恢复和事务回滚；锁并发仍由 MySQL 联调验收。 */
public class JdbcCorrectionsTest {
    private String url;
    private JdbcCorrections store;

    @BeforeEach
    void prepare() throws Exception {
        url = "jdbc:h2:mem:corrections_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement()) {
            statement.execute("CREATE ALIAS GET_LOCK FOR 'com.asp.output.infrastructure.persistence.JdbcCorrectionsTest.acquire'");
            statement.execute("CREATE ALIAS RELEASE_LOCK FOR 'com.asp.output.infrastructure.persistence.JdbcCorrectionsTest.release'");
            statement.execute("CREATE TABLE out_output(id BIGINT PRIMARY KEY,deleted BOOLEAN,merged_into BIGINT)");
            statement.execute("INSERT INTO out_output VALUES(1,FALSE,NULL)");
            statement.execute("""
                    CREATE TABLE out_correction(id BIGINT PRIMARY KEY,output_id BIGINT,submitter_id BIGINT,
                        description TEXT,source_references TEXT,status VARCHAR(32))
                    """);
            statement.execute("""
                    CREATE TABLE sys_audit_log(id BIGINT PRIMARY KEY,trace_id VARCHAR(64) CHECK (LENGTH(trace_id)<16),
                        actor_type VARCHAR(32),actor_id BIGINT,action VARCHAR(64),object_type VARCHAR(64),
                        object_id VARCHAR(128),detail TEXT,before_value TEXT,after_value TEXT,result VARCHAR(32),
                        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                    """);
        }
        store = new JdbcCorrections(url, "sa", "", new ObjectMapper());
    }

    @Test
    void replaysReceiptAndRejectsDifferentPayloadWithoutWritingAgain() throws Exception {
        var first = store.submit("1", null, "标题有误", List.of("https://example.org/a"), "trace-1", "key-1");
        var replay = store.submit("1", null, "标题有误", List.of("https://example.org/a"), "trace-2", "key-1");
        assertEquals(first, replay);
        assertThrows(CorrectionStore.IdempotencyConflict.class,
                () -> store.submit("1", null, "不同说明", List.of(), "trace-3", "key-1"));
        assertEquals(1, count("out_correction"));
        assertEquals(1, count("sys_audit_log"));
    }

    @Test
    void auditFailureRollsBackCorrectionAndAllowsRetry() throws Exception {
        assertThrows(ApiException.class,
                () -> store.submit("1", null, "标题有误", List.of(), "trace-exceeding-limit", "key-2"));
        assertEquals(0, count("out_correction"));
        assertEquals(0, count("sys_audit_log"));
        assertEquals("submitted", store.submit("1", null, "标题有误", List.of(), "retry", "key-2").status());
        assertEquals(1, count("out_correction"));
    }

    @Test
    void missingOutputDoesNotCreateReceipt() throws Exception {
        var failure = assertThrows(ApiException.class,
                () -> store.submit("2", null, "标题有误", List.of(), "trace", "key-3"));
        assertEquals(404, failure.status());
        assertEquals(0, count("out_correction"));
        assertEquals(0, count("sys_audit_log"));
    }

    private int count(String table) throws Exception {
        try (var connection = DriverManager.getConnection(url, "sa", "");
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rows.next();
            return rows.getInt(1);
        }
    }

    /** H2 只替代锁函数，测试不声称验证 MySQL 连接级锁的并发语义。 */
    public static int acquire(String name, int timeout) { return 1; }
    public static int release(String name) { return 1; }
}
