package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class FixedWindowRateLimiterService implements RateLimiter {
    private final int serviceRate;
    private final int maxKeys;
    public static final int MAX_SERVICE_RATE = (int) 1e6;
    public static final int DEFAULT_MAX_KEYS = 10_000;
    private final ConcurrentHashMap<String, RateLimitState> rateLimitState;

    private record RateLimitState(long windowStart, long requestCount, long lastAccessNanos) {}

    public FixedWindowRateLimiterService(int serviceRate) {
        this(serviceRate, DEFAULT_MAX_KEYS);
    }

    public FixedWindowRateLimiterService(int serviceRate, int maxKeys) {
        if (serviceRate < 0 || serviceRate > MAX_SERVICE_RATE)
            throw new RuntimeException("service rate must be a number between 0 and " + MAX_SERVICE_RATE);
        if (maxKeys <= 0)
            throw new RuntimeException("maxKeys must be greater than 0");
        this.serviceRate = serviceRate;
        this.maxKeys = maxKeys;
        this.rateLimitState = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long currentTime = System.currentTimeMillis() / 1000;
        long now = System.nanoTime();
        AtomicReference<RateLimiterResult> result = new AtomicReference<>();
        rateLimitState.compute(key, (k, state) -> {
            if (state == null) {
                result.set(new RateLimiterResult(true, 0L));
                return new RateLimitState(currentTime, 1L, now);
            }
            long windowStart = state.windowStart();
            long requestCount = state.requestCount();
            if (windowStart < currentTime) {
                result.set(new RateLimiterResult(true, 0L));
                return new RateLimitState(currentTime, 1L, now);
            }
            if (windowStart > currentTime) {
                throw new RuntimeException(
                    "how is your request time less than your last request time"
                );
            }
            if (requestCount >= serviceRate) {
                result.set(new RateLimiterResult(false, 1L));
                return new RateLimitState(windowStart, requestCount, now);
            }
            result.set(new RateLimiterResult(true, 0L));
            return new RateLimitState(
                windowStart,
                requestCount + 1,
                now
            );
        });
        evictIfNeeded();
        return result.get();
    }

    @Override
    public int getActiveKeyCount() { return rateLimitState.size(); }

    @Override
    public long getEstimatedMemoryBytes() { return (long) rateLimitState.size() * 104; }

    private void evictIfNeeded() {
        while (rateLimitState.size() > maxKeys) {
            String oldestKey = null;
            long oldestTime = Long.MAX_VALUE;

            for (var entry : rateLimitState.entrySet()) {
                long time = entry.getValue().lastAccessNanos();
                if (time < oldestTime) {
                    oldestTime = time;
                    oldestKey = entry.getKey();
                }
            }

            if (oldestKey == null) break;
            rateLimitState.remove(oldestKey);
        }
    }
}
