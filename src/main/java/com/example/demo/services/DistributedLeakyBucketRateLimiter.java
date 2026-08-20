package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.List;

public class DistributedLeakyBucketRateLimiter extends AbstractDistributedRateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:lb:";

    // Lua runs atomically in Redis — no race between concurrent app instances.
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

    public DistributedLeakyBucketRateLimiter(long capacity, double leakRate, StringRedisTemplate redisTemplate) {
        super(LUA_SCRIPT, redisTemplate);
        RateLimitConstants.requireValidCapacity(capacity);
        RateLimitConstants.requireValidRate(leakRate, "leak rate");
        this.capacity = capacity;
        this.leakRate = leakRate;
    }

    @Override
    protected long parseRetryTime(List<Long> result) {
        return result.get(1);
    }

    @Override
    public RateLimiterResult allow(String key) {
        long nowMs = System.currentTimeMillis();
        return executeScript(KEY_PREFIX, key,
                String.valueOf(nowMs),
                String.valueOf(capacity),
                String.valueOf(leakRate));
    }
}
