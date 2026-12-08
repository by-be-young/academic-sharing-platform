package com.asp.scholar.infrastructure.persistence;

import com.asp.scholar.application.ClaimPorts.Database;
import com.asp.scholar.application.ClaimPorts.Session;
import com.asp.scholar.domain.ClaimProblem;
import com.asp.scholar.infrastructure.PrivateCipher;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;
import java.util.function.Function;

/** 显式事务保证状态、审核、资格、幂等记录和审计共同提交。 */
public final class JdbcClaimDatabase implements Database {
    private static final Logger LOG = LoggerFactory.getLogger(JdbcClaimDatabase.class);
    private final String url;
    private final Properties config = new Properties();
    private final ObjectMapper json;
    private final PrivateCipher cipher;

    public JdbcClaimDatabase(String url, String user, String password, ObjectMapper json, PrivateCipher cipher) {
        this.url = url;
        this.json = json;
        this.cipher = cipher;
        config.setProperty("user", user);
        config.setProperty("password", password);
        config.setProperty("connectTimeout", "2000");
        config.setProperty("socketTimeout", "5000");
    }

    @Override
    public <T> T transact(Function<Session,T> work) {
        try (Connection connection = DriverManager.getConnection(url, config)) {
            // 竞争请求拿到行锁后重新读取最新的队列、版本与资格。
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            try {
                T result = work.apply(new JdbcClaimSession(connection, json, cipher));
                connection.commit();
                return result;
            } catch (RuntimeException | SQLException failure) {
                connection.rollback();
                throw failure;
            }
            // 连接关闭时，MySQL 同时释放本次请求取得的连接级幂等锁。
        } catch (SQLException failure) {
            throw unavailable(failure);
        }
    }

    static ClaimProblem unavailable(SQLException failure) {
        LOG.warn("认领数据库操作失败 sqlState={} vendorCode={}", failure.getSQLState(), failure.getErrorCode());
        if ("40001".equals(failure.getSQLState()) || failure.getErrorCode() == 1205) {
            return new ClaimProblem(50301, "事务暂不可用，请重试");
        }
        return new ClaimProblem(50301, "认领数据库不可用");
    }
}
