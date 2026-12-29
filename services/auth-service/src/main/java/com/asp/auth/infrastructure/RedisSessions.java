package com.asp.auth.infrastructure;

import com.asp.auth.domain.Sessions;
import com.asp.commons.security.AuthFailure;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Repository;

/** Redis Lua 将校验、轮换、重用撤销合为一次原子操作；摘要映射保留至绝对到期。 */
@Repository
public class RedisSessions implements Sessions {
    private final StringRedisTemplate redis;
    private final String prefix;
    private static final DefaultRedisScript<Long> CREATE = new DefaultRedisScript<>("""
        if redis.call('EXISTS', KEYS[1]) == 1 then return 0 end
        redis.call('HSET', KEYS[1], 'uid', ARGV[1], 'ver', ARGV[2], 'absolute', ARGV[3],
            'current', ARGV[4], 'csrf', ARGV[5], 'last', ARGV[6], 'revoked', '0')
        redis.call('EXPIREAT', KEYS[1], ARGV[3])
        redis.call('SET', KEYS[2], ARGV[7], 'EXAT', ARGV[3])
        return 1
        """, Long.class);
    private static final DefaultRedisScript<String> ROTATE = new DefaultRedisScript<>("""
        local sid = redis.call('GET', KEYS[1])
        if not sid then return 'invalid' end
        local key = ARGV[1] .. 'session:' .. sid
        if redis.call('EXISTS', key) == 0 or redis.call('HGET', key, 'revoked') == '1' then return 'invalid' end
        if tonumber(redis.call('HGET', key, 'absolute')) <= tonumber(ARGV[2])
            or tonumber(redis.call('HGET', key, 'last')) + 604800 <= tonumber(ARGV[2]) then
            redis.call('HSET', key, 'revoked', '1')
            return 'invalid'
        end
        if redis.call('HGET', key, 'current') ~= ARGV[3] then
            redis.call('HSET', key, 'revoked', '1')
            return 'reused'
        end
        if redis.call('HGET', key, 'csrf') ~= ARGV[4] then return 'csrf' end
        if ARGV[7] == 'logout' then
            redis.call('HSET', key, 'revoked', '1')
        else
            redis.call('HSET', key, 'current', ARGV[5], 'csrf', ARGV[6], 'last', ARGV[2])
            redis.call('SET', KEYS[2], sid, 'EXAT', redis.call('HGET', key, 'absolute'))
        end
        return sid
        """, String.class);
    // 账号键按失败次数计数；来源键只记录失败涉及的账号集合，单个账号反复失败不会把同来源的其他账号一起限流。
    private static final DefaultRedisScript<Long> FAIL = new DefaultRedisScript<>("""
        local value = redis.call('INCR', KEYS[1])
        if value == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
        redis.call('SADD', KEYS[2], ARGV[2])
        if redis.call('TTL', KEYS[2]) < 0 then redis.call('EXPIRE', KEYS[2], ARGV[1]) end
        return 1
        """, Long.class);

    public RedisSessions(StringRedisTemplate redis, @Value("${asp.auth.redis-prefix:asp:auth:}") String prefix) {
        this.redis = redis; this.prefix = prefix;
    }
    @Override public void create(String sid, Session value, long now) {
        redis.execute(CREATE, List.of(prefix + "session:" + sid, prefix + "refresh:" + value.currentHash()),
            value.accountId(), Long.toString(value.tokenVersion()), Long.toString(value.absoluteExpiry()),
            value.currentHash(), value.csrfHash(), Long.toString(now), sid);
    }
    @Override
    public Rotation rotate(String oldHash, String csrfHash, String nextHash, String nextCsrf,
                           long now, boolean logout) {
        String sid = redis.execute(ROTATE, List.of(prefix + "refresh:" + oldHash, prefix + "refresh:" + nextHash),
            prefix, Long.toString(now), oldHash, csrfHash, nextHash, nextCsrf, logout ? "logout" : "refresh");
        if ("csrf".equals(sid)) throw new AuthFailure(403, "CSRF validation failed");
        if (sid == null || "invalid".equals(sid) || "reused".equals(sid)) {
            throw new AuthFailure(401, "Refresh session unavailable");
        }
        // 退出后仍读取会话的账号信息用于审计，读取结果不重新激活会话。
        return new Rotation(sid, read(sid));
    }
    private Session read(String sid) {
        Map<Object, Object> values = redis.opsForHash().entries(prefix + "session:" + sid);
        if (values.isEmpty()) throw new AuthFailure(401, "Session unavailable");
        return new Session((String) values.get("uid"), Long.parseLong((String) values.get("ver")),
            Long.parseLong((String) values.get("absolute")), (String) values.get("current"), (String) values.get("csrf"));
    }
    @Override public Session active(String sid, long now) {
        Map<Object, Object> values = redis.opsForHash().entries(prefix + "session:" + sid);
        if (values.isEmpty() || !"0".equals(values.get("revoked"))
            || Long.parseLong((String) values.get("absolute")) <= now
            || Long.parseLong((String) values.get("last")) + 604800 <= now) {
            throw new AuthFailure(401, "Session unavailable");
        }
        return read(sid);
    }
    @Override public void revoke(String sid) {
        redis.opsForHash().put(prefix + "session:" + sid, "revoked", "1");
    }
    @Override public long retryAfter(String accountKey, String sourceKey, int maximum, int sourceMaximum) {
        long retry = 0;
        String account = prefix + "failure:" + accountKey;
        String value = redis.opsForValue().get(account);
        if (value != null && Long.parseLong(value) >= maximum) {
            retry = Math.max(1, redis.getExpire(account));
        }
        String source = prefix + "failure-source:" + sourceKey;
        Long accounts = redis.opsForSet().size(source);
        if (accounts != null && accounts >= sourceMaximum) {
            retry = Math.max(retry, Math.max(1, redis.getExpire(source)));
        }
        return retry;
    }
    @Override public void failed(String accountKey, String sourceKey, long windowSeconds) {
        redis.execute(FAIL, List.of(prefix + "failure:" + accountKey, prefix + "failure-source:" + sourceKey),
            Long.toString(windowSeconds), accountKey);
    }
    @Override public void succeeded(String accountKey) {
        // 成功只清当前账号计数，不清来源集合，避免用自有账号登录抵消同来源的撞库记录。
        redis.delete(List.of(prefix + "failure:" + accountKey));
    }
}
