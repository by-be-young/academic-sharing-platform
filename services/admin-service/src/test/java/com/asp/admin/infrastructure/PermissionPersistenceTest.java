package com.asp.admin.infrastructure;

import com.asp.admin.application.PermissionAdminService;
import com.asp.admin.domain.Models.*;
import com.asp.admin.domain.AdminProblem;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PermissionPersistenceTest {
    @Test void fourCodesAndCompoundRole() throws Exception {
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL";
        var mapper = new ObjectMapper();
        var actor = new Actor("1", Set.of(Permission.CONFIGURE));
        var service = new PermissionAdminService(new JdbcPermissionAdmin(url, "sa", "", mapper));
        try (var c = DriverManager.getConnection(url, "sa", ""); var s = c.createStatement()) {
            s.execute("CREATE TABLE sys_user(id BIGINT PRIMARY KEY)");
            s.execute("INSERT INTO sys_user VALUES(1),(2)");
            s.execute("CREATE TABLE sys_role(id BIGINT PRIMARY KEY,code VARCHAR UNIQUE,name VARCHAR,builtin BOOLEAN)");
            s.execute("CREATE TABLE sys_role_permission(role_id BIGINT,permission_code VARCHAR,PRIMARY KEY(role_id,permission_code))");
            s.execute("CREATE TABLE sys_user_role(id BIGINT PRIMARY KEY,account_id BIGINT,role_id BIGINT,granted_by BIGINT,granted_at TIMESTAMP,revoked_at TIMESTAMP)");
            s.execute("CREATE TABLE sys_audit_log(id BIGINT PRIMARY KEY, trace_id VARCHAR, actor_type VARCHAR, actor_id BIGINT, action VARCHAR, object_type VARCHAR, object_id VARCHAR, detail VARCHAR, before_value VARCHAR, after_value VARCHAR, result VARCHAR)");
            var codes = new ArrayList<String>();
            for (Permission p : Permission.values()) {
                var change = new PermissionChange(p.code, "敏感原因");
                assertEquals(40301, assertThrows(AdminProblem.class,
                        () -> service.change(actor, "1", change, true, "self")).code);
                assertTrue(service.change(actor, "2", change, true, "grant").granted());
                assertEquals(Set.of(p.code), active(s));
                assertFalse(service.change(actor, "2", change, false, "revoke").granted());
                assertTrue(active(s).isEmpty());
                codes.add(p.code);
            }
            int count = 0;
            try (var rows = s.executeQuery("SELECT * FROM sys_audit_log")) {
                while (rows.next()) {
                    count++;
                    assertEquals("[REDACTED]", rows.getString("detail"));
                    assertNotEquals(mapper.readTree(rows.getString("before_value")).get("granted"),
                            mapper.readTree(rows.getString("after_value")).get("granted"));
                }
            }
            assertEquals(8, count);
            s.execute("INSERT INTO sys_role VALUES(3,'mixed','合成角色',true)");
            s.execute("INSERT INTO sys_role_permission VALUES(3,'claim:review'),(3,'data:govern')");
            s.execute("INSERT INTO sys_user_role VALUES(4,2,3,1,CURRENT_TIMESTAMP,NULL)");
            service.change(actor, "2", new PermissionChange("claim:review","岗位变化"), false, "mixed");
            assertEquals(Set.of("data:govern"), active(s));
            System.out.println("C207 permissions=" + codes.size() + " grant/revoke audits=" + count + " retained=" + active(s));
        }
    }

    private Set<String> active(Statement s) throws SQLException {
        var codes = new HashSet<String>();
        try (var rows = s.executeQuery("SELECT permission_code FROM sys_user_role JOIN sys_role_permission USING(role_id) WHERE account_id=2 AND revoked_at IS NULL")) {
            while (rows.next()) codes.add(rows.getString(1));
        }
        return codes;
    }
}
