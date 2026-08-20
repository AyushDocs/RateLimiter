package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.net.Socket;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class DistributedRateLimiterIntegrationTest {

    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate redisTemplate;
    private static boolean redisAvailable;

    @BeforeAll
    static void setupRedis() {
        try (Socket socket = new Socket("localhost", 6379)) {
            redisAvailable = true;
        } catch (Exception e) {
            redisAvailable = false;
            return;
        }
        connectionFactory = new LettuceConnectionFactory("localhost", 6379);
        connectionFactory.afterPropertiesSet();
        redisTemplate = new StringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void teardownRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @BeforeEach
    void flushKeys() {
        if (!redisAvailable) return;
        var keys = redisTemplate.keys("ratelimiter:*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    private void assumeRedis() {
        org.junit.jupiter.api.Assumptions.assumeTrue(redisAvailable, "Redis not available on localhost:6379");
    }

    @Test
    void fixedWindow_allowsUpToLimit() {
        assumeRedis();
        var limiter = new DistributedFixedWindowRateLimiterService(5, redisTemplate);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void fixedWindow_independentKeys() {
        assumeRedis();
        var limiter = new DistributedFixedWindowRateLimiterService(2, redisTemplate);
        assertTrue(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
        assertTrue(limiter.allow("a").allowed());
        assertFalse(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
    }

    @Test
    void slidingWindow_allowsUpToLimit() {
        assumeRedis();
        var limiter = new DistributedSlidingWindowRateLimiterService(5, redisTemplate);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void slidingWindow_independentKeys() {
        assumeRedis();
        var limiter = new DistributedSlidingWindowRateLimiterService(2, redisTemplate);
        assertTrue(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
        assertTrue(limiter.allow("a").allowed());
        assertFalse(limiter.allow("a").allowed());
        assertTrue(limiter.allow("b").allowed());
    }

    @Test
    void tokenBucket_allowsRequests() {
        assumeRedis();
        var limiter = new DistributedTokenBucketRateLimiterService(5, 100, redisTemplate);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
    }

    @Test
    void tokenBucket_rejectsWhenEmpty() {
        assumeRedis();
        var limiter = new DistributedTokenBucketRateLimiterService(3, 0.001, redisTemplate);
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void leakyBucket_allowsRequests() {
        assumeRedis();
        var limiter = new DistributedLeakyBucketRateLimiterService(5, 100, redisTemplate);
        for (int i = 0; i < 5; i++) {
            assertTrue(limiter.allow("key").allowed());
        }
    }

    @Test
    void leakyBucket_rejectsWhenFull() {
        assumeRedis();
        var limiter = new DistributedLeakyBucketRateLimiterService(3, 0.001, redisTemplate);
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertTrue(limiter.allow("key").allowed());
        assertFalse(limiter.allow("key").allowed());
    }

    @Test
    void leakyBucket_nullKeyThrows() {
        assumeRedis();
        var limiter = new DistributedLeakyBucketRateLimiterService(5, 10, redisTemplate);
        assertThrows(IllegalArgumentException.class, () -> limiter.allow(null));
    }

    @Test
    void fixedWindow_concurrentSameKey() throws Exception {
        assumeRedis();
        var limiter = new DistributedFixedWindowRateLimiterService(100, redisTemplate);
        int threadCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger accepted = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    if (limiter.allow("concurrent-key").allowed()) {
                        accepted.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await();
        executor.shutdown();
        assertTrue(accepted.get() <= 100,
                "Accepted " + accepted.get() + " but limit is 100");
    }

    @Test
    void slidingWindow_concurrentSameKey() throws Exception {
        assumeRedis();
        var limiter = new DistributedSlidingWindowRateLimiterService(100, redisTemplate);
        int threadCount = 50;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch latch = new CountDownLatch(threadCount);
        AtomicInteger accepted = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    if (limiter.allow("concurrent-key").allowed()) {
                        accepted.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await();
        executor.shutdown();
        assertTrue(accepted.get() <= 100,
                "Accepted " + accepted.get() + " but limit is 100");
    }

    @Test
    void distributed_twoInstances_sameLimit() {
        assumeRedis();
        var limiterA = new DistributedFixedWindowRateLimiterService(3, redisTemplate);
        var limiterB = new DistributedFixedWindowRateLimiterService(3, redisTemplate);

        assertTrue(limiterA.allow("shared-key").allowed());
        assertTrue(limiterB.allow("shared-key").allowed());
        assertTrue(limiterA.allow("shared-key").allowed());
        assertFalse(limiterB.allow("shared-key").allowed());
    }

    @Test
    void tokenBucket_twoInstances_shareTokens() {
        assumeRedis();
        var limiterA = new DistributedTokenBucketRateLimiterService(3, 0.001, redisTemplate);
        var limiterB = new DistributedTokenBucketRateLimiterService(3, 0.001, redisTemplate);

        assertTrue(limiterA.allow("shared-key").allowed());
        assertTrue(limiterB.allow("shared-key").allowed());
        assertTrue(limiterA.allow("shared-key").allowed());
        assertFalse(limiterB.allow("shared-key").allowed());
    }

    @Test
    void leakyBucket_twoInstances_shareState() {
        assumeRedis();
        var limiterA = new DistributedLeakyBucketRateLimiterService(3, 0.001, redisTemplate);
        var limiterB = new DistributedLeakyBucketRateLimiterService(3, 0.001, redisTemplate);

        assertTrue(limiterA.allow("shared-key").allowed());
        assertTrue(limiterB.allow("shared-key").allowed());
        assertTrue(limiterA.allow("shared-key").allowed());
        assertFalse(limiterB.allow("shared-key").allowed());
    }
}
