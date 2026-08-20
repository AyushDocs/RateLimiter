package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.List;

public class DistributedTokenBucketRateLimiterService implements RateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:tb:";

    private static final String LUA_SCRIPT = """
        local key = KEYS[1]
        local nowMs = tonumber(ARGV[1])
        local capacity = tonumber(ARGV[2])
        local refillRate = tonumber(ARGV[3])

        local data = redis.call('HMGET', key, 'tokens', 'last_refill')
        local tokens = tonumber(data[1])
        local lastRefill = tonumber(data[2])

        if tokens == nil then
            redis.call('HSET', key, 'tokens', capacity - 1, 'last_refill', nowMs)
            redis.call('EXPIRE', key, 600)
            return {1, 0}
        end

        local elapsedMs = nowMs - lastRefill
        local elapsedSec = elapsedMs / 1000.0
        tokens = math.min(capacity, tokens + elapsedSec * refillRate)

        if tokens < 1.0 then
            redis.call('HSET', key, 'tokens', tokens, 'last_refill', nowMs)
            redis.call('EXPIRE', key, 600)
            return {0, 1}
        end

        tokens = tokens - 1.0
        redis.call('HSET', key, 'tokens', tokens, 'last_refill', nowMs)
        redis.call('EXPIRE', key, 600)
        return {1, 0}
        """;

    private final long capacity;
    private final double refillRate;
    private final StringRedisTemplate redisTemplate;
    private final RedisScript<List> redisScript;

    public DistributedTokenBucketRateLimiterService(long capacity, double refillRate, StringRedisTemplate redisTemplate) {
        if (capacity <= 0 || capacity > 1_000_000)
            throw new IllegalArgumentException("capacity must be greater than 0 and less than 1e6");
        if (refillRate <= 0 || refillRate > 1_000_000)
            throw new IllegalArgumentException("refill rate must be greater than 0 and less than 1e6");
        this.capacity = capacity;
        this.refillRate = refillRate;
        this.redisTemplate = redisTemplate;
        this.redisScript = RedisScript.of(LUA_SCRIPT, List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RateLimiterResult allow(String key) {
        long nowMs = System.currentTimeMillis();
        List<Long> result = redisTemplate.execute(
                redisScript,
                Collections.singletonList(KEY_PREFIX + key),
                String.valueOf(nowMs),
                String.valueOf(capacity),
                String.valueOf(refillRate)
        );

        if (result == null || result.size() < 2)
            throw new RuntimeException("Unexpected Redis response");

        boolean allowed = result.get(0) == 1L;
        long retryTime = result.get(1) == 1L ? 1000L : 0L;
        return new RateLimiterResult(allowed, retryTime);
    }
}
