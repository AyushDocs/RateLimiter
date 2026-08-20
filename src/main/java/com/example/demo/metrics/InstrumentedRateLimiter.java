package com.example.demo.metrics;

import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;
import io.micrometer.core.instrument.*;

public class InstrumentedRateLimiter implements RateLimiter {

    private final RateLimiter delegate;
    private final Algorithm algorithm;
    private final Counter allowedCounter;
    private final Counter rejectedCounter;
    private final Counter totalCounter;

    public InstrumentedRateLimiter(RateLimiter delegate, Algorithm algorithm, MeterRegistry registry) {
        this.delegate = delegate;
        this.algorithm = algorithm;
        String algoTag = algorithm.name().toLowerCase();

        this.totalCounter = Counter.builder("rate_limit_requests_total")
                .description("Total number of rate limit requests")
                .tag("algorithm", algoTag)
                .register(registry);

        this.allowedCounter = Counter.builder("rate_limit_allowed_total")
                .description("Number of allowed requests")
                .tag("algorithm", algoTag)
                .register(registry);

        this.rejectedCounter = Counter.builder("rate_limit_rejected_total")
                .description("Number of rejected requests")
                .tag("algorithm", algoTag)
                .register(registry);

        Gauge.builder("rate_limit_keys_active", delegate, RateLimiter::getActiveKeyCount)
                .description("Current number of tracked keys in the rate limiter state")
                .tag("algorithm", algoTag)
                .register(registry);

        Gauge.builder("rate_limit_state_memory_bytes", delegate, RateLimiter::getEstimatedMemoryBytes)
                .description("Estimated memory usage of the rate limiter state in bytes")
                .tag("algorithm", algoTag)
                .register(registry);
    }

    public RateLimiter delegate() { return delegate; }
    public Algorithm algorithm() { return algorithm; }

    @Override
    public RateLimiterResult allow(String key) {
        totalCounter.increment();
        RateLimiterResult result = delegate.allow(key);
        if (result.allowed()) {
            allowedCounter.increment();
        } else {
            rejectedCounter.increment();
        }
        return result;
    }

    @Override
    public int getActiveKeyCount() { return delegate.getActiveKeyCount(); }

    @Override
    public long getEstimatedMemoryBytes() { return delegate.getEstimatedMemoryBytes(); }
}
