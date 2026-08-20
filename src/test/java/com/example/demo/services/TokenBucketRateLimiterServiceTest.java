package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class TokenBucketRateLimiterServiceTest {

    @Test
    void initialCapacity() {
        var limiter = new TokenBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed(),
                    "Request " + (i + 1) + " should be allowed");
        }
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void burst() {
        var limiter = new TokenBucketRateLimiterService(10, 1);
        for (int i = 0; i < 10; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void partialRefill() throws InterruptedException {
        var limiter = new TokenBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(150);
        assertTrue(limiter.allow("key").allowed());
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void fullRefill() throws InterruptedException {
        var limiter = new TokenBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(1000);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed(),
                    "Request " + (i + 1) + " after refill should be allowed");
        }
    }

    @Test
    void rejection() {
        var limiter = new TokenBucketRateLimiterService(3, 10);
        for (int i = 0; i < 3; i++) {
            limiter.allow("key");
        }
        var result = limiter.allow("key");
        assertFalse(result.allowed());
        assertEquals(1L, result.retryTime());
    }

    @Test
    void retryAfter() {
        var limiter = new TokenBucketRateLimiterService(5, 10);
        for (int i = 0; i < 5; i++) {
            limiter.allow("key");
        }
        var result = limiter.allow("key");
        assertFalse(result.allowed());
        assertEquals(1L, result.retryTime());
    }

    @Test
    void normalRequest() {
        var limiter = new TokenBucketRateLimiterService(10, 10);
        var result = limiter.allow("key");
        assertTrue(result.allowed());
        assertEquals(0L, result.retryTime());
    }

    @Test
    void multipleKeys() {
        var limiter = new TokenBucketRateLimiterService(3, 10);
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.allow("a").allowed());
            assertTrue(limiter.allow("b").allowed());
        }
        assertFalse(limiter.allow("a").allowed());
        assertFalse(limiter.allow("b").allowed());
    }

    @Test
    void sameKeyConcurrently() throws InterruptedException {
        var limiter = new TokenBucketRateLimiterService(100, 1);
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
        var limiter = new TokenBucketRateLimiterService(5, 10);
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
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(0, 10));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(-1, 10));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(1_000_001, 10));
    }

    @Test
    void invalidRefillRate() {
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(10, 0));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(10, -1));
        assertThrows(IllegalArgumentException.class, () -> new TokenBucketRateLimiterService(10, 1_000_001));
    }
}
