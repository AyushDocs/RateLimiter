package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class LeakyBucketRateLimiterServiceTest {

    @Test
    void normalRequest() {
        var limiter = new LeakyBucketRateLimiterService(10, 10);
        var result = limiter.allow("key");
        assertTrue(result.allowed());
        assertEquals(0L, result.retryTime());
    }

    @Test
    void fillToCapacity() {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed(),
                    "Request " + (i + 1) + " should be allowed");
        }
    }

    @Test
    void overflow() {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        var denied = limiter.allow("key");
        assertFalse(denied.allowed());
        assertTrue(denied.retryTime() > 0);
    }

    @Test
    void leakOverTime() throws InterruptedException {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(600);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void nullKey() {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        assertThrows(IllegalArgumentException.class, () -> limiter.allow(null));
    }

    @Test
    void retryAfter() {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        var denied = limiter.allow("key");
        assertFalse(denied.allowed());
        assertTrue(denied.retryTime() > 0);
    }

    @Test
    void multipleKeys() {
        var limiter = new LeakyBucketRateLimiterService(3, 10);
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.allow("a").allowed());
            assertTrue(limiter.allow("b").allowed());
        }
        assertFalse(limiter.allow("a").allowed());
        assertFalse(limiter.allow("b").allowed());
    }

    @Test
    void sameKeyConcurrently() throws InterruptedException {
        var limiter = new LeakyBucketRateLimiterService(100, 1);
        int threadCount = 200;
        var latch = new CountDownLatch(threadCount);
        var allowed = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            new Thread(() -> {
                try {
                    if (limiter.allow("key").allowed()) {
                        allowed.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            }).start();
        }
        latch.await();
        assertEquals(100, allowed.get());
    }

    @Test
    void veryLongIdlePeriod() throws InterruptedException {
        var limiter = new LeakyBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(2000);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
    }

    @Test
    void invalidCapacity() {
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(1_000_001, 10));
    }

    @Test
    void invalidLeakRate() {
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(10, -1));
        assertThrows(IllegalArgumentException.class, () -> new LeakyBucketRateLimiterService(10, 1_000_001));
    }
}
