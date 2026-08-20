package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class SlidingWindowRateLimiterService implements RateLimiter {
    private final int serviceRate;
    private final int maxKeys;
    public static final int MAX_SERVICE_RATE = (int) 1e6;
    public static final int DEFAULT_MAX_KEYS = 10_000;
    private static final long WINDOW_SIZE = 1000L;
    private final ConcurrentHashMap<String, RateLimitState> rateLimitState;

    private record RateLimitState(Deque<Long> timestamps, long lastAccessNanos) {}

    public SlidingWindowRateLimiterService(int serviceRate) {
        this(serviceRate, DEFAULT_MAX_KEYS);
    }

    public SlidingWindowRateLimiterService(int serviceRate, int maxKeys) {
        if (serviceRate < 0 || serviceRate > MAX_SERVICE_RATE) {
            throw new RuntimeException(
                "service rate must be a number between 0 and " + MAX_SERVICE_RATE
            );
        }
        if (maxKeys <= 0)
            throw new RuntimeException("maxKeys must be greater than 0");

        this.serviceRate = serviceRate;
        this.maxKeys = maxKeys;
        this.rateLimitState = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0) {
            return new RateLimiterResult(false, 10000L);
        }
        long currentTime = System.currentTimeMillis();
        long windowStart = currentTime - WINDOW_SIZE;
        long now = System.nanoTime();
        AtomicReference<RateLimiterResult> result = new AtomicReference<>();
        rateLimitState.compute(key, (k, state) -> {
            Deque<Long> timestamps;

            if (state == null) timestamps = new ArrayDeque<>(serviceRate);
            else timestamps = state.timestamps();

            while (!timestamps.isEmpty() && timestamps.peekFirst() <= windowStart)
                timestamps.pollFirst();

            if (timestamps.size() >= serviceRate) {
                result.set(new RateLimiterResult(false, 1L));
                return new RateLimitState(timestamps, now);
            }
            timestamps.addLast(currentTime);
            result.set(new RateLimiterResult(true, 0L));
            return new RateLimitState(timestamps, now);
        });
        evictIfNeeded();
        return result.get();
    }

    @Override
    public int getActiveKeyCount() { return rateLimitState.size(); }

    @Override
    public long getEstimatedMemoryBytes() { return (long) rateLimitState.size() * (72L + (long) serviceRate * 8); }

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
