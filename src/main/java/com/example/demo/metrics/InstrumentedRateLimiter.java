package com.example.demo.metrics;

import com.example.demo.domain.ObservableRateLimiter;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import io.micrometer.core.instrument.*;

public class InstrumentedRateLimiter implements RateLimiter {
    private final RateLimiter delegate;
    private final String algorithmTag;
    private final Counter allowedCounter;
    private final Counter rejectedCounter;
    private final Counter totalCounter;

    public InstrumentedRateLimiter(RateLimiter delegate, String algorithmTag, MeterRegistry registry) {
        this.delegate = delegate;
        this.algorithmTag = algorithmTag;

        this.totalCounter = Counter.builder("rate_limit_requests_total")
                .description("Total number of rate limit requests")
                .tag("algorithm", algorithmTag)
                .register(registry);

        this.allowedCounter = Counter.builder("rate_limit_allowed_total")
                .description("Number of allowed requests")
                .tag("algorithm", algorithmTag)
                .register(registry);

        this.rejectedCounter = Counter.builder("rate_limit_rejected_total")
                .description("Number of rejected requests")
                .tag("algorithm", algorithmTag)
                .register(registry);

        if (delegate instanceof ObservableRateLimiter observable) {
            Gauge.builder("rate_limit_keys_active", observable, ObservableRateLimiter::getActiveKeyCount)
                    .description("Current number of tracked keys in the rate limiter state")
                    .tag("algorithm", algorithmTag)
                    .register(registry);

            Gauge.builder("rate_limit_state_memory_bytes", observable, ObservableRateLimiter::getEstimatedMemoryBytes)
                    .description("Estimated memory usage of the rate limiter state in bytes")
                    .tag("algorithm", algorithmTag)
                    .register(registry);
        }
    }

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
}
