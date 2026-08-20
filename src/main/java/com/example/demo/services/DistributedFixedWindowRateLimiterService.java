package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.List;

public class DistributedFixedWindowRateLimiterService implements RateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:fw:";
    private static final long WINDOW_SECONDS = 1;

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
    private final StringRedisTemplate redisTemplate;
    private final RedisScript<List> redisScript;

    public DistributedFixedWindowRateLimiterService(int serviceRate, StringRedisTemplate redisTemplate) {
        if (serviceRate < 0 || serviceRate > 1_000_000)
            throw new RuntimeException("service rate must be a number between 0 and 1000000");
        this.serviceRate = serviceRate;
        this.redisTemplate = redisTemplate;
        this.redisScript = RedisScript.of(LUA_SCRIPT, List.class);
    }

    @Override
    @SuppressWarnings("unchecked")
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long nowSeconds = System.currentTimeMillis() / 1000;
        List<Long> result = redisTemplate.execute(
                redisScript,
                Collections.singletonList(KEY_PREFIX + key),
                String.valueOf(nowSeconds),
                String.valueOf(serviceRate)
        );

        if (result == null || result.size() < 2)
            throw new RuntimeException("Unexpected Redis response");

        boolean allowed = result.get(0) == 1L;
        long retryTime = result.get(1) == 1L ? 1000L : 0L;
        return new RateLimiterResult(allowed, retryTime);
    }
}
