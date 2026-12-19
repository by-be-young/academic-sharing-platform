package com.asp.admin.infrastructure;

import static org.junit.jupiter.api.Assertions.*;
import com.asp.admin.domain.Models.Permission;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** 验证真实 SQL、重复授权前值和复合角色撤权隔离。 */
class JdbcPermissionAdminTest {
    @Test void allCodesAndCompositeRoles() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL";
        try (var c = DriverManager.getConnection(url, "sa", ""); var sql = c.createStatement()) {
            sql.execute("CREATE TABLE sys_user(id BIGINT PRIMARY KEY)");
            sql.execute("INSERT INTO sys_user VALUES(2)");
            sql.execute("CREATE TABLE sys_role(id BIGINT PRIMARY KEY, code VARCHAR UNIQUE, name VARCHAR, builtin BOOLEAN)");
            sql.execute("CREATE TABLE sys_role_permission(role_id BIGINT, permission_code VARCHAR, PRIMARY KEY(role_id,permission_code))");
            sql.execute("CREATE TABLE sys_user_role(id BIGINT PRIMARY KEY,account_id BIGINT,role_id BIGINT,granted_by BIGINT,granted_at TIMESTAMP,revoked_at TIMESTAMP)");
            sql.execute("""
                    CREATE TABLE sys_audit_log(id BIGINT,trace_id VARCHAR,actor_type VARCHAR,actor_id BIGINT,
                    action VARCHAR,object_type VARCHAR,object_id VARCHAR,detail VARCHAR,before_value VARCHAR,
                    after_value VARCHAR,result VARCHAR,created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)
                    """);
            var store = new JdbcPermissionAdmin(url, "sa", "", new ObjectMapper());
            for (var permission : Permission.values()) {
                for (boolean grant : new boolean[]{true, true, false})
                    store.change("1", "2", permission.code, grant, "secret", "trace");
            }
            var audits = store.since(Instant.EPOCH);
            assertEquals(12, audits.size());
            assertEquals(4, audits.stream().filter(row -> row.action().equals("permission.grant")
                    && row.beforeValue().equals(row.afterValue())).count());
            sql.execute("INSERT INTO sys_user_role(id,account_id,role_id) VALUES(1,2,3)");
            sql.execute("INSERT INTO sys_role_permission VALUES(3,'claim:review'),(3,'data:govern')");
            store.change("1", "2", "data:govern", false, "secret", "trace");
            try (var rows = sql.executeQuery("""
                    SELECT permission_code FROM sys_user_role JOIN sys_role_permission USING(role_id)
                    WHERE revoked_at IS NULL
                    """)) {
                assertTrue(rows.next());
                assertEquals("claim:review", rows.getString(1));
                assertFalse(rows.next());
            }
            try (var rows = sql.executeQuery("SELECT detail FROM sys_audit_log")) {
                while (rows.next()) assertFalse(rows.getString(1).contains("secret"));
            }
        }
    }
}
