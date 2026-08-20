package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;

public class DistributedSlidingWindowRateLimiter extends AbstractDistributedRateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:sw:";

    // Lua runs atomically in Redis — no race between concurrent app instances.
    private static final String LUA_SCRIPT = """
        local key = KEYS[1]
        local now = tonumber(ARGV[1])
        local limit = tonumber(ARGV[2])
        local windowStart = now - 1000

        redis.call('ZREMRANGEBYSCORE', key, '-inf', windowStart)

        local count = redis.call('ZCARD', key)

        if count >= limit then
            return {0, 1}
        end

        redis.call('ZADD', key, now, now .. '-' .. math.random(1000000))
        redis.call('PEXPIRE', key, 10000)
        return {1, 0}
        """;

    private final int serviceRate;

    public DistributedSlidingWindowRateLimiter(int serviceRate, StringRedisTemplate redisTemplate) {
        super(LUA_SCRIPT, redisTemplate);
        RateLimitConstants.requireValidServiceRate(serviceRate);
        this.serviceRate = serviceRate;
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long nowMs = System.currentTimeMillis();
        return executeScript(KEY_PREFIX, key,
                String.valueOf(nowMs),
                String.valueOf(serviceRate));
    }
}
