package com.asp.auth.infrastructure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.SetOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;

/** 验证限流按账号失败次数与来源涉及的不同账号数分别判定，成功只清账号计数。 */
class RedisSessionsTest {
    StringRedisTemplate redis = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    ValueOperations<String, String> values = mock(ValueOperations.class);
    @SuppressWarnings("unchecked")
    SetOperations<String, String> sets = mock(SetOperations.class);
    RedisSessions sessions = new RedisSessions(redis, "asp:auth:");

    @BeforeEach void setup() {
        when(redis.opsForValue()).thenReturn(values);
        when(redis.opsForSet()).thenReturn(sets);
    }

    @Test void singleAccountFailuresDoNotBlockOtherAccountsFromSource() {
        when(values.get("asp:auth:failure:account:1")).thenReturn("5");
        when(redis.getExpire("asp:auth:failure:account:1")).thenReturn(321L);
        when(sets.size("asp:auth:failure-source:source:ip")).thenReturn(1L);

        assertEquals(321L, sessions.retryAfter("account:1", "source:ip", 5, 10));
        verify(redis, org.mockito.Mockito.never()).getExpire("asp:auth:failure-source:source:ip");
    }

    @Test void sourceBlockedOnlyWhenDistinctFailedAccountsReachLimit() {
        when(values.get("asp:auth:failure:account:1")).thenReturn("1");
        when(sets.size("asp:auth:failure-source:source:ip")).thenReturn(10L);
        when(redis.getExpire("asp:auth:failure-source:source:ip")).thenReturn(456L);

        assertEquals(456L, sessions.retryAfter("account:1", "source:ip", 5, 10));
    }

    @Test void failureRecordsAccountCounterAndSourceAccountSet() {
        sessions.failed("account:1", "source:ip", 900L);
        verify(redis).execute(any(RedisScript.class),
            eq(List.of("asp:auth:failure:account:1", "asp:auth:failure-source:source:ip")),
            eq("900"), eq("account:1"));
    }

    @Test void successClearsOnlyAccountCounterNotSourceSet() {
        sessions.succeeded("account:1");
        verify(redis).delete(List.of("asp:auth:failure:account:1"));
    }
}