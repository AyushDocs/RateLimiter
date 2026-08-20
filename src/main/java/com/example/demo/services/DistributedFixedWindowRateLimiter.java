package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;

public class DistributedFixedWindowRateLimiter extends AbstractDistributedRateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:fw:";

    // Lua runs atomically in Redis — no race between concurrent app instances.
    private static final String LUA_SCRIPT = """
        local key = KEYS[1]
        local now = tonumber(ARGV[1])
        local limit = tonumber(ARGV[2])

        local data = redis.call('HMGET', key, 'window', 'count')
        local window = tonumber(data[1])
        local count = tonumber(data[2])

        if window == nil or window < now then
            redis.call('HSET', key, 'window', now, 'count', 1)
            redis.call('EXPIRE', key, 10)
            return {1, 0}
        end

        if count >= limit then
            return {0, 1}
        end

        redis.call('HINCRBY', key, 'count', 1)
        redis.call('EXPIRE', key, 10)
        return {1, 0}
        """;

    private final int serviceRate;

    public DistributedFixedWindowRateLimiter(int serviceRate, StringRedisTemplate redisTemplate) {
        super(LUA_SCRIPT, redisTemplate);
        RateLimitConstants.requireValidServiceRate(serviceRate);
        this.serviceRate = serviceRate;
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long nowSeconds = System.currentTimeMillis() / 1000;
        return executeScript(KEY_PREFIX, key,
                String.valueOf(nowSeconds),
                String.valueOf(serviceRate));
    }
}
