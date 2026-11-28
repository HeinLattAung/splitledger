package com.splitledger.common.idempotency;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

/**
 * Redis-backed store. {@code reserve} is {@code SET NX PX}; the compare-and-set and
 * compare-and-delete are small Lua scripts so check and write happen as one atomic step.
 */
public class RedisIdempotencyStore implements IdempotencyStore {

    private static final RedisScript<Long> COMPARE_AND_SET = RedisScript.of("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              redis.call('SET', KEYS[1], ARGV[2], 'PX', ARGV[3])
              return 1
            end
            return 0
            """, Long.class);

    private static final RedisScript<Long> COMPARE_AND_DELETE = RedisScript.of("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then
              return redis.call('DEL', KEYS[1])
            end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    public RedisIdempotencyStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean reserve(String key, String value, Duration ttl) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, value, ttl));
    }

    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(redis.opsForValue().get(key));
    }

    @Override
    public boolean complete(String key, String expected, String newValue, Duration ttl) {
        Long result = redis.execute(COMPARE_AND_SET, List.of(key), expected, newValue,
                String.valueOf(ttl.toMillis()));
        return result != null && result == 1L;
    }

    @Override
    public void release(String key, String expected) {
        redis.execute(COMPARE_AND_DELETE, List.of(key), expected);
    }
}
