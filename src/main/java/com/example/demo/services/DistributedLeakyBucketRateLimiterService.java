package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.List;

public class DistributedLeakyBucketRateLimiterService implements RateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:lb:";

    private static final String LUA_SCRIPT = """
        local key = KEYS[1]
        local nowMs = tonumber(ARGV[1])
        local capacity = tonumber(ARGV[2])
        local leakRate = tonumber(ARGV[3])

        local data = redis.call('HMGET', key, 'water', 'last_leak')
        local water = tonumber(data[1])
        local lastLeak = tonumber(data[2])

        if water == nil then
            redis.call('HSET', key, 'water', 1.0, 'last_leak', nowMs)
            redis.call('EXPIRE', key, 600)
            return {1, 0}
        end

        local elapsedMs = nowMs - lastLeak
        local elapsedSec = elapsedMs / 1000.0
        local leaked = elapsedSec * leakRate
        water = math.max(0.0, water - leaked)

        if water + 1.0 > capacity then
            local excess = water + 1.0 - capacity
            local retryAfterMs = math.ceil((excess / leakRate) * 1000.0)
            redis.call('HSET', key, 'water', water, 'last_leak', nowMs)
            redis.call('EXPIRE', key, 600)
            return {0, retryAfterMs}
        end

        water = water + 1.0
        redis.call('HSET', key, 'water', water, 'last_leak', nowMs)
        redis.call('EXPIRE', key, 600)
        return {1, 0}
        """;

    private final long capacity;
    private final double leakRate;
    private final StringRedisTemplate redisTemplate;
    private final RedisScript<List> redisScript;

    public DistributedLeakyBucketRateLimiterService(long capacity, double leakRate, StringRedisTemplate redisTemplate) {
        if (capacity <= 0 || capacity > 1_000_000)
            throw new IllegalArgumentException("capacity must be greater than 0");
        if (leakRate <= 0 || leakRate > 1_000_000)
            throw new IllegalArgumentException("leak rate must be greater than 0");
        this.capacity = capacity;
        this.leakRate = leakRate;
        this.redisTemplate = redisTemplate;
        this.redisScript = RedisScript.of(LUA_SCRIPT, List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RateLimiterResult allow(String key) {
        if (key == null)
            throw new IllegalArgumentException("key cannot be null");

        long nowMs = System.currentTimeMillis();
        List<Long> result = redisTemplate.execute(
                redisScript,
                Collections.singletonList(KEY_PREFIX + key),
                String.valueOf(nowMs),
                String.valueOf(capacity),
                String.valueOf(leakRate)
        );

        if (result == null || result.size() < 2)
            throw new RuntimeException("Unexpected Redis response");

        boolean allowed = result.get(0) == 1L;
        long retryTime = result.get(1) == 1L ? result.get(1) : 0L;
        return new RateLimiterResult(allowed, retryTime);
    }
}
