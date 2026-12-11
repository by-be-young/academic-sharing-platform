package com.asp.auth.application;

import com.asp.auth.infrastructure.Accounts;
import com.asp.auth.infrastructure.Accounts.Account;
import com.asp.auth.infrastructure.Sessions;
import com.asp.auth.infrastructure.Sessions.Snapshot;
import com.asp.commons.security.Caller;
import com.asp.commons.security.JwtTokens;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** 认证用例编排，聚合账号事实、访问令牌和刷新会话。 */
@Service
public class Authentication {
    private static final String DUMMY_HASH = "$2a$10$4LxhVKkhk/hUmOgRtG1RtO8K2eBRiNOsHEZNUtWz15iMqAbCqJ2s2";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Accounts accounts;
    private final Sessions sessions;
    private final JwtTokens jwt;
    private final BCryptPasswordEncoder passwords;
    private final int maxAttempts;
    private final long windowSeconds;

    public Authentication(Accounts accounts, Sessions sessions, JwtTokens jwt, BCryptPasswordEncoder passwords,
                          @Value("${ASP_AUTH_LOGIN_ATTEMPTS:5}") int maxAttempts,
                          @Value("${ASP_AUTH_LOGIN_WINDOW_SECONDS:60}") long windowSeconds) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.jwt = jwt;
        this.passwords = passwords;
        if (maxAttempts < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("Invalid login rate configuration");
        }
        this.maxAttempts = maxAttempts;
        this.windowSeconds = windowSeconds;
    }

    public Issued login(String username, String password, String source, String traceId) {
        if (username == null || username.isBlank() || username.length() > 128 || password == null
                || password.isEmpty() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Account account = accounts.byUsername(username).orElse(null);
        String bucket = (account == null ? "unknown" : account.id()) + ":" + source;
        if (sessions.attempt(bucket, windowSeconds) > maxAttempts) {
            throw new Throttled(sessions.retryAfter(bucket));
        }
        if (!passwords.matches(password, account == null ? DUMMY_HASH : account.passwordHash()) || account == null) {
            accounts.audit("auth.login", account, "invalid", traceId);
            throw unauthorized();
        }
        if (!account.active()) {
            accounts.audit("auth.login", account, "disabled", traceId);
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        String id = secret();
        String refresh = id + "." + secret();
        String csrf = secret();
        Issued issued = issue(account, id, refresh, csrf, Sessions.IDLE_SECONDS);
        sessions.open(id, account.id(), account.tokenVersion(), csrf, refresh);
        accounts.audit("auth.login", account, "success", traceId);
        sessions.clearAttempts(bucket);
        return issued;
    }

    public Issued refresh(String refresh, String csrf) {
        String id = refreshId(refresh);
        Snapshot session = session(id);
        checkCsrf(session, csrf);
        Account account = current(session);
        String newToken = id + "." + secret();
        Issued issued = issue(account, id, newToken, csrf, sessions.cookieLifetime(session.absolute()));
        checkChange(sessions.rotate(id, csrf, refresh, newToken));
        return issued;
    }

    public void logout(String refresh, String csrf, String traceId) {
        String id = refreshId(refresh);
        Snapshot session = session(id);
        checkCsrf(session, csrf);
        checkChange(sessions.revoke(id, csrf, refresh));
        accounts.audit("auth.logout", accounts.byId(session.accountId()).orElse(null), "success", traceId);
    }

    public Caller caller(String authorization) {
        var claims = jwt.verify(authorization);
        Snapshot session = session(claims.sessionId());
        if (!session.accountId().equals(claims.accountId()) || session.version() != claims.version()) {
            throw unauthorized();
        }
        return accounts.caller(current(session));
    }

    private Issued issue(Account account, String id, String refresh, String csrf, long cookieAge) {
        String access = jwt.issue(new JwtTokens.Claims(account.id(), id, account.tokenVersion()));
        return new Issued(new SessionBody(access, JwtTokens.ACCESS_SECONDS, csrf, accounts.caller(account).identity()),
                refresh, cookieAge);
    }

    private Snapshot session(String id) {
        return sessions.find(id).orElseThrow(Authentication::unauthorized);
    }

    private Account current(Snapshot session) {
        Account account = accounts.byId(session.accountId()).orElseThrow(Authentication::unauthorized);
        if (!account.active() || account.tokenVersion() != session.version()) {
            throw unauthorized();
        }
        return account;
    }

    private void checkCsrf(Snapshot session, String csrf) {
        if (!sessions.csrfMatches(session, csrf)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
    }

    private static void checkChange(Sessions.Change change) {
        if (change == Sessions.Change.CSRF) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        if (change != Sessions.Change.OK) {
            throw unauthorized();
        }
    }

    private static String refreshId(String refresh) {
        if (refresh == null || !refresh.matches("[A-Za-z0-9_-]{43}\\.[A-Za-z0-9_-]{43}")) {
            throw unauthorized();
        }
        return refresh.substring(0, 43);
    }

    private static String secret() {
        byte[] random = new byte[32];
        RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static ResponseStatusException unauthorized() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    public record SessionBody(String accessToken, int expiresIn, String csrfToken, Caller.Identity identity) {}
    public record Issued(SessionBody body, String refreshToken, long cookieAge) {}

    public static final class Throttled extends RuntimeException {
        private final long retryAfter;

        public Throttled(long retryAfter) { this.retryAfter = retryAfter; }

        public long retryAfter() { return retryAfter; }
    }
}
