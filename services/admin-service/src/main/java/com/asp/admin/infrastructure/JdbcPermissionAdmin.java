package com.asp.admin.infrastructure;

import static com.asp.admin.domain.AdminProblem.require;

import com.asp.admin.application.PermissionAdmin;
import com.asp.admin.domain.Models.PermissionReceipt;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Map;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/** 使用认证域角色表落地权限变更；每类权限使用独立角色，撤销不会误伤其他权限。 */
@Repository
class JdbcPermissionAdmin implements PermissionAdmin {
    private static final SecureRandom IDS = new SecureRandom();
    private final String url;
    private final Properties connection = new Properties();
    private final ObjectMapper json;

    JdbcPermissionAdmin(@Value("${asp.mysql.url}") String url, @Value("${asp.mysql.user}") String user,
                        @Value("${asp.mysql.password}") String password, ObjectMapper json) {
        this.url = url;
        this.json = json;
        connection.setProperty("user", user);
        connection.setProperty("password", password);
        connection.setProperty("connectTimeout", "2000");
        connection.setProperty("socketTimeout", "3000");
    }

    @Override
    public PermissionReceipt change(String actorId, String accountId, String permission, boolean grant,
                                    String reason, String trace) {
        try (Connection c = DriverManager.getConnection(url, connection)) {
            c.setAutoCommit(false);
            try {
                require(exists(c, "SELECT 1 FROM sys_user WHERE id=?", accountId), 40401, "账号不存在");
                long roleId = ensureRole(c, permission);
                if (grant) {
                    grant(c, actorId, accountId, roleId);
                } else {
                    revoke(c, accountId, permission);
                }
                audit(c, trace, actorId, accountId, permission, grant, reason);
                c.commit();
                return new PermissionReceipt(accountId, permission, grant);
            } catch (RuntimeException failure) {
                c.rollback();
                throw failure;
            } catch (SQLException failure) {
                c.rollback();
                throw new com.asp.admin.domain.AdminProblem(50301, "权限配置暂不可用");
            }
        } catch (SQLException failure) {
            throw new com.asp.admin.domain.AdminProblem(50301, "权限配置暂不可用");
        }
    }

    private static boolean exists(Connection c, String sql, String id) throws SQLException {
        try (var command = c.prepareStatement(sql)) {
            command.setBigDecimal(1, new BigDecimal(id));
            try (var row = command.executeQuery()) {
                return row.next();
            }
        }
    }

    private long ensureRole(Connection c, String permission) throws SQLException {
        try (var command = c.prepareStatement("SELECT id FROM sys_role WHERE code=?")) {
            command.setString(1, "permission:" + permission);
            try (var row = command.executeQuery()) {
                if (row.next()) {
                    long id = row.getLong(1);
                    ensurePermission(c, id, permission);
                    return id;
                }
            }
        }
        long id = IDS.nextLong(1, Long.MAX_VALUE);
        try (var command = c.prepareStatement("""
                INSERT INTO sys_role(id,code,name,builtin) VALUES(?,?,?,FALSE)
                """)) {
            command.setBigDecimal(1, new BigDecimal(id));
            command.setString(2, "permission:" + permission);
            command.setString(3, "权限：" + permission);
            command.executeUpdate();
        }
        ensurePermission(c, id, permission);
        return id;
    }

    private static void ensurePermission(Connection c, long roleId, String permission) throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT IGNORE INTO sys_role_permission(role_id,permission_code) VALUES(?,?)
                """)) {
            command.setBigDecimal(1, new BigDecimal(roleId));
            command.setString(2, permission);
            command.executeUpdate();
        }
    }

    private static void grant(Connection c, String actorId, String accountId, long roleId) throws SQLException {
        try (var command = c.prepareStatement("""
                SELECT 1 FROM sys_user_role WHERE account_id=? AND role_id=? AND revoked_at IS NULL LIMIT 1
                """)) {
            command.setBigDecimal(1, new BigDecimal(accountId));
            command.setBigDecimal(2, new BigDecimal(roleId));
            try (var row = command.executeQuery()) {
                if (row.next()) {
                    return;
                }
            }
        }
        try (var command = c.prepareStatement("""
                INSERT INTO sys_user_role(id,account_id,role_id,granted_by,granted_at)
                VALUES(?,?,?,?,UTC_TIMESTAMP(6))
                """)) {
            command.setBigDecimal(1, new BigDecimal(IDS.nextLong(1, Long.MAX_VALUE)));
            command.setBigDecimal(2, new BigDecimal(accountId));
            command.setBigDecimal(3, new BigDecimal(roleId));
            command.setBigDecimal(4, new BigDecimal(actorId));
            command.executeUpdate();
        }
    }

    private static void revoke(Connection c, String accountId, String permission) throws SQLException {
        try (var command = c.prepareStatement("""
                UPDATE sys_user_role ur JOIN sys_role_permission rp ON rp.role_id=ur.role_id
                   SET ur.revoked_at=UTC_TIMESTAMP(6)
                 WHERE ur.account_id=? AND rp.permission_code=? AND ur.revoked_at IS NULL
                """)) {
            command.setBigDecimal(1, new BigDecimal(accountId));
            command.setString(2, permission);
            command.executeUpdate();
        }
    }

    private void audit(Connection c, String trace, String actorId, String accountId, String permission,
                       boolean grant, String reason) throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                                          detail,before_value,after_value,result)
                VALUES(?,?,'account',?,?,?,?,?,?,?,'success')
                """)) {
            command.setBigDecimal(1, new BigDecimal(IDS.nextLong(1, Long.MAX_VALUE)));
            command.setString(2, trace == null ? "unspecified" : trace);
            command.setBigDecimal(3, new BigDecimal(actorId));
            command.setString(4, grant ? "permission.grant" : "permission.revoke");
            command.setString(5, "account");
            command.setString(6, accountId);
            command.setString(7, reason);
            command.setString(8, write(Map.of("permission", permission, "granted", !grant)));
            command.setString(9, write(Map.of("permission", permission, "granted", grant)));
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
}