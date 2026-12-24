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
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import com.asp.admin.domain.Models.Audit;

/** 使用认证域角色表落地权限变更；每类权限使用独立角色，撤销不会误伤其他权限。 */
@Repository
class JdbcPermissionAdmin implements PermissionAdmin, com.asp.admin.application.AdminPorts.PermissionAudits {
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
    public Result change(String actorId, String accountId, String permission, boolean grant,
                                    String reason, String trace) {
        try (Connection c = DriverManager.getConnection(url, connection)) {
            c.setAutoCommit(false);
            try {
                require(exists(c, "SELECT 1 FROM sys_user WHERE id=? FOR UPDATE", accountId), 40401, "账号不存在");
                boolean before = active(c, accountId, permission);
                if (grant && !before) {
                    long roleId = ensureRole(c, permission);
                    grant(c, actorId, accountId, roleId);
                } else if (!grant && before) {
                    revoke(c, actorId, accountId, permission);
                }
                require(active(c, accountId, permission) == grant, 40901, "权限状态不一致");
                String auditId = audit(c, trace, actorId, accountId, permission, grant, before);
                c.commit();
                return new Result(new PermissionReceipt(accountId, permission, grant), before, auditId);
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
                VALUES(?,?,?,?,CURRENT_TIMESTAMP(6))
                """)) {
            command.setBigDecimal(1, new BigDecimal(IDS.nextLong(1, Long.MAX_VALUE)));
            command.setBigDecimal(2, new BigDecimal(accountId));
            command.setBigDecimal(3, new BigDecimal(roleId));
            command.setBigDecimal(4, new BigDecimal(actorId));
            command.executeUpdate();
        }
    }

    private static boolean active(Connection c, String account, String code) throws SQLException {
        try (var q = c.prepareStatement("""
                SELECT 1 FROM sys_user_role u JOIN sys_role_permission p ON p.role_id=u.role_id
                WHERE u.account_id=? AND p.permission_code=? AND u.revoked_at IS NULL
                """)) {
            q.setBigDecimal(1, new BigDecimal(account));
            q.setString(2, code);
            try (var rows = q.executeQuery()) { return rows.next(); }
        }
    }

    /** 将复合角色中的其他权限保留为独立授权，避免撤销一项时一并撤销其余权限。 */
    private void revoke(Connection c, String actor, String account, String permission) throws SQLException {
        var retained = new java.util.LinkedHashSet<String>();
        try (var q = c.prepareStatement("""
                SELECT DISTINCT other.permission_code FROM sys_user_role u
                JOIN sys_role_permission p ON p.role_id=u.role_id
                JOIN sys_role_permission other ON other.role_id=u.role_id
                WHERE u.account_id=? AND p.permission_code=? AND u.revoked_at IS NULL
                """)) {
            q.setBigDecimal(1, new BigDecimal(account));
            q.setString(2, permission);
            try (var rows = q.executeQuery()) {
                while (rows.next()) retained.add(rows.getString(1));
            }
        }
        try (var q = c.prepareStatement("""
                UPDATE sys_user_role SET revoked_at=CURRENT_TIMESTAMP(6)
                WHERE account_id=? AND revoked_at IS NULL AND role_id IN
                (SELECT role_id FROM sys_role_permission WHERE permission_code=?)
                """)) {
            q.setBigDecimal(1, new BigDecimal(account));
            q.setString(2, permission);
            q.executeUpdate();
        }
        retained.remove(permission);
        for (String code : retained) {
            if (!active(c, account, code)) grant(c, actor, account, ensureRole(c, code));
        }
    }

    private String audit(Connection c, String trace, String actorId, String accountId, String permission,
                       boolean grant, boolean before) throws SQLException {
        try (var command = c.prepareStatement("""
                INSERT INTO sys_audit_log(id,trace_id,actor_type,actor_id,action,object_type,object_id,
                                          detail,before_value,after_value,result)
                VALUES(?,?,'account',?,?,?,?,?,?,?,'success')
                """)) {
            long id = IDS.nextLong(1, Long.MAX_VALUE);
            command.setLong(1, id);
            command.setString(2, trace == null ? "unspecified" : trace);
            command.setBigDecimal(3, new BigDecimal(actorId));
            command.setString(4, grant ? "permission.grant" : "permission.revoke");
            command.setString(5, "account");
            command.setString(6, accountId);
            command.setString(7, "[REDACTED]");
            command.setString(8, write(Map.of("permission", permission, "granted", before)));
            command.setString(9, write(Map.of("permission", permission, "granted", grant)));
            command.executeUpdate();
            return Long.toString(id);
        }
    }

    /** 历史授权留在原始审计表，在线窗口与治理审计一致。 */
    @Override
    public List<Audit> since(java.time.Instant cutoff) {
        try (Connection c = DriverManager.getConnection(url, connection);
             var query = c.prepareStatement("""
                     SELECT id,trace_id,actor_id,action,object_id,before_value,after_value,result,created_at
                     FROM sys_audit_log WHERE object_type='account'
                     AND action IN ('permission.grant','permission.revoke') AND created_at>?
                     """)) {
            query.setTimestamp(1, java.sql.Timestamp.from(cutoff));
            var result = new java.util.ArrayList<Audit>();
            try (var rows = query.executeQuery()) {
                while (rows.next()) result.add(new Audit(rows.getString(1), rows.getString(2), "account",
                        rows.getString(3), rows.getString(4), "account", rows.getString(5), null,
                        json.readValue(rows.getString(6), Object.class), json.readValue(rows.getString(7), Object.class),
                        rows.getString(8), rows.getTimestamp(9).toInstant()));
            }
            return result;
        } catch (SQLException | JsonProcessingException failure) {
            throw new com.asp.admin.domain.AdminProblem(50301, "权限审计查询不可用");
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
