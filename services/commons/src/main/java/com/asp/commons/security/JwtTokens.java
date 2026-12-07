package com.asp.commons.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/** 固定 HS256、签发者和受众的 JWT；校验时不接受算法协商。 */
public final class JwtTokens {
    private static final String ISSUER = "scholaris-auth";
    private static final String AUDIENCE = "scholaris-services";
    private final byte[] key;
    private final Clock clock;
    public record Claims(String accountId, String sessionId, long tokenVersion) {}

    public JwtTokens(String secret, Clock clock) {
        key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32) throw new IllegalArgumentException("ASP_AUTH_JWT_SECRET requires at least 32 bytes");
        this.clock = clock;
    }

    public String issue(String accountId, String sessionId, long tokenVersion) {
        Instant now = clock.instant();
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).audience(AUDIENCE)
            .subject(accountId).jwtID(UUID.randomUUID().toString()).issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(900))).claim("sid", sessionId)
            .claim("token_version", tokenVersion).build();
        try {
            SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256)
                .type(JOSEObjectType.JWT).build(), claims);
            token.sign(new MACSigner(key));
            return token.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT signing unavailable");
        }
    }

    public Claims verify(String raw) {
        try {
            if (raw == null || raw.length() > 8192) throw new AuthFailure(401, "Invalid access token");
            SignedJWT token = SignedJWT.parse(raw);
            if (!JWSAlgorithm.HS256.equals(token.getHeader().getAlgorithm())
                || !JOSEObjectType.JWT.equals(token.getHeader().getType())
                || !token.verify(new MACVerifier(key))) throw new AuthFailure(401, "Invalid access token");
            JWTClaimsSet claims = token.getJWTClaimsSet();
            Instant now = clock.instant();
            if (!ISSUER.equals(claims.getIssuer()) || !claims.getAudience().contains(AUDIENCE)
                || claims.getExpirationTime() == null || !claims.getExpirationTime().toInstant().isAfter(now)
                || claims.getIssueTime() == null || claims.getIssueTime().toInstant().isAfter(now)
                || claims.getSubject() == null || claims.getSubject().isBlank()
                || claims.getStringClaim("sid") == null || claims.getStringClaim("sid").isBlank()
                || claims.getLongClaim("token_version") == null) throw new AuthFailure(401, "Invalid access token");
            return new Claims(claims.getSubject(), claims.getStringClaim("sid"), claims.getLongClaim("token_version"));
        } catch (ParseException | JOSEException | IllegalArgumentException e) {
            throw new AuthFailure(401, "Invalid access token");
        }
    }

    public static String bearer(String header) {
        if (header == null || !header.startsWith("Bearer ") || header.length() <= 7) {
            throw new AuthFailure(401, "Authentication required");
        }
        return header.substring(7);
    }
}
