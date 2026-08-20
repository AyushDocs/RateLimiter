package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

public class LeakyBucketRateLimiter extends AbstractLocalRateLimiter<LeakyBucketRateLimiter.State> {
    private final long capacity;
    private final double leakRate;

    record State(double water, long lastAccessNanos) {}

    public LeakyBucketRateLimiter(long capacity, double leakRate, int maxKeys) {
        super(maxKeys);
        RateLimitConstants.requireValidCapacity(capacity);
        RateLimitConstants.requireValidRate(leakRate, "leak rate");
        this.capacity = capacity;
        this.leakRate = leakRate;
    }

    public LeakyBucketRateLimiter(long capacity, double leakRate) {
        this(capacity, leakRate, RateLimitConstants.DEFAULT_MAX_KEYS);
    }

    @Override
    protected long lastAccessNanos(State state) { return state.lastAccessNanos(); }

    @Override
    protected long bytesPerEntry() { return 88; }

        protected RateLimiterResult computeAllow(String key) {
        long currentTime = System.nanoTime();
        RateLimiterResult[] result = new RateLimiterResult[1];

        stateMap.compute(key, (k, state) -> {
            if (state == null) {
                result[0] = new RateLimiterResult(true, 0L);
                return new State(1.0, currentTime);
            }

            long elapsedNanos = currentTime - state.lastAccessNanos();
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double leaked = elapsedSeconds * leakRate;
            double water = Math.max(0.0, state.water() - leaked);

            if (water + 1.0 > capacity) {
                double excess = water + 1.0 - capacity;
                long retryAfterMillis = (long) Math.ceil((excess / leakRate) * 1000.0);
                result[0] = new RateLimiterResult(false, retryAfterMillis);
                return new State(water, currentTime);
            }

            water += 1.0;
            result[0] = new RateLimiterResult(true, 0L);
            return new State(water, currentTime);
        });
        return result[0];
    }
}
