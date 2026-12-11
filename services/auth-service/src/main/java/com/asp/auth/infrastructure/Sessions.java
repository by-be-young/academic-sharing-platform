package com.asp.auth.infrastructure;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/** Redis 保存会话和令牌摘要。轮换、重用撤销与退出在单个脚本内原子完成。 */
@Repository
public class Sessions {
    public static final long IDLE_SECONDS = Duration.ofDays(7).toSeconds();
    private static final Duration ABSOLUTE = Duration.ofDays(30);
    private static final DefaultRedisScript<Long> OPEN = script("""
            redis.call('HSET', KEYS[1], 'account', ARGV[1], 'version', ARGV[2],
                'csrf', ARGV[3], 'current', ARGV[4], 'absolute', ARGV[5])
            redis.call('PEXPIREAT', KEYS[1], ARGV[6])
            return 1
            """);
    private static final DefaultRedisScript<Long> CHANGE = script("""
            local current = redis.call('HGET', KEYS[1], 'current')
            if not current then return 0 end
            if redis.call('HGET', KEYS[1], 'csrf') ~= ARGV[2] then return 2 end
            if current ~= ARGV[1] then
                if ARGV[3] ~= '' and redis.call('HEXISTS', KEYS[1], 'used:' .. ARGV[1]) == 1 then
                    redis.call('DEL', KEYS[1])
                    return 3
                end
                return 0
            end
            if ARGV[3] == '' then
                redis.call('DEL', KEYS[1])
            else
                redis.call('HSET', KEYS[1], 'current', ARGV[3], 'used:' .. ARGV[1], '1')
                local absolute = tonumber(redis.call('HGET', KEYS[1], 'absolute'))
                redis.call('PEXPIREAT', KEYS[1], math.min(absolute, tonumber(ARGV[4])))
            end
            return 1
            """);
    private static final DefaultRedisScript<Long> ATTEMPT = script("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
            return count
            """);
    private final StringRedisTemplate redis;
    private final Clock clock;

    public Sessions(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public void open(String id, String accountId, long version, String csrf, String token) {
        redis.execute(OPEN, List.of(session(id)), accountId, Long.toString(version), digest(csrf), digest(token),
                Long.toString(clock.instant().plus(ABSOLUTE).toEpochMilli()), idleDeadline());
    }

    public Optional<Snapshot> find(String id) {
        Map<Object, Object> fields = redis.opsForHash().entries(session(id));
        if (fields.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new Snapshot((String) fields.get("account"), Long.parseLong((String) fields.get("version")),
                (String) fields.get("csrf"), Long.parseLong((String) fields.get("absolute"))));
    }

    public Change rotate(String id, String csrf, String oldToken, String newToken) {
        return change(id, csrf, oldToken, digest(newToken));
    }

    public Change revoke(String id, String csrf, String token) {
        return change(id, csrf, token, "");
    }

    private Change change(String id, String csrf, String token, String replacement) {
        Long status = redis.execute(CHANGE, List.of(session(id)), digest(token), digest(csrf), replacement, idleDeadline());
        return switch (status.intValue()) {
            case 1 -> Change.OK;
            case 2 -> Change.CSRF;
            case 3 -> Change.REUSED;
            default -> Change.INVALID;
        };
    }

    public long attempt(String bucket, long windowSeconds) {
        return redis.execute(ATTEMPT, List.of(rate(bucket)), Long.toString(windowSeconds));
    }

    public void clearAttempts(String bucket) {
        redis.delete(rate(bucket));
    }

    public long retryAfter(String bucket) {
        return Math.max(1, redis.getExpire(rate(bucket)));
    }

    public boolean csrfMatches(Snapshot snapshot, String csrf) {
        return csrf != null && MessageDigest.isEqual(snapshot.csrfHash().getBytes(StandardCharsets.US_ASCII),
                digest(csrf).getBytes(StandardCharsets.US_ASCII));
    }

    public long cookieLifetime(long absolute) {
        return Math.max(0, Math.min(IDLE_SECONDS, (absolute - clock.millis()) / 1000));
    }

    private String idleDeadline() {
        return Long.toString(clock.instant().plusSeconds(IDLE_SECONDS).toEpochMilli());
    }

    private static String session(String id) { return "asp:auth:session:" + id; }

    private static String rate(String bucket) { return "asp:auth:login:" + digest(bucket); }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static DefaultRedisScript<Long> script(String source) {
        return new DefaultRedisScript<>(source, Long.class);
    }

    public record Snapshot(String accountId, long version, String csrfHash, long absolute) {}
    public enum Change { OK, CSRF, REUSED, INVALID }
}
