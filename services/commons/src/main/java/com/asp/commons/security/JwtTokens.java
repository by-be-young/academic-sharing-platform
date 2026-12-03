package com.asp.commons.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.interfaces.RSAKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 固定 RS256 的访问令牌。只有认证服务持有私钥，网关及业务服务只需公钥。 */
public final class JwtTokens {
    public static final int ACCESS_SECONDS = 900;
    private static final String ISSUER = "scholaris-auth";
    private static final String AUDIENCE = "scholaris-api";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();
    private static final String HEADER = ENCODER.encodeToString(
            "{\"alg\":\"RS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.US_ASCII));
    private final ObjectMapper json;
    private final Clock clock;
    private final PublicKey publicKey;
    private final PrivateKey privateKey;

    public JwtTokens(ObjectMapper json, Clock clock, String verificationKey, String signingKey) {
        this.json = json;
        this.clock = clock;
        try {
            var rsa = KeyFactory.getInstance("RSA");
            publicKey = verificationKey.isBlank() ? null :
                    rsa.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(verificationKey)));
            privateKey = signingKey.isBlank() ? null :
                    rsa.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(signingKey)));
            if ((publicKey instanceof RSAKey key && key.getModulus().bitLength() < 2048)
                    || (privateKey instanceof RSAKey signer && signer.getModulus().bitLength() < 2048)) {
                throw new IllegalArgumentException("JWT keys require RSA-2048 or stronger");
            }
        } catch (GeneralSecurityException | IllegalArgumentException error) {
            throw new IllegalArgumentException("Invalid RSA JWT key configuration");
        }
    }

    public String issue(Claims claims) {
        if (privateKey == null || publicKey == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        long now = clock.instant().getEpochSecond();
        try {
            String message = HEADER + "." + ENCODER.encodeToString(json.writeValueAsBytes(Map.of(
                    "iss", ISSUER, "aud", AUDIENCE, "sub", claims.accountId(), "sid", claims.sessionId(),
                    "ver", claims.version(), "iat", now, "exp", now + ACCESS_SECONDS,
                    "jti", UUID.randomUUID().toString())));
            var signer = Signature.getInstance("SHA256withRSA");
            signer.initSign(privateKey);
            signer.update(message.getBytes(StandardCharsets.US_ASCII));
            return message + "." + ENCODER.encodeToString(signer.sign());
        } catch (GeneralSecurityException | IOException error) {
            throw new IllegalStateException("Cannot sign access token", error);
        }
    }

    public Claims verify(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)
                || authorization.length() > 4096) {
            throw invalid();
        }
        if (publicKey == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        String[] parts = authorization.substring(7).split("\\.", -1);
        if (parts.length != 3 || !HEADER.equals(parts[0])) {
            throw invalid();
        }
        try {
            var verifier = Signature.getInstance("SHA256withRSA");
            verifier.initVerify(publicKey);
            verifier.update((parts[0] + "." + parts[1]).getBytes(StandardCharsets.US_ASCII));
            if (!verifier.verify(DECODER.decode(parts[2]))) {
                throw invalid();
            }
            var payload = json.readTree(DECODER.decode(parts[1]));
            var now = clock.instant().getEpochSecond();
            if (payload == null || !ISSUER.equals(payload.path("iss").asText())
                    || !AUDIENCE.equals(payload.path("aud").asText())
                    || !payload.path("sub").asText().matches("[1-9][0-9]{0,19}")
                    || !payload.path("sid").asText().matches("[A-Za-z0-9_-]{43}")
                    || !payload.path("ver").isIntegralNumber() || payload.path("ver").asLong() < 0
                    || !payload.path("iat").isIntegralNumber() || payload.path("iat").asLong() > now
                    || !payload.path("exp").isIntegralNumber() || payload.path("exp").asLong() <= now) {
                throw invalid();
            }
            return new Claims(payload.path("sub").asText(), payload.path("sid").asText(), payload.path("ver").asLong());
        } catch (GeneralSecurityException | IOException | IllegalArgumentException error) {
            throw invalid();
        }
    }

    private static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }

    public record Claims(String accountId, String sessionId, long version) {}
}
