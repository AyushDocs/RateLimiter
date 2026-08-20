package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class RateLimiterConcurrencyTest {

    private static final int THREAD_COUNT = 100;

    static Stream<Arguments> singleKeyLimiters() {
        return Stream.of(
                Arguments.of("FixedWindow",
                        (RateLimiter) new FixedWindowRateLimiterService(50), 50),
                Arguments.of("SlidingWindow",
                        (RateLimiter) new SlidingWindowRateLimiterService(50), 50),
                Arguments.of("TokenBucket",
                        (RateLimiter) new TokenBucketRateLimiterService(50, 0.001), 50),
                Arguments.of("LeakyBucket",
                        (RateLimiter) new LeakyBucketRateLimiterService(50, 0.001), 50)
        );
    }

    static Stream<Arguments> multiKeyLimiters() {
        return Stream.of(
                Arguments.of("FixedWindow",
                        (RateLimiter) new FixedWindowRateLimiterService(5)),
                Arguments.of("SlidingWindow",
                        (RateLimiter) new SlidingWindowRateLimiterService(5)),
                Arguments.of("TokenBucket",
                        (RateLimiter) new TokenBucketRateLimiterService(5, 0.001)),
                Arguments.of("LeakyBucket",
                        (RateLimiter) new LeakyBucketRateLimiterService(5, 0.001))
        );
    }

    @ParameterizedTest(name = "{0} — single key: {2} accepted <= {3}")
    @MethodSource("singleKeyLimiters")
    void singleKeyAcceptedMustNotExceedLimit(String name, RateLimiter limiter, int limit) throws Exception {
        int requestsPerThread = 2;
        var latch = new CountDownLatch(THREAD_COUNT);
        var pool = Executors.newFixedThreadPool(THREAD_COUNT);
        var accepted = new AtomicInteger(0);

        for (int t = 0; t < THREAD_COUNT; t++) {
            pool.submit(() -> {
                try {
                    for (int r = 0; r < requestsPerThread; r++) {
                        if (limiter.allow("shared").allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int total = THREAD_COUNT * requestsPerThread;
        int maxAllowed = name.equals("FixedWindow") ? limit * 2 : limit;
        assertTrue(count <= maxAllowed,
                name + ": accepted " + count + " but limit is " + limit
                        + " maxAllowed=" + maxAllowed + " (total requests=" + total + ")");

        System.out.printf("  %-16s single-key  : %d / %d accepted (limit=%d)%n",
                name, count, total, limit);
    }

    @ParameterizedTest(name = "{0} — per-key isolation: total ~= limit * numKeys")
    @MethodSource("multiKeyLimiters")
    void multiKeyNoGlobalLock(String name, RateLimiter limiter) throws Exception {
        int numKeys = THREAD_COUNT;
        int limitPerKey = 5;
        int requestsPerKey = limitPerKey + 10;
        var latch = new CountDownLatch(numKeys);
        var pool = Executors.newFixedThreadPool(numKeys);
        var accepted = new AtomicInteger(0);

        for (int k = 0; k < numKeys; k++) {
            final String key = "key-" + k;
            pool.submit(() -> {
                try {
                    for (int r = 0; r < requestsPerKey; r++) {
                        if (limiter.allow(key).allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int expected = limitPerKey * numKeys;
        assertTrue(count >= expected,
                name + ": total accepted " + count + " is far below expected " + expected
                        + " — possible global lock");

        System.out.printf("  %-16s multi-key   : %d / %d expected (limitPerKey=%d, numKeys=%d)%n",
                name, count, expected, limitPerKey, numKeys);
    }

    @Test
    void fixedWindowSingleKeyRespectsLimit() throws Exception {
        int limit = 100;
        var limiter = new FixedWindowRateLimiterService(limit);
        var latch = new CountDownLatch(THREAD_COUNT);
        var pool = Executors.newFixedThreadPool(THREAD_COUNT);
        var accepted = new AtomicInteger(0);

        for (int t = 0; t < THREAD_COUNT; t++) {
            pool.submit(() -> {
                try {
                    for (int r = 0; r < 3; r++) {
                        if (limiter.allow("k").allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertTrue(accepted.get() <= limit,
                "FixedWindow accepted " + accepted.get() + " but limit is " + limit);
    }

    @Test
    void slidingWindowSingleKeyRespectsLimit() throws Exception {
        int limit = 100;
        var limiter = new SlidingWindowRateLimiterService(limit);
        var latch = new CountDownLatch(THREAD_COUNT);
        var pool = Executors.newFixedThreadPool(THREAD_COUNT);
        var accepted = new AtomicInteger(0);

        for (int t = 0; t < THREAD_COUNT; t++) {
            pool.submit(() -> {
                try {
                    for (int r = 0; r < 3; r++) {
                        if (limiter.allow("k").allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertTrue(accepted.get() <= limit,
                "SlidingWindow accepted " + accepted.get() + " but limit is " + limit);
    }

    @Test
    void tokenBucketSingleKeyRespectsLimit() throws Exception {
        int capacity = 100;
        var limiter = new TokenBucketRateLimiterService(capacity, 0.001);
        var latch = new CountDownLatch(THREAD_COUNT);
        var pool = Executors.newFixedThreadPool(THREAD_COUNT);
        var accepted = new AtomicInteger(0);

        for (int t = 0; t < THREAD_COUNT; t++) {
            pool.submit(() -> {
                try {
                    for (int r = 0; r < 3; r++) {
                        if (limiter.allow("k").allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertTrue(accepted.get() <= capacity,
                "TokenBucket accepted " + accepted.get() + " but capacity is " + capacity);
    }

    @Test
    void leakyBucketSingleKeyRespectsLimit() throws Exception {
        int capacity = 100;
        var limiter = new LeakyBucketRateLimiterService(capacity, 0.001);
        var latch = new CountDownLatch(THREAD_COUNT);
        var pool = Executors.newFixedThreadPool(THREAD_COUNT);
        var accepted = new AtomicInteger(0);

        for (int t = 0; t < THREAD_COUNT; t++) {
            pool.submit(() -> {
                try {
                    for (int r = 0; r < 3; r++) {
                        if (limiter.allow("k").allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        assertTrue(accepted.get() <= capacity,
                "LeakyBucket accepted " + accepted.get() + " but capacity is " + capacity);
    }

    @Test
    void fixedWindowMultiKeyNoGlobalLock() throws Exception {
        int numKeys = THREAD_COUNT;
        int limitPerKey = 5;
        var limiter = new FixedWindowRateLimiterService(limitPerKey);
        var latch = new CountDownLatch(numKeys);
        var pool = Executors.newFixedThreadPool(numKeys);
        var accepted = new AtomicInteger(0);

        for (int k = 0; k < numKeys; k++) {
            final String key = "key-" + k;
            pool.submit(() -> {
                try {
                    for (int r = 0; r < limitPerKey + 10; r++) {
                        if (limiter.allow(key).allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int expected = limitPerKey * numKeys;
        assertTrue(count >= expected,
                "FixedWindow accepted " + count + " but expected >= " + expected);
    }

    @Test
    void slidingWindowMultiKeyNoGlobalLock() throws Exception {
        int numKeys = THREAD_COUNT;
        int limitPerKey = 5;
        var limiter = new SlidingWindowRateLimiterService(limitPerKey);
        var latch = new CountDownLatch(numKeys);
        var pool = Executors.newFixedThreadPool(numKeys);
        var accepted = new AtomicInteger(0);

        for (int k = 0; k < numKeys; k++) {
            final String key = "key-" + k;
            pool.submit(() -> {
                try {
                    for (int r = 0; r < limitPerKey + 10; r++) {
                        if (limiter.allow(key).allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int expected = limitPerKey * numKeys;
        assertTrue(count >= expected,
                "SlidingWindow accepted " + count + " but expected >= " + expected);
    }

    @Test
    void tokenBucketMultiKeyNoGlobalLock() throws Exception {
        int numKeys = THREAD_COUNT;
        int limitPerKey = 5;
        var limiter = new TokenBucketRateLimiterService(limitPerKey, 0.001);
        var latch = new CountDownLatch(numKeys);
        var pool = Executors.newFixedThreadPool(numKeys);
        var accepted = new AtomicInteger(0);

        for (int k = 0; k < numKeys; k++) {
            final String key = "key-" + k;
            pool.submit(() -> {
                try {
                    for (int r = 0; r < limitPerKey + 10; r++) {
                        if (limiter.allow(key).allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int expected = limitPerKey * numKeys;
        assertTrue(count >= expected,
                "TokenBucket accepted " + count + " but expected >= " + expected);
    }

    @Test
    void leakyBucketMultiKeyNoGlobalLock() throws Exception {
        int numKeys = THREAD_COUNT;
        int limitPerKey = 5;
        var limiter = new LeakyBucketRateLimiterService(limitPerKey, 0.001);
        var latch = new CountDownLatch(numKeys);
        var pool = Executors.newFixedThreadPool(numKeys);
        var accepted = new AtomicInteger(0);

        for (int k = 0; k < numKeys; k++) {
            final String key = "key-" + k;
            pool.submit(() -> {
                try {
                    for (int r = 0; r < limitPerKey + 10; r++) {
                        if (limiter.allow(key).allowed()) {
                            accepted.incrementAndGet();
                        }
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        latch.await();
        pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));

        int count = accepted.get();
        int expected = limitPerKey * numKeys;
        assertTrue(count >= expected,
                "LeakyBucket accepted " + count + " but expected >= " + expected);
    }
}
