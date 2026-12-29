package com.asp.auth.infrastructure;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** SQL 注入绑定回归：确认认证仓储始终使用占位符绑定，恶意载荷只作为参数值传入。 */
class SqlInjectionBindingTest {
    private static final List<String> PAYLOADS = List.of(
            "admin' OR '1'='1",
            "admin'; DROP TABLE sys_user;--",
            "admin' UNION SELECT * FROM sys_user--");

    @Test
    void usernameAndIdPayloadsAreBoundNotInterpolated() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        when(db.query(anyString(), any(RowMapper.class), any())).thenReturn(List.of());
        var accounts = new JdbcAccounts(db);
        for (String payload : PAYLOADS) {
            accounts.byUsername(payload);
            ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Object> value = ArgumentCaptor.forClass(Object.class);
            verify(db).query(sql.capture(), any(RowMapper.class), value.capture());
            assertEquals("SELECT id, username, password_hash, status, token_version FROM sys_user WHERE username = ?", sql.getValue());
            assertEquals(payload, value.getValue());
            reset(db);
            when(db.query(anyString(), any(RowMapper.class), any())).thenReturn(List.of());
        }
        for (String payload : PAYLOADS) {
            accounts.byId(payload);
            ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<Object> value = ArgumentCaptor.forClass(Object.class);
            verify(db).query(sql.capture(), any(RowMapper.class), value.capture());
            assertEquals("SELECT id, username, password_hash, status, token_version FROM sys_user WHERE id = ?", sql.getValue());
            assertEquals(payload, value.getValue());
            reset(db);
            when(db.query(anyString(), any(RowMapper.class), any())).thenReturn(List.of());
        }
    }

    @Test
    void createBindsAllValuesAndNeverConcatenatesPasswordHash() {
        JdbcTemplate db = mock(JdbcTemplate.class);
        var accounts = new JdbcAccounts(db);
        String plainPayload = "x'); DROP TABLE sys_user;--";
        String hash = "$2a$10$synthetic-hash-' OR '1'='1";
        accounts.create(plainPayload, hash);
        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object> values = ArgumentCaptor.forClass(Object.class);
        verify(db).update(sql.capture(), values.capture(), eq(plainPayload), eq(hash));
        assertEquals("INSERT INTO sys_user(id, username, password_hash) VALUES (?, ?, ?)", sql.getValue());
    }
}