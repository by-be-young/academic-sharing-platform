package com.asp.auth.infrastructure;

import com.asp.commons.security.Caller;
import com.asp.commons.security.Permission;
import java.security.SecureRandom;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** 只通过基线表读取账号、有效授权和绑定学者，并记录脱敏认证审计。 */
@Repository
public class Accounts {
    private static final SecureRandom IDS = new SecureRandom();
    private final JdbcTemplate jdbc;

    public Accounts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> byUsername(String username) {
        return lookup("username", username);
    }

    public Optional<Account> byId(String id) {
        return lookup("id", id);
    }

    private Optional<Account> lookup(String column, String value) {
        return jdbc.query("SELECT id, username, password_hash, status, token_version FROM sys_user WHERE " + column + " = ?",
                (rs, row) -> new Account(rs.getString("id"), rs.getString("username"), rs.getString("password_hash"),
                        "active".equals(rs.getString("status")), rs.getLong("token_version")), value).stream().findFirst();
    }

    public Caller caller(Account account) {
        Set<Permission> permissions = Set.copyOf(jdbc.query("""
                SELECT DISTINCT p.permission_code FROM sys_user_role ur
                JOIN sys_role_permission p ON p.role_id = ur.role_id
                WHERE ur.account_id = ? AND ur.revoked_at IS NULL
                """, (rs, row) -> Permission.fromCode(rs.getString(1)), account.id()));
        List<String> roles = jdbc.queryForList("""
                SELECT r.code FROM sys_user_role ur JOIN sys_role r ON r.id = ur.role_id
                WHERE ur.account_id = ? AND ur.revoked_at IS NULL ORDER BY r.code
                """, String.class, account.id());
        String scholar = jdbc.queryForList("""
                SELECT scholar_id FROM clm_portal_grant WHERE account_id = ? AND revoked_at IS NULL
                """, String.class, account.id()).stream().findFirst().orElse(null);
        return new Caller(account.id(), account.username(), permissions, scholar, roles);
    }

    public void audit(String action, Account account, String result, String traceId) {
        String id = account == null ? null : account.id();
        boolean logout = action.equals("auth.logout");
        String before = logout ? "{\"session\":\"active\"}" : null;
        String after = logout ? "{\"session\":\"revoked\"}"
                : "success".equals(result) ? "{\"session\":\"active\"}" : null;
        jdbc.update("""
                INSERT INTO sys_audit_log
                    (id, trace_id, actor_type, actor_id, action, object_type, object_id,
                     before_value, after_value, result)
                VALUES (?, ?, ?, ?, ?, 'auth_session', ?, ?, ?, ?)
                """, newId(), traceId, id == null ? "system" : "account", id, action,
                id == null ? "unknown" : id, before, after, result);
    }

    /** 初始化明确配置的新管理员。重复启动保留原有账号、口令和授权。 */
    @Transactional
    public void initialize(String username, String passwordHash) {
        if (byUsername(username).isPresent()) {
            return;
        }
        long accountId = newId();
        jdbc.update("INSERT INTO sys_user (id, username, password_hash) VALUES (?, ?, ?)",
                accountId, username, passwordHash);
        jdbc.update("""
                INSERT INTO sys_role (id, code, name, builtin) VALUES (?, 'administrator', '管理员', TRUE)
                ON DUPLICATE KEY UPDATE code = code
                """, newId());
        String role = jdbc.queryForObject("SELECT id FROM sys_role WHERE code = 'administrator'", String.class);
        for (Permission permission : Permission.values()) {
            jdbc.update("""
                    INSERT INTO sys_role_permission (role_id, permission_code) VALUES (?, ?)
                    ON DUPLICATE KEY UPDATE permission_code = permission_code
                    """, role, permission.code());
        }
        jdbc.update("INSERT INTO sys_user_role (id, account_id, role_id) VALUES (?, ?, ?)", newId(), accountId, role);
    }

    private static long newId() {
        return IDS.nextLong(1, Long.MAX_VALUE);
    }

    public record Account(String id, String username, String passwordHash, boolean active, long tokenVersion) {}
}
