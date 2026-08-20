package com.example.demo.config;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.example.demo.domain.RateLimiter;
import com.example.demo.metrics.InstrumentedRateLimiter;
import com.example.demo.services.DistributedFixedWindowRateLimiterService;
import com.example.demo.services.DistributedLeakyBucketRateLimiterService;
import com.example.demo.services.DistributedSlidingWindowRateLimiterService;
import com.example.demo.services.DistributedTokenBucketRateLimiterService;
import com.example.demo.services.FixedWindowRateLimiterService;
import com.example.demo.services.LeakyBucketRateLimiterService;
import com.example.demo.services.SlidingWindowRateLimiterService;
import com.example.demo.services.TokenBucketRateLimiterService;

import io.micrometer.core.instrument.MeterRegistry;

public class RateLimiterFactory {

    private RateLimiterFactory() {}

    public static RateLimiter create(RateLimiterProperties props, StringRedisTemplate redis, MeterRegistry registry) {
        RateLimiter limiter = switch (props.getMode()) {
            case DISTRIBUTED -> createDistributed(props, redis);
            case LOCAL -> createLocal(props);
        };
        return new InstrumentedRateLimiter(limiter, props.getAlgorithm(), registry);
    }

    private static RateLimiter createLocal(RateLimiterProperties props) {
        return switch (props.getAlgorithm()) {
            case FIXED_WINDOW -> new FixedWindowRateLimiterService(
                    props.getFixedWindow().getServiceRate(), props.getMaxKeys());
            case SLIDING_WINDOW -> new SlidingWindowRateLimiterService(
                    props.getSlidingWindow().getServiceRate(), props.getMaxKeys());
            case TOKEN_BUCKET -> new TokenBucketRateLimiterService(
                    props.getTokenBucket().getCapacity(),
                    props.getTokenBucket().getRefillRate(),
                    props.getMaxKeys());
            case LEAKY_BUCKET -> new LeakyBucketRateLimiterService(
                    props.getLeakyBucket().getCapacity(),
                    props.getLeakyBucket().getLeakRate(),
                    props.getMaxKeys());
        };
    }

    private static RateLimiter createDistributed(RateLimiterProperties props, StringRedisTemplate redis) {
        if (redis == null)
            throw new IllegalStateException("Distributed mode requires Redis. Ensure spring.data.redis is configured.");
        return switch (props.getAlgorithm()) {
            case FIXED_WINDOW -> new DistributedFixedWindowRateLimiterService(
                    props.getFixedWindow().getServiceRate(), redis);
            case SLIDING_WINDOW -> new DistributedSlidingWindowRateLimiterService(
                    props.getSlidingWindow().getServiceRate(), redis);
            case TOKEN_BUCKET -> new DistributedTokenBucketRateLimiterService(
                    props.getTokenBucket().getCapacity(),
                    props.getTokenBucket().getRefillRate(), redis);
            case LEAKY_BUCKET -> new DistributedLeakyBucketRateLimiterService(
                    props.getLeakyBucket().getCapacity(),
                    props.getLeakyBucket().getLeakRate(), redis);
        };
    }
}
