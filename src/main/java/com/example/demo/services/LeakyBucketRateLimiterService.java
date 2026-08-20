package com.example.demo.services;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class LeakyBucketRateLimiterService implements RateLimiter {
    private final long capacity;
    private final double leakRate;
    private final int maxKeys;
    private final ConcurrentHashMap<String, BucketState> buckets;
    public static final int MAX_LEAK_RATE = (int) 1e6;
    public static final int MAX_BUCKET_CAPACITY = (int) 1e6;
    public static final int DEFAULT_MAX_KEYS = 10_000;

    private record BucketState(double water, long lastLeakTime) {}

    public LeakyBucketRateLimiterService(long capacity, double leakRate) {
        this(capacity, leakRate, DEFAULT_MAX_KEYS);
    }

    public LeakyBucketRateLimiterService(long capacity, double leakRate, int maxKeys) {
        if (capacity <= 0 || capacity > MAX_BUCKET_CAPACITY)
            throw new IllegalArgumentException("capacity must be greater than 0");

        if (leakRate <= 0 || leakRate > MAX_LEAK_RATE)
            throw new IllegalArgumentException("leak rate must be greater than 0");

        if (maxKeys <= 0)
            throw new IllegalArgumentException("maxKeys must be greater than 0");

        this.capacity = capacity;
        this.leakRate = leakRate;
        this.maxKeys = maxKeys;
        this.buckets = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (key == null)
            throw new IllegalArgumentException("key cannot be null");

        long currentTime = System.nanoTime();
        AtomicReference<RateLimiterResult> result = new AtomicReference<>();

        buckets.compute(key, (k, state) -> {
            if (state == null) {
                result.set(new RateLimiterResult(true, 0L));
                return new BucketState(1.0, currentTime);
            }

            long elapsedNanos = currentTime - state.lastLeakTime();
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double leaked = elapsedSeconds * leakRate;
            double water = Math.max(0.0, state.water() - leaked);

            if (water + 1.0 > capacity) {
                double excess = water + 1.0 - capacity;
                long retryAfterMillis = (long) Math.ceil((excess / leakRate) * 1000.0);
                result.set(new RateLimiterResult(false, retryAfterMillis));
                return new BucketState(water, currentTime);
            }

            water += 1.0;
            result.set(new RateLimiterResult(true, 0L));
            return new BucketState(water, currentTime);
        });
        evictIfNeeded();
        return result.get();
    }

    @Override
    public int getActiveKeyCount() { return buckets.size(); }

    @Override
    public long getEstimatedMemoryBytes() { return (long) buckets.size() * 88; }

    private void evictIfNeeded() {
        while (buckets.size() > maxKeys) {
            String oldestKey = null;
            long oldestTime = Long.MAX_VALUE;

            for (var entry : buckets.entrySet()) {
                long time = entry.getValue().lastLeakTime();
                if (time < oldestTime) {
                    oldestTime = time;
                    oldestKey = entry.getKey();
                }
            }

            if (oldestKey == null) break;
            buckets.remove(oldestKey);
        }
    }
}
