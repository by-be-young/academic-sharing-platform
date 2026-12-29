package com.asp.auth.application;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.asp.auth.domain.Accounts;
import com.asp.auth.domain.Sessions;
import com.asp.commons.security.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 用例层测试覆盖登录拒绝、CSRF 前置、版本撤销与权限重新聚合。 */
class AuthServiceTest {
    Accounts accounts = mock(Accounts.class);
    Sessions sessions = mock(Sessions.class);
    BCryptPasswordEncoder passwords = new BCryptPasswordEncoder(4);
    Clock clock = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);
    JwtTokens tokens = new JwtTokens("synthetic-jwt-key-for-tests-32-bytes-long", clock);
    Accounts.Account account;
    AuthService service;

    @BeforeEach void setup() {
        account = new Accounts.Account("1", "sample", passwords.encode("synthetic-password"), true, 2);
        when(accounts.byUsername("sample")).thenReturn(Optional.of(account));
        when(accounts.byId("1")).thenReturn(Optional.of(account));
        when(accounts.identity(account)).thenReturn(new Identity("1", "sample", Set.of("claim:review"), null));
        service = new AuthService(accounts, sessions, passwords, tokens, clock, Set.of("https://example.test"), 5, 10, 900, true);
    }
    @Test void loginStoresDigestsAndFixedClaims() {
        var result = service.login("sample", "synthetic-password", "127.0.0.1", "test-trace");
        assertEquals("1", tokens.verify(result.accessToken()).accountId());
        var stored = org.mockito.ArgumentCaptor.forClass(Sessions.Session.class);
        verify(sessions).create(anyString(), stored.capture(), anyLong());
        assertEquals(AuthService.hash(result.refreshToken()), stored.getValue().currentHash());
        assertEquals(AuthService.hash(result.csrfToken()), stored.getValue().csrfHash());
        assertEquals(clock.instant().getEpochSecond() + 2592000, stored.getValue().absoluteExpiry());
        verify(accounts).audit("test-trace", "1", "auth.login", "success");
        assertFalse(result.toString().contains(result.accessToken()));
    }
    @Test void wrongAndUnknownCredentialsHaveSame401() {
        var wrong = assertThrows(AuthFailure.class, () -> service.login("sample", "wrong", "source", "trace"));
        when(accounts.byUsername("unknown")).thenReturn(Optional.empty());
        var unknown = assertThrows(AuthFailure.class, () -> service.login("unknown", "wrong", "source", "trace"));
        assertEquals(401, wrong.status());
        assertEquals(wrong.getMessage(), unknown.getMessage());
        verify(sessions, times(2)).failed(anyString(), anyString(), eq(900L));
        verify(sessions, never()).create(anyString(), any(), anyLong());
    }
    @Test void differentAccountsFromSameSourceUseSeparateAccountKeysAndSharedSourceKey() {
        when(accounts.byUsername("other")).thenReturn(Optional.of(
            new Accounts.Account("2", "other", account.passwordHash(), true, 0)));
        assertThrows(AuthFailure.class, () -> service.login("sample", "wrong", "127.0.0.1", "trace"));
        assertThrows(AuthFailure.class, () -> service.login("other", "wrong", "127.0.0.1", "trace"));
        var accountKeys = org.mockito.ArgumentCaptor.forClass(String.class);
        var sourceKeys = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(sessions, times(2)).failed(accountKeys.capture(), sourceKeys.capture(), eq(900L));
        assertNotEquals(accountKeys.getAllValues().get(0), accountKeys.getAllValues().get(1));
        assertEquals(sourceKeys.getAllValues().get(0), sourceKeys.getAllValues().get(1));
    }
    @Test void loginSuccessClearsOnlyOwnAccountCounter() {
        service.login("sample", "synthetic-password", "127.0.0.1", "trace");
        var cleared = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(sessions).succeeded(cleared.capture());
        assertTrue(cleared.getValue().startsWith("account:"));
    }
    @Test void disabledAndRateLimitedAccountsDenied() {
        when(accounts.byUsername("sample")).thenReturn(Optional.of(new Accounts.Account(
            "1", "sample", account.passwordHash(), false, 2)));
        assertEquals(403, assertThrows(AuthFailure.class, () ->
            service.login("sample", "synthetic-password", "source", "trace")).status());
        when(sessions.retryAfter(anyString(), anyString(), eq(5), eq(10))).thenReturn(123L);
        AuthFailure limited = assertThrows(AuthFailure.class, () ->
            service.login("sample", "synthetic-password", "source", "trace"));
        assertEquals(429, limited.status()); assertEquals(123, limited.retryAfter());
    }
    @Test void originAndMissingCsrfRejectedBeforeRotation() {
        assertEquals(403, assertThrows(AuthFailure.class, () -> service.refresh("refresh", "csrf", "https://evil.test")).status());
        assertEquals(403, assertThrows(AuthFailure.class, () -> service.refresh("refresh", null, "https://example.test")).status());
        assertEquals(403, assertThrows(AuthFailure.class, () -> service.logout("refresh", "csrf", null, "trace")).status());
        verifyNoInteractions(sessions);
    }
    @Test void refreshUsesAtomicRotationAndNewCsrf() {
        var snapshot = new Sessions.Session("1", 2, Long.MAX_VALUE, "digest", "digest");
        when(sessions.rotate(anyString(), anyString(), anyString(), anyString(), anyLong(), eq(false)))
            .thenReturn(new Sessions.Rotation("sid", snapshot));
        var result = service.refresh("old-refresh", "old-csrf", "https://example.test");
        assertNotEquals("old-refresh", result.refreshToken());
        assertNotEquals("old-csrf", result.csrfToken());
        assertEquals("sid", tokens.verify(result.accessToken()).sessionId());
    }
    @Test void revokedSessionAndChangedVersionDenyAccess() {
        String token = tokens.issue("1", "sid", 2);
        when(sessions.active(eq("sid"), anyLong())).thenThrow(new AuthFailure(401, "Session unavailable"));
        assertThrows(AuthFailure.class, () -> service.identity(token));
        when(sessions.active(eq("sid"), anyLong())).thenReturn(new Sessions.Session("1", 2, Long.MAX_VALUE, "", ""));
        when(accounts.byId("1")).thenReturn(Optional.of(new Accounts.Account("1", "sample", account.passwordHash(), true, 3)));
        assertEquals(401, assertThrows(AuthFailure.class, () -> service.identity(token)).status());
        verify(sessions).revoke("sid");
    }
    @Test void currentPermissionsReadEachRequest() {
        when(sessions.active(eq("sid"), anyLong())).thenReturn(new Sessions.Session("1", 2, Long.MAX_VALUE, "", ""));
        String token = tokens.issue("1", "sid", 2);
        assertEquals(Set.of("claim:review"), service.identity(token).permissions());
        when(accounts.identity(account)).thenReturn(new Identity("1", "sample", Set.of(), null));
        assertTrue(service.identity(token).permissions().isEmpty());
    }
    @Test void logoutRevokesThroughAtomicStoreAndAudits() {
        when(sessions.rotate(anyString(), anyString(), eq(""), eq(""), anyLong(), eq(true)))
            .thenReturn(new Sessions.Rotation("sid", new Sessions.Session("1", 2, Long.MAX_VALUE, "", "")));
        service.logout("refresh", "csrf", "https://example.test", "trace");
        verify(accounts).audit("trace", "1", "auth.logout", "success");
    }
    @Test void overlongBcryptInputRejected() {
        assertEquals(400, assertThrows(AuthFailure.class, () -> service.login("sample", "x".repeat(73), "source", "trace")).status());
    }
    @Test void auditFailureRevokesNewSessionBeforeReturningCredentials() {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("test storage failure"))
            .when(accounts).audit("trace", "1", "auth.login", "success");
        assertThrows(org.springframework.dao.DataAccessException.class,
            () -> service.login("sample", "synthetic-password", "source", "trace"));
        verify(sessions).revoke(anyString());
    }
    @Test void registrationCreatesZeroPermissionAccountAndSignsIn() {
        when(accounts.identity(argThat(a -> "newsample".equals(a.username()))))
            .thenReturn(new Identity("2", "newsample", Set.of(), null));
        when(accounts.create(eq("newsample"), anyString())).thenAnswer(inv ->
            Optional.of(new Accounts.Account("2", "newsample", inv.getArgument(1), true, 0)));
        var result = service.register("newsample", "new-account-pass-123", "127.0.0.1", "trace-reg");
        var stored = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(accounts).create(eq("newsample"), stored.capture());
        assertTrue(passwords.matches("new-account-pass-123", stored.getValue()));
        assertNotEquals("new-account-pass-123", stored.getValue());
        assertEquals("2", tokens.verify(result.accessToken()).accountId());
        verify(sessions).create(anyString(), any(), anyLong());
        verify(accounts).audit("trace-reg", "2", "auth.register", "success");
        verify(sessions).succeeded(anyString());
        assertTrue(result.identity().permissions().isEmpty());
        assertFalse(result.toString().contains(result.accessToken()));
    }
    @Test void invalidRegistrationFieldsRejectedBeforeAnyStorage() {
        for (String username : new String[]{"ab", "bad name", "名字一二三", "a".repeat(65), null}) {
            assertEquals(400, assertThrows(AuthFailure.class, () ->
                service.register(username, "new-account-pass-123", "source", "trace")).status());
        }
        assertEquals(400, assertThrows(AuthFailure.class, () ->
            service.register("newsample", "too-short", "source", "trace")).status());
        assertEquals(400, assertThrows(AuthFailure.class, () ->
            service.register("newsample", "密".repeat(25), "source", "trace")).status());
        verify(accounts, never()).create(anyString(), anyString());
        verify(sessions, never()).create(anyString(), any(), anyLong());
    }
    @Test void duplicateUsernameAndConcurrentConflictReturnSame409() {
        assertEquals(409, assertThrows(AuthFailure.class, () ->
            service.register("sample", "new-account-pass-123", "source", "trace")).status());
        when(accounts.create(eq("newsample"), anyString())).thenReturn(Optional.empty());
        assertEquals(409, assertThrows(AuthFailure.class, () ->
            service.register("newsample", "new-account-pass-123", "source", "trace")).status());
        verify(accounts, never()).audit(eq("trace"), any(), eq("auth.register"), eq("success"));
        verify(sessions, times(2)).failed(anyString(), anyString(), eq(900L));
        verify(sessions, never()).create(anyString(), any(), anyLong());
    }
    @Test void registrationRateLimitedAndSwitchOffRejected() {
        when(sessions.retryAfter(anyString(), anyString(), eq(5), eq(10))).thenReturn(30L);
        AuthFailure limited = assertThrows(AuthFailure.class, () ->
            service.register("newsample", "new-account-pass-123", "source", "trace"));
        assertEquals(429, limited.status());
        assertEquals(30, limited.retryAfter());
        verify(accounts, never()).create(anyString(), anyString());
        AuthService closed = new AuthService(accounts, sessions, passwords, tokens, clock,
            Set.of("https://example.test"), 5, 10, 900, false);
        assertEquals(403, assertThrows(AuthFailure.class, () ->
            closed.register("newsample", "new-account-pass-123", "source", "trace")).status());
        verify(accounts, never()).create(anyString(), anyString());
    }
    @Test void registrationAuditFailureRevokesIssuedSession() {
        when(accounts.identity(argThat(a -> "newsample".equals(a.username()))))
            .thenReturn(new Identity("2", "newsample", Set.of(), null));
        when(accounts.create(eq("newsample"), anyString())).thenAnswer(inv ->
            Optional.of(new Accounts.Account("2", "newsample", inv.getArgument(1), true, 0)));
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("test storage failure"))
            .when(accounts).audit("trace-reg", "2", "auth.register", "success");
        assertThrows(org.springframework.dao.DataAccessException.class,
            () -> service.register("newsample", "new-account-pass-123", "source", "trace-reg"));
        verify(sessions).revoke(anyString());
        verify(sessions, never()).succeeded(anyString());
    }
}
