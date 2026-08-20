package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;

public class DistributedTokenBucketRateLimiter extends AbstractDistributedRateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:tb:";

    // Lua runs atomically in Redis — no race between concurrent app instances.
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

    public DistributedTokenBucketRateLimiter(long capacity, double refillRate, StringRedisTemplate redisTemplate) {
        super(LUA_SCRIPT, redisTemplate);
        RateLimitConstants.requireValidCapacity(capacity);
        RateLimitConstants.requireValidRate(refillRate, "refill rate");
        this.capacity = capacity;
        this.refillRate = refillRate;
    }

    @Override
    public RateLimiterResult allow(String key) {
        long nowMs = System.currentTimeMillis();
        return executeScript(KEY_PREFIX, key,
                String.valueOf(nowMs),
                String.valueOf(capacity),
                String.valueOf(refillRate));
    }
}
