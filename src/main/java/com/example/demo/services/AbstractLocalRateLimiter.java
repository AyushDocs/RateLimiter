package com.example.demo.services;

import com.example.demo.domain.ObservableRateLimiter;
import com.example.demo.domain.RateLimiterResult;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public abstract class AbstractLocalRateLimiter<S> implements ObservableRateLimiter {
    protected final int maxKeys;
    protected final ConcurrentHashMap<String, S> stateMap;

    protected AbstractLocalRateLimiter(int maxKeys) {
        RateLimitConstants.requirePositiveKeys(maxKeys);
        this.maxKeys = maxKeys;
        this.stateMap = new ConcurrentHashMap<>();
    }

    protected abstract long lastAccessNanos(S state);

    protected abstract long bytesPerEntry();

    protected abstract RateLimiterResult computeAllow(String key);

    @Override
    public final RateLimiterResult allow(String key) {
        if (key == null)
            throw new IllegalArgumentException("key cannot be null");
        RateLimiterResult result = computeAllow(key);
        evictIfNeeded();
        return result;
    }

    protected void evictIfNeeded() {
        while (stateMap.size() > maxKeys) {
            String oldestKey = null;
            long oldestTime = Long.MAX_VALUE;

            for (var entry : stateMap.entrySet()) {
                long time = lastAccessNanos(entry.getValue());
                if (time < oldestTime) {
                    oldestTime = time;
                    oldestKey = entry.getKey();
                }
            }

            if (oldestKey == null) break;
            stateMap.remove(oldestKey);
        }
    }

    @Override
    public int getActiveKeyCount() { return stateMap.size(); }

    @Override
    public long getEstimatedMemoryBytes() { return (long) stateMap.size() * bytesPerEntry(); }
}
