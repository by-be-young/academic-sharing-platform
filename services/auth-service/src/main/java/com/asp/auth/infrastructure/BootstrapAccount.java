package com.asp.auth.infrastructure;

import com.asp.commons.security.Permission;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** 显式启用时初始化管理员，已有账号保持原值；普通账号走 /api/v1/auth/register 自助注册。 */
@Component
public class BootstrapAccount implements ApplicationRunner {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder passwords;
    private final Environment env;
    private final TransactionTemplate transaction;
    public BootstrapAccount(JdbcTemplate db, BCryptPasswordEncoder passwords, Environment env,
                            org.springframework.transaction.PlatformTransactionManager manager) {
        this.db = db; this.passwords = passwords; this.env = env; transaction = new TransactionTemplate(manager);
    }
    @Override public void run(ApplicationArguments args) {
        if (!env.getProperty("ASP_AUTH_BOOTSTRAP_ENABLED", Boolean.class, false)) return;
        String username = env.getRequiredProperty("ASP_AUTH_BOOTSTRAP_USERNAME");
        String password = env.getRequiredProperty("ASP_AUTH_BOOTSTRAP_PASSWORD");
        long id = env.getProperty("ASP_AUTH_BOOTSTRAP_ID", Long.class, 9000001L);
        if (username.isBlank() || username.length() > 128 || password.length() < 12
            || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Invalid bootstrap account configuration");
        }
        transaction.executeWithoutResult(status -> {
            if (db.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username = ?", Integer.class, username) > 0) return;
            db.update("INSERT INTO sys_user(id, username, password_hash) VALUES (?, ?, ?)", id, username, passwords.encode(password));
            db.update("INSERT IGNORE INTO sys_role(id, code, name, builtin) VALUES (9000001, 'administrator', '管理员', TRUE)");
            Long roleId = db.queryForObject("SELECT id FROM sys_role WHERE code = 'administrator'", Long.class);
            for (Permission permission : Permission.values()) {
                db.update("INSERT IGNORE INTO sys_role_permission(role_id, permission_code) VALUES (?, ?)", roleId, permission.code());
            }
            db.update("INSERT INTO sys_user_role(id, account_id, role_id) VALUES (?, ?, ?)", id, id, roleId);
        });
    }
}
