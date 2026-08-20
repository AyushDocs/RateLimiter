package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;
import com.example.demo.config.RateLimiterFactory;
import com.example.demo.config.RateLimiterProperties;
import com.example.demo.metrics.InstrumentedRateLimiter;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterFactoryTest {

    private MeterRegistry registry;

    @BeforeEach
    void setup() {
        registry = new SimpleMeterRegistry();
    }

    @AfterEach
    void teardown() {
        registry.close();
    }

    private RateLimiterProperties props(Algorithm algo) {
        var p = new RateLimiterProperties();
        p.setAlgorithm(algo);
        p.setMaxKeys(1000);
        p.getFixedWindow().setServiceRate(10);
        p.getSlidingWindow().setServiceRate(10);
        p.getTokenBucket().setCapacity(10);
        p.getTokenBucket().setRefillRate(100);
        p.getLeakyBucket().setCapacity(10);
        p.getLeakyBucket().setLeakRate(100);
        return p;
    }

    @Test
    void createsFixedWindow() {
        var limiter = RateLimiterFactory.create(props(Algorithm.FIXED_WINDOW), null, registry);
        assertNotNull(limiter);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void createsSlidingWindow() {
        var limiter = RateLimiterFactory.create(props(Algorithm.SLIDING_WINDOW), null, registry);
        assertNotNull(limiter);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void createsTokenBucket() {
        var limiter = RateLimiterFactory.create(props(Algorithm.TOKEN_BUCKET), null, registry);
        assertNotNull(limiter);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void createsLeakyBucket() {
        var limiter = RateLimiterFactory.create(props(Algorithm.LEAKY_BUCKET), null, registry);
        assertNotNull(limiter);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void factoryReturnsInstrumentedRateLimiter() {
        var limiter = RateLimiterFactory.create(props(Algorithm.FIXED_WINDOW), null, registry);
        assertInstanceOf(InstrumentedRateLimiter.class, limiter);
    }

    @Test
    void distributedModeRequiresRedis() {
        var props = props(Algorithm.FIXED_WINDOW);
        props.setMode(RateLimiterProperties.Mode.DISTRIBUTED);
        assertThrows(IllegalStateException.class,
                () -> RateLimiterFactory.create(props, null, registry));
    }

    @Test
    void eachAlgorithm_respectsLimit() {
        for (var algo : Algorithm.values()) {
            var props = props(algo);
            var limiter = RateLimiterFactory.create(props, null, registry);
            int allowed = 0;
            for (int i = 0; i < 20; i++) {
                if (limiter.allow("k").allowed()) allowed++;
            }
            assertTrue(allowed <= 10,
                    algo + ": accepted " + allowed + " but limit is 10");
        }
    }

    @Test
    void switchingAlgorithm_changesBehavior() {
        var propsA = props(Algorithm.TOKEN_BUCKET);
        propsA.getTokenBucket().setCapacity(1);
        var propsB = props(Algorithm.FIXED_WINDOW);
        propsB.getFixedWindow().setServiceRate(1);
        var limiterA = RateLimiterFactory.create(propsA, null, registry);
        var limiterB = RateLimiterFactory.create(propsB, null, registry);

        limiterA.allow("k");
        limiterB.allow("k");

        assertFalse(limiterA.allow("k").allowed(),
                "token bucket with capacity=1 should reject 2nd request");
        assertFalse(limiterB.allow("k").allowed(),
                "fixed window with rate=1 should reject 2nd request");
    }
}
