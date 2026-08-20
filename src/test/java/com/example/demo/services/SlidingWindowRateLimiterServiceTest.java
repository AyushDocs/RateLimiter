package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class SlidingWindowRateLimiterServiceTest {

    @Test
    void normalRequest() {
        var limiter = new SlidingWindowRateLimiterService(10);
        var result = limiter.allow("key");
        assertTrue(result.allowed());
        assertEquals(0L, result.retryTime());
    }

    @Test
    void exactlyAtLimit() {
        var limiter = new SlidingWindowRateLimiterService(5);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed(),
                    "Request " + (i + 1) + " should be allowed");
        }
    }

    @Test
    void oneOverLimit() {
        var limiter = new SlidingWindowRateLimiterService(5);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        var denied = limiter.allow("key");
        assertFalse(denied.allowed());
        assertEquals(1L, denied.retryTime());
    }

    @Test
    void newWindow() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(5);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(1100);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void multipleKeys() {
        var limiter = new SlidingWindowRateLimiterService(2);
        assertTrue(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
        assertTrue(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
        assertFalse(limiter.allow("a").allowed());
        assertFalse(limiter.allow("b").allowed());
    }

    @Test
    void sameKeyConcurrently() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(100);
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
    void serviceRateZero() {
        var limiter = new SlidingWindowRateLimiterService(0);
        var result = limiter.allow("key");
        assertFalse(result.allowed());
        assertEquals(10000L, result.retryTime());
    }

    @Test
    void maximumConfiguredRate() {
        var limiter = new SlidingWindowRateLimiterService(1_000_000);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void veryLongIdlePeriod() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(5);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(2000);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void expirationOfOldRequests() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(3);
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertFalse(limiter.allow("key").allowed());
        Thread.sleep(1100);
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void boundaryTimestamps() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(2);
        assertTrue(limiter.allow("key").allowed());
        Thread.sleep(600);
        assertTrue(limiter.allow("key").allowed());
        Thread.sleep(500);
        assertTrue(limiter.allow("key").allowed());
    }

    @Test
    void burstAroundFixedWindowBoundaries() throws InterruptedException {
        var limiter = new SlidingWindowRateLimiterService(5);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        Thread.sleep(1100);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
    }

    @Test
    void invalidServiceRate() {
        assertThrows(RuntimeException.class, () -> new SlidingWindowRateLimiterService(-1));
        assertThrows(RuntimeException.class, () -> new SlidingWindowRateLimiterService(1_000_001));
    }
}
