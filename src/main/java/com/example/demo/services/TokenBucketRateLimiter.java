package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

public class TokenBucketRateLimiter extends AbstractLocalRateLimiter<TokenBucketRateLimiter.State> {
    private final long capacity;
    private final double refillRate;

    record State(double tokens, long lastAccessNanos) {}

    public TokenBucketRateLimiter(long capacity, double refillRate, int maxKeys) {
        super(maxKeys);
        RateLimitConstants.requireValidCapacity(capacity);
        RateLimitConstants.requireValidRate(refillRate, "refill rate");
        this.capacity = capacity;
        this.refillRate = refillRate;
    }

    public TokenBucketRateLimiter(long capacity, double refillRate) {
        this(capacity, refillRate, RateLimitConstants.DEFAULT_MAX_KEYS);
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
                return new State(capacity - 1, currentTime);
            }

            long elapsedNanos = currentTime - state.lastAccessNanos();
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double tokens = Math.min(capacity, state.tokens() + elapsedSeconds * refillRate);

            if (tokens < 1.0) {
                result[0] = new RateLimiterResult(false, 1L);
                return new State(tokens, currentTime);
            }
            tokens -= 1.0;
            result[0] = new RateLimiterResult(true, 0L);
            return new State(tokens, currentTime);
        });
        return result[0];
    }
}
