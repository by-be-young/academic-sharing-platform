package com.asp.search.application;

import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.Request;
import com.asp.search.domain.OutputSearch.InvalidQuery;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

/** 签名覆盖查询、公开可见范围、PIT、排序值和时限，服务端可无状态验证。 */
@Component
class SearchCursor {
    private static final Duration MAX_AGE = Duration.ofMinutes(15);
    private static final Duration KEEP_ALIVE = Duration.ofMinutes(2);
    private static final String ALGORITHM = "HmacSHA256";
    private final SecretKeySpec key;
    private final ObjectMapper mapper;

    SearchCursor(ObjectMapper mapper, @Value("${asp.search.cursor-key}") String configuredKey) {
        this.mapper = mapper;
        byte[] bytes = configuredKey.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0) {
            bytes = new SecureRandom().generateSeed(32);
        }
        key = new SecretKeySpec(bytes, ALGORITHM);
    }

    String key(Criteria criteria) {
        return encode64(sign(json(new Query("public", criteria))));
    }

    /** 弱验证器绑定实际结果和快照，最多复用半个游标空闲期。每次仍先校验当前索引代次。 */
    String pageTag(Request request, SearchOutputs.Slice slice, Instant now) {
        long window = KEEP_ALIVE.toSeconds() / 2;
        long period = (now.getEpochSecond() + Math.floorMod(request.hashCode(), window)) / window;
        return "W/\"" + encode64(sign(json(new PageKey(request, slice, period)))) + "\"";
    }

    private record PageKey(Request request, SearchOutputs.Slice slice, long period) {}

    String encode(State state) {
        byte[] payload = json(state);
        return encode64(payload) + "." + encode64(sign(payload));
    }

    State decode(String token, String queryKey, Instant now) {
        int separator = token.indexOf('.');
        if (separator <= 0) {
            throw new InvalidQuery("cursor", "invalid_cursor_restart_search");
        }
        State state;
        try {
            byte[] payload = Base64.getUrlDecoder().decode(token.substring(0, separator));
            byte[] mac = Base64.getUrlDecoder().decode(token.substring(separator + 1));
            if (!MessageDigest.isEqual(mac, sign(payload))) {
                throw new InvalidQuery("cursor", "invalid_cursor_restart_search");
            }
            state = mapper.readValue(payload, State.class);
        } catch (IllegalArgumentException | IOException invalid) {
            throw new InvalidQuery("cursor", "invalid_cursor_restart_search");
        }
        if (!state.queryKey().equals(queryKey)) {
            throw new InvalidQuery("cursor", "query_changed_restart_search");
        }
        if (!now.isBefore(state.first().plus(MAX_AGE)) || !now.isBefore(state.last().plus(KEEP_ALIVE))) {
            throw new InvalidQuery("cursor", "expired_cursor_restart_search");
        }
        return state;
    }

    private byte[] json(Object value) {
        try {
            return mapper.writeValueAsBytes(value);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot serialize search cursor", failure);
        }
    }

    private byte[] sign(byte[] content) {
        try {
            var mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(content);
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("Cannot sign search cursor", failure);
        }
    }

    private static String encode64(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    record State(String pit, String queryKey, JsonNode after, long seen, Instant first, Instant last) {}
    private record Query(String scope, Criteria criteria) {}
}
