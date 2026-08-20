package com.example.demo.config;

import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.metrics.InstrumentedRateLimiter;
import com.example.demo.services.*;

import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;

public class RateLimiterFactory {

    private static final Map<Algorithm, Function<RateLimiterProperties, RateLimiter>> LOCAL_REGISTRY = Map.of(
        Algorithm.FIXED_WINDOW, p -> new FixedWindowRateLimiter(
                p.getFixedWindow().getServiceRate(), p.getMaxKeys()),
        Algorithm.SLIDING_WINDOW, p -> new SlidingWindowRateLimiter(
                p.getSlidingWindow().getServiceRate(), p.getMaxKeys()),
        Algorithm.TOKEN_BUCKET, p -> new TokenBucketRateLimiter(
                p.getTokenBucket().getCapacity(),
                p.getTokenBucket().getRefillRate(),
                p.getMaxKeys()),
        Algorithm.LEAKY_BUCKET, p -> new LeakyBucketRateLimiter(
                p.getLeakyBucket().getCapacity(),
                p.getLeakyBucket().getLeakRate(),
                p.getMaxKeys())
    );

    private static final Map<Algorithm, BiFunction<RateLimiterProperties, StringRedisTemplate, RateLimiter>> DISTRIBUTED_REGISTRY = Map.of(
        Algorithm.FIXED_WINDOW, (p, r) -> new DistributedFixedWindowRateLimiter(
                p.getFixedWindow().getServiceRate(), r),
        Algorithm.SLIDING_WINDOW, (p, r) -> new DistributedSlidingWindowRateLimiter(
                p.getSlidingWindow().getServiceRate(), r),
        Algorithm.TOKEN_BUCKET, (p, r) -> new DistributedTokenBucketRateLimiter(
                p.getTokenBucket().getCapacity(),
                p.getTokenBucket().getRefillRate(), r),
        Algorithm.LEAKY_BUCKET, (p, r) -> new DistributedLeakyBucketRateLimiter(
                p.getLeakyBucket().getCapacity(),
                p.getLeakyBucket().getLeakRate(), r)
    );

    private RateLimiterFactory() {}

    public static RateLimiter create(RateLimiterProperties props, StringRedisTemplate redis, MeterRegistry registry) {
        RateLimiter limiter = switch (props.getMode()) {
            case DISTRIBUTED -> {
                if (redis == null)
                    throw new IllegalStateException("Distributed mode requires Redis. Ensure spring.data.redis is configured.");
                yield DISTRIBUTED_REGISTRY.get(props.getAlgorithm()).apply(props, redis);
            }
            case LOCAL -> LOCAL_REGISTRY.get(props.getAlgorithm()).apply(props);
        };
        String tag = props.getAlgorithm().name().toLowerCase();
        return new InstrumentedRateLimiter(limiter, tag, registry);
    }
}
