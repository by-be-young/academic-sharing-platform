package com.asp.auth.infrastructure;

import com.asp.auth.domain.Accounts;
import com.asp.commons.security.Identity;
import java.util.HashSet;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 读取认证所需的冻结基线表并写入自助注册账号，角色和门户资格实时聚合。 */
@Repository
public class JdbcAccounts implements Accounts {
    private final JdbcTemplate db;
    public JdbcAccounts(JdbcTemplate db) { this.db = db; }
    private Optional<Account> find(String predicate, String value) {
        return db.query("SELECT id, username, password_hash, status, token_version FROM sys_user WHERE " + predicate,
            (row, index) -> new Account(row.getString("id"), row.getString("username"),
                row.getString("password_hash"), "active".equals(row.getString("status")),
                row.getLong("token_version")), value).stream().findFirst();
    }
    @Override public Optional<Account> byUsername(String username) { return find("username = ?", username); }
    @Override public Optional<Account> byId(String id) { return find("id = ?", id); }

    /** 自助注册账号不绑角色，状态与令牌版本取表默认值 active、0。 */
    @Override
    public Optional<Account> create(String username, String passwordHash) {
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        try {
            db.update("INSERT INTO sys_user(id, username, password_hash) VALUES (?, ?, ?)",
                id, username, passwordHash);
        } catch (DuplicateKeyException conflict) {
            return Optional.empty();
        }
        return Optional.of(new Account(Long.toString(id), username, passwordHash, true, 0));
    }

    @Override
    public Identity identity(Account account) {
        var permissions = db.queryForList("""
            SELECT DISTINCT p.permission_code
            FROM sys_user_role r JOIN sys_role_permission p ON p.role_id = r.role_id
            WHERE r.account_id = ? AND r.revoked_at IS NULL
            """, String.class, account.id());
        var scholars = db.queryForList("""
            SELECT scholar_id FROM clm_portal_grant WHERE account_id = ? AND revoked_at IS NULL
            """, String.class, account.id());
        return new Identity(account.id(), account.username(), new HashSet<>(permissions),
            scholars.isEmpty() ? null : scholars.getFirst());
    }

    @Override
    public void audit(String traceId, String accountId, String action, String result) {
        // 随机正数作为审计主键，正文不写登录名、来源、口令、令牌或 Cookie。
        long id = UUID.randomUUID().getMostSignificantBits() & Long.MAX_VALUE;
        db.update("""
            INSERT INTO sys_audit_log
            (id, trace_id, actor_type, actor_id, action, object_type, object_id, before_value, after_value, result)
            VALUES (?, ?, ?, ?, ?, 'auth_session', ?, '{}', '{}', ?)
            """, id, traceId, accountId == null ? "system" : "account", accountId, action,
            accountId == null ? "anonymous" : accountId, result);
    }
}
