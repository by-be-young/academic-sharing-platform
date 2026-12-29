package com.asp.auth.application;

import com.asp.auth.domain.Accounts;
import com.asp.auth.domain.Sessions;
import com.asp.commons.security.AuthFailure;
import com.asp.commons.security.Identity;
import com.asp.commons.security.JwtTokens;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 五个认证操作：注册、登录、刷新、退出与当前身份；身份数据实时读取，会话状态由 Redis 原子维护。 */
public final class AuthService {
    /** 自助注册登录名：3～64 位字母、数字、下划线、点或连字符，与 auth 契约 RegisterRequest 一致。 */
    private static final Pattern REGISTER_USERNAME = Pattern.compile("[A-Za-z0-9_.-]{3,64}");
    private final Accounts accounts;
    private final Sessions sessions;
    private final PasswordEncoder passwords;
    private final JwtTokens tokens;
    private final Clock clock;
    private final Set<String> origins;
    private final int maximumFailures;
    private final int sourceMaximumAccounts;
    private final long failureWindow;
    private final boolean registrationEnabled;
    private final String dummyHash;
    private final SecureRandom random = new SecureRandom();

    public record Result(String accessToken, String refreshToken, String csrfToken, Identity identity) {
        @Override public String toString() { return "AuthResult[redacted]"; }
    }
    public AuthService(Accounts accounts, Sessions sessions, PasswordEncoder passwords, JwtTokens tokens,
                       Clock clock, Set<String> origins, int maximumFailures, int sourceMaximumAccounts,
                       long failureWindow, boolean registrationEnabled) {
        this.accounts = accounts; this.sessions = sessions; this.passwords = passwords; this.tokens = tokens;
        this.clock = clock; this.origins = Set.copyOf(origins);
        this.maximumFailures = maximumFailures; this.sourceMaximumAccounts = sourceMaximumAccounts;
        this.failureWindow = failureWindow;
        this.registrationEnabled = registrationEnabled;
        if (origins.isEmpty() || maximumFailures < 1 || sourceMaximumAccounts < 1 || failureWindow < 1)
            throw new IllegalArgumentException("Invalid auth configuration");
        dummyHash = passwords.encode(UUID.randomUUID().toString());
    }
    public Result login(String username, String password, String source, String traceId) {
        if (username == null || username.isBlank() || password == null || password.isEmpty()
            || username.length() > 128 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthFailure(400, "Invalid login request");
        }
        Accounts.Account account = accounts.byUsername(username).orElse(null);
        // 以数据库账号标识限流，避免大小写等价登录名形成多个计数器。
        String accountKey = "account:" + hash(account == null
            ? username.toLowerCase(java.util.Locale.ROOT) : account.id());
        String sourceKey = "source:" + hash(source);
        long retry = sessions.retryAfter(accountKey, sourceKey, maximumFailures, sourceMaximumAccounts);
        if (retry > 0) throw new AuthFailure(429, "Login rate limited", retry);
        boolean matches = passwords.matches(password, account == null ? dummyHash : account.passwordHash());
        if (!matches || account == null) {
            sessions.failed(accountKey, sourceKey, failureWindow);
            accounts.audit(traceId, null, "auth.login", "failure");
            throw new AuthFailure(401, "Invalid credentials");
        }
        if (!account.active()) {
            accounts.audit(traceId, account.id(), "auth.login", "disabled");
            throw new AuthFailure(403, "Account disabled");
        }
        Identity identity = accounts.identity(account);
        String sid = UUID.randomUUID().toString(), refresh = opaque(), csrf = opaque();
        long now = clock.instant().getEpochSecond();
        sessions.create(sid, new Sessions.Session(account.id(), account.tokenVersion(),
            now + 2592000, hash(refresh), hash(csrf)), now);
        try {
            accounts.audit(traceId, account.id(), "auth.login", "success");
        } catch (RuntimeException error) {
            sessions.revoke(sid);
            throw error;
        }
        sessions.succeeded(accountKey);
        return new Result(tokens.issue(account.id(), sid, account.tokenVersion()), refresh, csrf, identity);
    }

