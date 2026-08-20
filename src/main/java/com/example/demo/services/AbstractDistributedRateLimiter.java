package com.example.demo.services;

import java.util.Collections;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

public abstract class AbstractDistributedRateLimiter implements RateLimiter {
    protected final StringRedisTemplate redisTemplate;
    // Lua scripts run atomically inside Redis (single-threaded), so check-and-modify
    // operations cannot race between multiple app instances sharing the same key.
    @SuppressWarnings("rawtypes")
    protected final RedisScript<List> redisScript;

    protected AbstractDistributedRateLimiter(String luaScript, StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.redisScript = RedisScript.of(luaScript, List.class);
    }

    @SuppressWarnings("unchecked")
    protected RateLimiterResult executeScript(String keyPrefix, String key, String... args) {
        if (key == null)
            throw new IllegalArgumentException("key cannot be null");
        final List<Long> result = redisTemplate.execute(redisScript,
                Collections.singletonList(keyPrefix + key), (Object[]) args);

        if (result == null || result.size() < 2)
            throw new IllegalStateException("Unexpected Redis response: " + result);

        boolean allowed = result.get(0) == 1L;
        long retryTime = parseRetryTime(result);
        return new RateLimiterResult(allowed, retryTime);
    }

    protected long parseRetryTime(List<Long> result) {
        return result.get(1) == 1L ? 1000L : 0L;
    }
}
