package com.asp.search.infrastructure.search;

import com.asp.search.domain.OutputSearch.Bucket;
import com.asp.search.domain.OutputSearch.Criteria;
import com.asp.search.domain.OutputSearch.Facet;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 热点分面缓存：本地 L1 承载同机高频命中，Redis L2 跨重启/实例共享。
 * Redis 故障时自动降级回本地缓存与 ES 聚合，不影响检索可用性。
 */
@Component
class FacetCache {
    private static final int MAX_LOCAL = 512;
    private static final long LOCAL_TTL_NANOS = 2_000_000_000L;
    private static final long REDIS_BACKOFF_NANOS = 5_000_000_000L;

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final String prefix;
    private final long ttlNanos;
    private final ConcurrentHashMap<String, LocalEntry> local = new ConcurrentHashMap<>();
    private volatile long redisBackoffUntil;

    @Autowired
    FacetCache(StringRedisTemplate redis, ObjectMapper mapper,
               @Value("${asp.search.redis-prefix:asp:search:}") String prefix,
               @Value("${asp.search.facet-cache-ttl-seconds:300}") long ttlSeconds) {
        this(redis, mapper, prefix, ttlSeconds, LOCAL_TTL_NANOS);
    }

    FacetCache(StringRedisTemplate redis, ObjectMapper mapper, String prefix,
               long ttlSeconds, long localTtlNanos) {
        this.redis = redis;
        this.mapper = mapper;
        this.prefix = prefix == null ? "" : prefix;
        this.ttlNanos = Math.max(0, ttlSeconds) * 1_000_000_000L;
        this.localTtlNanos = Math.min(this.ttlNanos, Math.max(0, localTtlNanos));
    }

    private final long localTtlNanos;

    static FacetCache disabled() {
        return new FacetCache(null, new ObjectMapper(), "", 0, 0);
    }

    /** 命中时返回按请求分面裁剪后的不可变映射；未命中返回 null。 */
    Map<Facet, List<Bucket>> get(String generation, Criteria criteria, List<Facet> facets) {
        if (ttlNanos <= 0 || facets.isEmpty()) {
            return null;
        }
        String key = key(generation, criteria, facets);
        long now = System.nanoTime();
        var entry = local.get(key);
        if (entry != null) {
            if (now < entry.expiresAt()) {
                return entry.facets();
            }
            local.remove(key, entry);
        }
        if (redis == null || now < redisBackoffUntil) {
            return null;
        }
        try {
            String raw = redis.opsForValue().get(prefix + "facet:" + key);
            if (raw == null) {
                return null;
            }
            var decoded = decode(raw, facets);
            if (decoded != null && localTtlNanos > 0) {
                local.put(key, new LocalEntry(decoded, now + localTtlNanos));
                trimLocal();
            }
            return decoded;
        } catch (RuntimeException unavailable) {
            // Redis 不可用时短期熔断，避免每个检索请求都等待连接超时。
            redisBackoffUntil = now + REDIS_BACKOFF_NANOS;
            return null;
        }
    }

    void put(String generation, Criteria criteria, List<Facet> facets, Map<Facet, List<Bucket>> values) {
        if (ttlNanos <= 0 || facets.isEmpty()) {
            return;
        }
        String key = key(generation, criteria, facets);
        Map<Facet, List<Bucket>> stored = new EnumMap<>(Facet.class);
        for (Facet facet : facets) {
            stored.put(facet, List.copyOf(values.getOrDefault(facet, List.of())));
        }
        Map<Facet, List<Bucket>> immutable = Map.copyOf(stored);
        long now = System.nanoTime();
        if (localTtlNanos > 0) {
            local.put(key, new LocalEntry(immutable, now + localTtlNanos));
            trimLocal();
        }
        if (redis == null || now < redisBackoffUntil) {
            return;
        }
        try {
            Map<String, List<Bucket>> wire = new java.util.LinkedHashMap<>();
            stored.forEach((facet, buckets) -> wire.put(facet.name(), buckets));
            redis.opsForValue().set(prefix + "facet:" + key, mapper.writeValueAsString(wire),
                    java.time.Duration.ofNanos(ttlNanos));
        } catch (JsonProcessingException | RuntimeException unavailable) {
            redisBackoffUntil = now + REDIS_BACKOFF_NANOS;
        }
    }

    private Map<Facet, List<Bucket>> decode(String raw, List<Facet> requested) {
        try {
            Map<String, List<Bucket>> wire = mapper.readValue(raw, new TypeReference<>() {});
            Map<Facet, List<Bucket>> decoded = new EnumMap<>(Facet.class);
            for (Facet facet : requested) {
                List<Bucket> buckets = wire.get(facet.name());
                decoded.put(facet, buckets == null ? List.of() : List.copyOf(buckets));
            }
            return Map.copyOf(decoded);
        } catch (JsonProcessingException | RuntimeException invalid) {
            return null;
        }
    }

    private void trimLocal() {
        if (local.size() <= MAX_LOCAL) {
            return;
        }
        long now = System.nanoTime();
        local.entrySet().removeIf(entry -> now >= entry.getValue().expiresAt());
        if (local.size() > MAX_LOCAL) {
            local.clear();
        }
    }

    static String key(String generation, Criteria criteria, List<Facet> facets) {
        StringBuilder raw = new StringBuilder();
        append(raw, generation);
        append(raw, criteria.q());
        criteria.types().stream().sorted().forEach(value -> append(raw, value));
        raw.append('|');
        criteria.fields().stream().sorted().forEach(value -> append(raw, value));
        raw.append('|');
        criteria.institutions().stream().sorted().forEach(value -> append(raw, value));
        raw.append('|').append(criteria.yearFrom()).append('|').append(criteria.yearTo());
        raw.append('|').append(criteria.searchIn()).append('|').append(criteria.includeMock());
        facets.stream().distinct().sorted().forEach(facet -> raw.append('|').append(facet.name()));
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.toString().getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void append(StringBuilder raw, String value) {
        raw.append(value == null ? 0 : value.length()).append(':').append(value == null ? "" : value).append('|');
    }

    private record LocalEntry(Map<Facet, List<Bucket>> facets, long expiresAt) {}
}