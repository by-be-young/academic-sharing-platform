package com.asp.admin.infrastructure;

import com.asp.admin.application.AdminPorts.Store;
import com.asp.admin.application.AdminState;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;
import java.util.function.Function;

/**
 * 关系库快照存储：整份管理状态存一行，行锁保证多实例下同一时刻只有一个写入者。
 * 与文件存储并存，由 ASP_ADMIN_JDBC_URL 选择；表结构由构造时幂等建立。
 */
public final class JdbcStore implements Store {
    private static final String KEY = "governance";
    private static final String DDL = """
            CREATE TABLE IF NOT EXISTS adm_governance_state (
              state_key VARCHAR(64) PRIMARY KEY,
              payload LONGTEXT NOT NULL,
              version BIGINT NOT NULL DEFAULT 0,
              updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
            )
            """;

    private final String url;
    private final Properties config = new Properties();
    private final ObjectMapper json;

    public JdbcStore(String url, String user, String password, ObjectMapper json) {
        this.url = url;
        this.json = json;
        config.setProperty("user", user);
        config.setProperty("password", password);
        config.setProperty("connectTimeout", "2000");
        config.setProperty("socketTimeout", "5000");
        try (Connection connection = connect(); var statement = connection.createStatement()) {
            statement.execute(DDL);
        } catch (SQLException failure) {
            throw unavailable(failure);
        }
    }

    @Override
    public <T> T transact(Function<AdminState, T> work) {
        try (Connection connection = connect()) {
            connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            connection.setAutoCommit(false);
            try {
                lock(connection);
                AdminState state = read(connection);
                T result = work.apply(state);
                write(connection, state);
                connection.commit();
                return result;
            } catch (RuntimeException | SQLException failure) {
                connection.rollback();
                throw failure;
            }
        } catch (SQLException failure) {
            throw unavailable(failure);
        }
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, config);
    }

    private void lock(Connection connection) throws SQLException {
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO adm_governance_state(state_key,payload,version) VALUES(?, '{}', 0) "
                        + "ON DUPLICATE KEY UPDATE state_key=state_key")) {
            insert.setString(1, KEY);
            insert.executeUpdate();
        }
        try (PreparedStatement select = connection.prepareStatement(
                "SELECT state_key FROM adm_governance_state WHERE state_key=? FOR UPDATE")) {
            select.setString(1, KEY);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    throw new SQLException("治理状态行缺失");
                }
            }
        }
    }

    private AdminState read(Connection connection) throws SQLException {
        try (PreparedStatement select = connection.prepareStatement(
                "SELECT payload FROM adm_governance_state WHERE state_key=?")) {
            select.setString(1, KEY);
            try (ResultSet row = select.executeQuery()) {
                if (!row.next()) {
                    return new AdminState();
                }
                String payload = row.getString(1);
                if (payload == null || payload.isBlank() || "{}".equals(payload.trim())) {
                    return new AdminState();
                }
                try {
                    return json.readValue(payload, AdminState.class);
                } catch (Exception corrupt) {
                    throw new AdminProblem(50301, "管理状态无法读取");
                }
            }
        }
    }

    private void write(Connection connection, AdminState state) throws SQLException {
        String payload;
        try {
            payload = json.writeValueAsString(state);
        } catch (Exception invalid) {
            throw new AdminProblem(50301, "管理状态无法保存");
        }
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE adm_governance_state SET payload=?, version=version+1, updated_at=CURRENT_TIMESTAMP(6) "
                        + "WHERE state_key=?")) {
            update.setString(1, payload);
            update.setString(2, KEY);
            update.executeUpdate();
        }
    }

    private static AdminProblem unavailable(SQLException failure) {
        if ("40001".equals(failure.getSQLState()) || failure.getErrorCode() == 1205) {
            return new AdminProblem(50301, "事务暂不可用，请重试");
        }
        return new AdminProblem(50301, "管理存储不可用");
    }
}