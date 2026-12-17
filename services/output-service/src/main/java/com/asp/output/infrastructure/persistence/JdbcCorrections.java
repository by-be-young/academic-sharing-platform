package com.asp.output.infrastructure.persistence;

import com.asp.commons.web.ApiException;
import com.asp.output.application.CorrectionStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.HexFormat;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 纠错受理单写入；匿名提交允许 submitter 为空，成果不存在时不落单。 */
@Repository
class JdbcCorrections implements CorrectionStore {
    private static final BigInteger MAX_ID = new BigInteger("18446744073709551615");
    private static final SecureRandom IDS = new SecureRandom();
    private static final String IDEMPOTENCY_PREFIX = "correctionIdempotency=";

    private final String url;
    private final Properties connection = new Properties();
    private final ObjectMapper json;

    JdbcCorrections(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                    @Value("${asp.mysql.password}") String password, ObjectMapper json) {
        this.url = url;
        this.json = json;
        connection.setProperty("user", user);
        connection.setProperty("password", password);
        connection.setProperty("connectTimeout", "2000");
        connection.setProperty("socketTimeout", "3000");
    }

    @Override
    public Receipt submit(String outputId, String accountId, String description, List<String> sources,
                          String trace, String idempotencyKey) {
        BigDecimal id = parseId(outputId);
        String scopeHash = digest((accountId == null ? "anonymous" : accountId) + "|output-correction|"
                + outputId + "|" + idempotencyKey);
        String payloadHash = digest(write(List.of(description, sources)));
        try (Connection c = DriverManager.getConnection(url, connection)) {
            acquire(c, scopeHash);
            try {
                c.setAutoCommit(false);
                Receipt replay = replay(c, outputId, scopeHash, payloadHash);
                if (replay != null) {
                    c.commit();
                    return replay;
                }
                try (var command = c.prepareStatement(
                        "SELECT 1 FROM out_output WHERE id=? AND deleted=0 AND merged_into IS NULL")) {
                    command.setBigDecimal(1, id);
                    try (var row = command.executeQuery()) {
                        if (!row.next()) {
                            throw ApiException.notFound("成果不存在");
                        }
                    }
                }
                long correctionId = IDS.nextLong(1, Long.MAX_VALUE);
                try (var command = c.prepareStatement("""
                        INSERT INTO out_correction(id,output_id,submitter_id,description,source_references,status)
                        VALUES(?,?,?,?,?,'submitted')
                        """)) {
                    command.setBigDecimal(1, new BigDecimal(correctionId));
                    command.setBigDecimal(2, id);
                    if (accountId == null) {
                        command.setNull(3, Types.BIGINT);
                    } else {
                        command.setBigDecimal(3, new BigDecimal(accountId));
                    }
                    command.setString(4, description);
                    command.setString(5, write(sources));
                    command.executeUpdate();
                }
                audit(c, trace, accountId, correctionId, outputId,
                        IDEMPOTENCY_PREFIX + scopeHash + ":" + payloadHash + ":" + correctionId);
                c.commit();
                return new Receipt(Long.toString(correctionId), "submitted");
            } catch (RuntimeException failure) {
                c.rollback();
                throw failure;
            } catch (SQLException failure) {
                c.rollback();
                throw map(failure);
            } finally {
                release(c, scopeHash);
            }
        } catch (SQLException failure) {
            throw map(failure);
        }
    }

    private void audit(Connection c, String trace, String accountId, long correctionId, String outputId, String detail)
            throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                                          detail,before_value,after_value,result)
                VALUES(?,?,?,?, 'output.correction.submit', 'output', ?, ?, NULL, NULL, 'success')
                """)) {
            command.setBigDecimal(1, new BigDecimal(IDS.nextLong(1, Long.MAX_VALUE)));
            command.setString(2, trace == null ? "unspecified" : trace);
            if (accountId == null) {
                command.setString(3, "system");
                command.setNull(4, Types.BIGINT);
            } else {
                command.setString(3, "account");
                command.setBigDecimal(4, new BigDecimal(accountId));
            }
            command.setString(5, outputId);
            command.setString(6, "correction=" + correctionId + "; " + detail);
            command.executeUpdate();
        }
    }

    /** 同一数据库内用连接级锁串行化同一请求，再从事务审计记录恢复首次回执。 */
    private static void acquire(Connection c, String lockName) throws SQLException {
        try (var command = c.prepareStatement("SELECT GET_LOCK(?,10)")) {
            command.setString(1, lockName);
            try (var row = command.executeQuery()) {
                if (!row.next() || row.getInt(1) != 1) {
                    throw new ApiException(503, "纠错受理暂不可用");
                }
            }
        }
    }

    private static void release(Connection c, String lockName) throws SQLException {
        try (var command = c.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            command.setString(1, lockName);
            command.executeQuery().close();
        }
    }

    private static Receipt replay(Connection c, String outputId, String scopeHash, String payloadHash)
            throws SQLException {
        String prefix = IDEMPOTENCY_PREFIX + scopeHash + ":";
        try (var command = c.prepareStatement("""
                SELECT detail FROM sys_audit_log
                 WHERE action='output.correction.submit' AND object_type='output' AND object_id=?
                   AND detail LIKE ? ORDER BY created_at DESC LIMIT 1
                """)) {
            command.setString(1, outputId);
            // 审计说明在幂等标记前保留 correction 编号，不能只按行首匹配。
            command.setString(2, "%" + prefix + "%");
            try (ResultSet row = command.executeQuery()) {
                if (!row.next()) {
                    return null;
                }
                String detail = row.getString(1);
                int marker = detail.indexOf(prefix);
                String[] values = marker < 0 ? new String[0]
                        : detail.substring(marker + prefix.length()).split(":", 3);
                if (values.length != 2 || !values[0].equals(payloadHash)) {
                    throw new CorrectionStore.IdempotencyConflict();
                }
                return new Receipt(values[1], "submitted");
            }
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static BigDecimal parseId(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,19}") || new BigInteger(value).compareTo(MAX_ID) > 0) {
            throw ApiException.notFound("成果不存在");
        }
        return new BigDecimal(value);
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 不可用", impossible);
        }
    }

    private static ApiException map(SQLException failure) {
        if ("23000".equals(failure.getSQLState())) {
            return new ApiException(409, "纠错受理冲突");
        }
        return new ApiException(503, "纠错受理暂不可用");
    }
}
