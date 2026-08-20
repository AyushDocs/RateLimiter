package com.example.demo.services;

import com.example.demo.domain.RateLimiterResult;

import java.util.ArrayDeque;
import java.util.Deque;

public class SlidingWindowRateLimiter extends AbstractLocalRateLimiter<SlidingWindowRateLimiter.State> {
    private final int serviceRate;
    private static final long WINDOW_SIZE = 1000L;

    record State(Deque<Long> timestamps, long lastAccessNanos) {}

    public SlidingWindowRateLimiter(int serviceRate, int maxKeys) {
        super(maxKeys);
        RateLimitConstants.requireValidServiceRate(serviceRate);
        this.serviceRate = serviceRate;
    }

    public SlidingWindowRateLimiter(int serviceRate) {
        this(serviceRate, RateLimitConstants.DEFAULT_MAX_KEYS);
    }

    @Override
    protected long lastAccessNanos(State state) { return state.lastAccessNanos(); }

    @Override
    protected long bytesPerEntry() { return 72L + (long) serviceRate * 8; }

        protected RateLimiterResult computeAllow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);

        long currentTime = System.currentTimeMillis();
        long windowStart = currentTime - WINDOW_SIZE;
        long now = System.nanoTime();
        RateLimiterResult[] result = new RateLimiterResult[1];

        stateMap.compute(key, (k, state) -> {
            Deque<Long> timestamps = (state == null)
                    ? new ArrayDeque<>(serviceRate)
                    : state.timestamps();

            while (!timestamps.isEmpty() && timestamps.peekFirst() <= windowStart)
                timestamps.pollFirst();

            if (timestamps.size() >= serviceRate) {
                result[0] = new RateLimiterResult(false, 1L);
                return new State(timestamps, now);
            }
            timestamps.addLast(currentTime);
            result[0] = new RateLimiterResult(true, 0L);
            return new State(timestamps, now);
        });
        return result[0];
    }
}
