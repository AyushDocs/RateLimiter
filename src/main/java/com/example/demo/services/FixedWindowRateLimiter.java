package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

public class FixedWindowRateLimiter extends AbstractLocalRateLimiter<FixedWindowRateLimiter.State> {
    private final int serviceRate;

    record State(long windowStart, long requestCount, long lastAccessNanos) {}

    public FixedWindowRateLimiter(int serviceRate, int maxKeys) {
        super(maxKeys);
        RateLimitConstants.requireValidServiceRate(serviceRate);
        this.serviceRate = serviceRate;
    }

    public FixedWindowRateLimiter(int serviceRate) {
        this(serviceRate, RateLimitConstants.DEFAULT_MAX_KEYS);
    }

    @Override
    protected long lastAccessNanos(State state) { return state.lastAccessNanos(); }

    @Override
    protected long bytesPerEntry() { return 104; }

        protected RateLimiterResult computeAllow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long currentTime = System.currentTimeMillis() / 1000;
        long now = System.nanoTime();
        RateLimiterResult[] result = new RateLimiterResult[1];

        stateMap.compute(key, (k, state) -> {
            if (state == null) {
                result[0] = new RateLimiterResult(true, 0L);
                return new State(currentTime, 1L, now);
            }
            long windowStart = state.windowStart();
            long requestCount = state.requestCount();
            if (windowStart < currentTime) {
                result[0] = new RateLimiterResult(true, 0L);
                return new State(currentTime, 1L, now);
            }
            if (requestCount >= serviceRate) {
                result[0] = new RateLimiterResult(false, 1L);
                return new State(windowStart, requestCount, now);
            }
            result[0] = new RateLimiterResult(true, 0L);
            return new State(windowStart, requestCount + 1, now);
        });
        return result[0];
    }
}
