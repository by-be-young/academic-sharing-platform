package com.asp.commons.security;

import static org.junit.jupiter.api.Assertions.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** 验证算法与签名固定、过期拒绝、权限枚举和对象授权边界。 */
class JwtTokensTest {
    private static final String KEY = "synthetic-jwt-key-for-tests-32-bytes-long";
    private static final Instant NOW = Instant.parse("2026-12-02T10:00:00Z");
    private JwtTokens tokens(Instant instant) { return new JwtTokens(KEY, Clock.fixed(instant, ZoneOffset.UTC)); }

    @Test void roundTripClaims() {
        var claims = tokens(NOW).verify(tokens(NOW).issue("1", "session-one", 7));
        assertEquals(new JwtTokens.Claims("1", "session-one", 7), claims);
    }
    @Test void expiresAtExactly900Seconds() {
        String token = tokens(NOW).issue("1", "session-one", 7);
        assertDoesNotThrow(() -> tokens(NOW.plusSeconds(899)).verify(token));
        assertEquals(401, assertThrows(AuthFailure.class, () -> tokens(NOW.plusSeconds(900)).verify(token)).status());
    }
    @Test void rejectsBadSignatureAndMalformedTokens() {
        String token = tokens(NOW).issue("1", "session-one", 7);
        var other = new JwtTokens("other-synthetic-key-longer-than-32-bytes", Clock.fixed(NOW, ZoneOffset.UTC));
        assertThrows(AuthFailure.class, () -> other.verify(token));
        for (String invalid : new String[] {"bad", "eyJhbGciOiJub25lIn0.e30.", ""}) {
            assertThrows(AuthFailure.class, () -> tokens(NOW).verify(invalid));
        }
    }
    @Test void rejectsMissingOrWrongBearer() {
        assertThrows(AuthFailure.class, () -> JwtTokens.bearer(null));
        assertThrows(AuthFailure.class, () -> JwtTokens.bearer("Basic synthetic"));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokens("short", Clock.systemUTC()));
    }
    @Test void permissionAndObjectGuards() {
        var reviewer = new Identity("1", "test", java.util.Set.of("claim:review"), null);
        assertDoesNotThrow(() -> AccessPolicy.object(reviewer, Permission.CLAIM_REVIEW, "1", true));
        assertEquals(403, assertThrows(AuthFailure.class, () -> AccessPolicy.object(reviewer, Permission.CLAIM_REVIEW, "2", true)).status());
        assertThrows(AuthFailure.class, () -> AccessPolicy.object(reviewer, Permission.CLAIM_REVIEW, "1", false));
        assertThrows(AuthFailure.class, () -> AccessPolicy.authorize(reviewer, "/api/v1/admin/collection/tasks"));
        assertThrows(AuthFailure.class, () -> AccessPolicy.authorize(reviewer, "/api/v1/admin/audit"));
        assertThrows(IllegalArgumentException.class, () -> new Identity("1", "test", java.util.Set.of("root"), null));
    }
}
