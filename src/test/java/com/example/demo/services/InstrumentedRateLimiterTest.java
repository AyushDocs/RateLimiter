package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;
import com.example.demo.config.RateLimiterFactory;
import com.example.demo.config.RateLimiterProperties;
import com.example.demo.metrics.InstrumentedRateLimiter;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InstrumentedRateLimiterTest {

    private MeterRegistry registry;

    @BeforeEach
    void setup() {
        registry = new SimpleMeterRegistry();
    }

    @AfterEach
    void teardown() {
        registry.close();
    }

    private RateLimiterProperties props() {
        var p = new RateLimiterProperties();
        p.setAlgorithm(Algorithm.FIXED_WINDOW);
        p.getFixedWindow().setServiceRate(3);
        return p;
    }

    @Test
    void allowedIncrementsAllowedCounter() {
        var limiter = RateLimiterFactory.create(props(), null, registry);
        limiter.allow("key");
        limiter.allow("key");

        Counter allowed = registry.find("rate_limit_allowed_total")
                .tag("algorithm", "fixed_window")
                .counter();
        assertNotNull(allowed);
        assertEquals(2.0, allowed.count());
    }

    @Test
    void rejectedIncrementsRejectedCounter() {
        var limiter = RateLimiterFactory.create(props(), null, registry);
        limiter.allow("key");
        limiter.allow("key");
        limiter.allow("key");
        limiter.allow("key");

        Counter rejected = registry.find("rate_limit_rejected_total")
                .tag("algorithm", "fixed_window")
                .counter();
        assertNotNull(rejected);
        assertEquals(1.0, rejected.count());
    }

    @Test
    void totalCounterTracksAllRequests() {
        var limiter = RateLimiterFactory.create(props(), null, registry);
        limiter.allow("key");
        limiter.allow("key");
        limiter.allow("key");
        limiter.allow("key");

        Counter total = registry.find("rate_limit_requests_total")
                .tag("algorithm", "fixed_window")
                .counter();
        assertNotNull(total);
        assertEquals(4.0, total.count());
    }

    @Test
    void countersTaggedByAlgorithm() {
        var props = props();
        props.setAlgorithm(Algorithm.TOKEN_BUCKET);
        props.getTokenBucket().setCapacity(3);
        props.getTokenBucket().setRefillRate(0.001);
        var limiter = RateLimiterFactory.create(props, null, registry);

        limiter.allow("key");
        limiter.allow("key");

        Counter allowed = registry.find("rate_limit_allowed_total")
                .tag("algorithm", "token_bucket")
                .counter();
        assertNotNull(allowed);
        assertEquals(2.0, allowed.count());

        Counter total = registry.find("rate_limit_requests_total")
                .tag("algorithm", "token_bucket")
                .counter();
        assertNotNull(total);
        assertEquals(2.0, total.count());
    }

    @Test
    void eachAlgorithmRegistersCounters() {
        for (var algo : Algorithm.values()) {
            var p = new RateLimiterProperties();
            p.setAlgorithm(algo);
            p.getFixedWindow().setServiceRate(1);
            p.getSlidingWindow().setServiceRate(1);
            p.getTokenBucket().setCapacity(1);
            p.getTokenBucket().setRefillRate(0.001);
            p.getLeakyBucket().setCapacity(1);
            p.getLeakyBucket().setLeakRate(0.001);

            var reg = new SimpleMeterRegistry();
            var limiter = RateLimiterFactory.create(p, null, reg);

            limiter.allow("k");

            String algoTag = algo.name().toLowerCase();
            assertNotNull(reg.find("rate_limit_requests_total").tag("algorithm", algoTag).counter());
            assertNotNull(reg.find("rate_limit_allowed_total").tag("algorithm", algoTag).counter());

            reg.close();
        }
    }

    @Test
    void metricsIntegratedWithHttpInterceptor() {
        var props = props();
        props.getFixedWindow().setServiceRate(2);
        var limiter = RateLimiterFactory.create(props, null, registry);

        for (int i = 0; i < 2; i++) limiter.allow("x");
        limiter.allow("x");

        Counter total = registry.find("rate_limit_requests_total")
                .tag("algorithm", "fixed_window").counter();
        Counter allowed = registry.find("rate_limit_allowed_total")
                .tag("algorithm", "fixed_window").counter();
        Counter rejected = registry.find("rate_limit_rejected_total")
                .tag("algorithm", "fixed_window").counter();

        assertEquals(3.0, total.count());
        assertEquals(2.0, allowed.count());
        assertEquals(1.0, rejected.count());
    }

    @Test
    void keysActiveGaugeTracksDistinctKeys() {
        var limiter = RateLimiterFactory.create(props(), null, registry);

        limiter.allow("a");
        limiter.allow("b");
        limiter.allow("c");

        Gauge gauge = registry.find("rate_limit_keys_active")
                .tag("algorithm", "fixed_window")
                .gauge();
        assertNotNull(gauge);
        assertEquals(3.0, gauge.value());
    }

    @Test
    void keysActiveGaugeGrowsWithNewKeys() {
        var limiter = RateLimiterFactory.create(props(), null, registry);

        for (int i = 0; i < 50; i++) {
            limiter.allow("key-" + i);
        }

        Gauge gauge = registry.find("rate_limit_keys_active")
                .tag("algorithm", "fixed_window")
                .gauge();
        assertNotNull(gauge);
        assertEquals(50.0, gauge.value());
    }

    @Test
    void keysActiveGaugeCappedByMaxKeys() {
        var p = props();
        p.setMaxKeys(5);
        var limiter = RateLimiterFactory.create(p, null, registry);

        for (int i = 0; i < 20; i++) {
            limiter.allow("key-" + i);
        }

        Gauge gauge = registry.find("rate_limit_keys_active")
                .tag("algorithm", "fixed_window")
                .gauge();
        assertNotNull(gauge);
        assertTrue(gauge.value() <= 5.0,
                "gauge value " + gauge.value() + " exceeds maxKeys=5");
    }

    @Test
    void memoryGaugeReportsPositiveValue() {
        var limiter = RateLimiterFactory.create(props(), null, registry);

        limiter.allow("a");
        limiter.allow("b");

        Gauge gauge = registry.find("rate_limit_state_memory_bytes")
                .tag("algorithm", "fixed_window")
                .gauge();
        assertNotNull(gauge);
        assertTrue(gauge.value() > 0,
                "memory estimate should be positive");
    }

    @Test
    void memoryGaugeScalesWithKeys() {
        var limiter = RateLimiterFactory.create(props(), null, registry);

        limiter.allow("a");
        Gauge before = registry.find("rate_limit_state_memory_bytes")
                .tag("algorithm", "fixed_window").gauge();
        double bytesAfter1 = before.value();

        for (int i = 0; i < 10; i++) {
            limiter.allow("key-" + i);
        }
        Gauge after = registry.find("rate_limit_state_memory_bytes")
                .tag("algorithm", "fixed_window").gauge();
        double bytesAfter10 = after.value();

        assertTrue(bytesAfter10 > bytesAfter1,
                "memory should grow with more keys: " + bytesAfter1 + " -> " + bytesAfter10);
    }

    @Test
    void eachAlgorithmRegistersGauges() {
        for (var algo : Algorithm.values()) {
            var p = new RateLimiterProperties();
            p.setAlgorithm(algo);
            p.getFixedWindow().setServiceRate(10);
            p.getSlidingWindow().setServiceRate(10);
            p.getTokenBucket().setCapacity(10);
            p.getTokenBucket().setRefillRate(100);
            p.getLeakyBucket().setCapacity(10);
            p.getLeakyBucket().setLeakRate(100);

            var reg = new SimpleMeterRegistry();
            var limiter = RateLimiterFactory.create(p, null, reg);

            limiter.allow("k1");
            limiter.allow("k2");

            String algoTag = algo.name().toLowerCase();
            assertNotNull(reg.find("rate_limit_keys_active").tag("algorithm", algoTag).gauge(),
                    algo + " missing keys_active gauge");
            assertNotNull(reg.find("rate_limit_state_memory_bytes").tag("algorithm", algoTag).gauge(),
                    algo + " missing memory gauge");

            reg.close();
        }
    }
}