    public Result register(String username, String password, String source, String traceId) {
        if (!registrationEnabled) throw new AuthFailure(403, "Registration disabled");
        if (username == null || password == null || !REGISTER_USERNAME.matcher(username).matches()
            || password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new AuthFailure(400, "Invalid registration request");
        }
        // 注册名按失败次数计数，来源按失败涉及的不同注册名数计数，防止批量抢注或反复试探已占用账号。
        String nameKey = "register:" + hash(username.toLowerCase(Locale.ROOT));
        String sourceKey = "register-source:" + hash(source);
        long retry = sessions.retryAfter(nameKey, sourceKey, maximumFailures, sourceMaximumAccounts);
        if (retry > 0) throw new AuthFailure(429, "Registration rate limited", retry);
        if (accounts.byUsername(username).isPresent()) {
            sessions.failed(nameKey, sourceKey, failureWindow);
            accounts.audit(traceId, null, "auth.register", "conflict");
            throw new AuthFailure(409, "Username unavailable");
        }
        Accounts.Account created = accounts.create(username, passwords.encode(password)).orElse(null);
        if (created == null) {
            sessions.failed(nameKey, sourceKey, failureWindow);
            accounts.audit(traceId, null, "auth.register", "conflict");
            throw new AuthFailure(409, "Username unavailable");
        }
        Identity identity = accounts.identity(created);
        String sid = UUID.randomUUID().toString(), refresh = opaque(), csrf = opaque();
        long now = clock.instant().getEpochSecond();
        sessions.create(sid, new Sessions.Session(created.id(), created.tokenVersion(),
            now + 2592000, hash(refresh), hash(csrf)), now);
        try {
            accounts.audit(traceId, created.id(), "auth.register", "success");
        } catch (RuntimeException error) {
            sessions.revoke(sid);
            throw error;
        }
        sessions.succeeded(nameKey);
        return new Result(tokens.issue(created.id(), sid, created.tokenVersion()), refresh, csrf, identity);
    }

    public Result refresh(String refresh, String csrf, String origin) {
        origin(origin);
        requireRefresh(refresh, csrf);
        String next = opaque(), nextCsrf = opaque();
        Sessions.Rotation rotation = sessions.rotate(hash(refresh), hash(csrf), hash(next), hash(nextCsrf),
            clock.instant().getEpochSecond(), false);
        Accounts.Account account = currentAccount(rotation.session(), rotation.sessionId());
        return new Result(tokens.issue(account.id(), rotation.sessionId(), account.tokenVersion()),
            next, nextCsrf, accounts.identity(account));
    }

    public void logout(String refresh, String csrf, String origin, String traceId) {
        origin(origin);
        requireRefresh(refresh, csrf);
        Sessions.Rotation rotation = sessions.rotate(hash(refresh), hash(csrf), "", "",
            clock.instant().getEpochSecond(), true);
        accounts.audit(traceId, rotation.session().accountId(), "auth.logout", "success");
    }

    public Identity identity(String accessToken) {
        JwtTokens.Claims claim = tokens.verify(accessToken);
        Sessions.Session session = sessions.active(claim.sessionId(), clock.instant().getEpochSecond());
        if (!claim.accountId().equals(session.accountId()) || claim.tokenVersion() != session.tokenVersion()) {
            throw new AuthFailure(401, "Invalid session");
        }
        return accounts.identity(currentAccount(session, claim.sessionId()));
    }
    private Accounts.Account currentAccount(Sessions.Session session, String sid) {
        Accounts.Account account = accounts.byId(session.accountId()).orElse(null);
        if (account == null || !account.active() || account.tokenVersion() != session.tokenVersion()) {
            sessions.revoke(sid);
            throw new AuthFailure(401, "Session revoked");
        }
        return account;
    }
    private void origin(String origin) {
        if (origin == null || !origins.contains(origin)) throw new AuthFailure(403, "Origin not allowed");
    }
    private static void requireRefresh(String refresh, String csrf) {
        if (csrf == null || csrf.isBlank() || csrf.length() > 256) throw new AuthFailure(403, "CSRF validation failed");
        if (refresh == null || refresh.isBlank() || refresh.length() > 256) throw new AuthFailure(401, "Refresh required");
    }
    private String opaque() {
        byte[] bytes = new byte[32]; random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
    public static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException("SHA-256 unavailable"); }
    }
}
