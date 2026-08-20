package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.Collections;
import java.util.List;

public class DistributedSlidingWindowRateLimiterService implements RateLimiter {
    private static final String KEY_PREFIX = "ratelimiter:sw:";
    private static final long WINDOW_SIZE_MS = 1000L;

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
    private final StringRedisTemplate redisTemplate;
    private final RedisScript<List> redisScript;

    public DistributedSlidingWindowRateLimiterService(int serviceRate, StringRedisTemplate redisTemplate) {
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

        long nowMs = System.currentTimeMillis();
        List<Long> result = redisTemplate.execute(
                redisScript,
                Collections.singletonList(KEY_PREFIX + key),
                String.valueOf(nowMs),
                String.valueOf(serviceRate)
        );

        if (result == null || result.size() < 2)
            throw new RuntimeException("Unexpected Redis response");

        boolean allowed = result.get(0) == 1L;
        long retryTime = result.get(1) == 1L ? 1000L : 0L;
        return new RateLimiterResult(allowed, retryTime);
    }
}
