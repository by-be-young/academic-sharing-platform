package com.asp.commons.security;

import com.asp.commons.http.TraceFilter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.function.Predicate;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

/** 先本地验签，再由认证服务查询会话和当前权限，业务服务无需直连认证库。 */
public final class AuthorityClient {
    public static final String INTERNAL_PATH = "/internal/auth/session";
    public static final String SERVICE_HEADER = "X-User-Service-Key";
    public static final String SOURCE_HEADER = "X-User-Source";
    private final RestClient client;
    private final JwtTokens jwt;
    private final String serviceKey;

    public AuthorityClient(URI authOrigin, JwtTokens jwt, String serviceKey) {
        var transport = new SimpleClientHttpRequestFactory();
        transport.setConnectTimeout(Duration.ofSeconds(2));
        transport.setReadTimeout(Duration.ofSeconds(3));
        this.client = RestClient.builder().baseUrl(authOrigin.toString()).requestFactory(transport).build();
        this.jwt = jwt;
        this.serviceKey = serviceKey;
    }

    public Caller require(String authorization, String traceId, Permission permission, Predicate<Caller> objectAllowed) {
        Caller caller = resolve(authorization, traceId);
        if ((permission != null && !caller.permissions().contains(permission)) || !objectAllowed.test(caller)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        }
        return caller;
    }

    public Caller resolve(String authorization, String traceId) {
        var claims = jwt.verify(authorization);
        if (serviceKey.length() < 32) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
        try {
            Caller result = client.get().uri(INTERNAL_PATH)
                    .header("Authorization", authorization).header(SERVICE_HEADER, serviceKey)
                    .header(TraceFilter.HEADER, traceId)
                    .retrieve().body(Caller.class);
            if (result == null || !claims.accountId().equals(result.accountId())) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
            return result;
        } catch (RestClientResponseException error) {
            if (error.getStatusCode().value() == 401) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
            }
            if (error.getStatusCode().value() == 403) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        } catch (RestClientException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    public static boolean matchesSecret(String expected, String supplied) {
        return expected.length() >= 32 && supplied != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8));
    }
}
