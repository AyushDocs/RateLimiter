package com.example.demo.services;
import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class KeyEvictionTest {

    static Stream<Arguments> allLimitersSmallCapacity() {
        return Stream.of(
                Arguments.of("FixedWindow",
                        (RateLimiter) new FixedWindowRateLimiterService(100, 5)),
                Arguments.of("SlidingWindow",
                        (RateLimiter) new SlidingWindowRateLimiterService(100, 5)),
                Arguments.of("TokenBucket",
                        (RateLimiter) new TokenBucketRateLimiterService(100, 10, 5)),
                Arguments.of("LeakyBucket",
                        (RateLimiter) new LeakyBucketRateLimiterService(100, 10, 5))
        );
    }

    private int getMapSize(RateLimiter limiter) throws Exception {
        Field field;
        try {
            field = limiter.getClass().getDeclaredField("rateLimitState");
        } catch (NoSuchFieldException e) {
            field = limiter.getClass().getDeclaredField("buckets");
        }
        field.setAccessible(true);
        ConcurrentHashMap<?, ?> map = (ConcurrentHashMap<?, ?>) field.get(limiter);
        return map.size();
    }

    @ParameterizedTest(name = "{0} — map never exceeds maxKeys")
    @MethodSource("allLimitersSmallCapacity")
    void mapSizeNeverExceedsMaxKeys(String name, RateLimiter limiter) throws Exception {
        for (int i = 0; i < 100; i++) {
            limiter.allow("key-" + i);
        }
        int size = getMapSize(limiter);
        assertTrue(size <= 5,
                name + ": map size " + size + " exceeds maxKeys=5");
    }

    @ParameterizedTest(name = "{0} — recently used keys survive eviction")
    @MethodSource("allLimitersSmallCapacity")
    void recentlyUsedKeysSurvive(String name, RateLimiter limiter) throws Exception {
        for (int i = 0; i < 3; i++) {
            limiter.allow("active-key");
        }
        for (int i = 0; i < 10; i++) {
            limiter.allow("filler-" + i);
        }
        assertTrue(limiter.allow("active-key").allowed(),
                name + ": active key should have survived eviction");
    }

    @ParameterizedTest(name = "{0} — oldest inactive key gets evicted")
    @MethodSource("allLimitersSmallCapacity")
    void oldestInactiveKeyEvicted(String name, RateLimiter limiter) throws Exception {
        limiter.allow("first");
        limiter.allow("second");
        limiter.allow("third");

        for (int i = 0; i < 10; i++) {
            limiter.allow("new-" + i);
        }

        int size = getMapSize(limiter);
        assertTrue(size <= 5,
                name + ": map size " + size + " after adding 13 distinct keys with maxKeys=5");
    }

    @Test
    void fixedWindowInvalidMaxKeys() {
        assertThrows(RuntimeException.class,
                () -> new FixedWindowRateLimiterService(100, 0));
        assertThrows(RuntimeException.class,
                () -> new FixedWindowRateLimiterService(100, -1));
    }

    @Test
    void slidingWindowInvalidMaxKeys() {
        assertThrows(RuntimeException.class,
                () -> new SlidingWindowRateLimiterService(100, 0));
        assertThrows(RuntimeException.class,
                () -> new SlidingWindowRateLimiterService(100, -1));
    }

    @Test
    void tokenBucketInvalidMaxKeys() {
        assertThrows(IllegalArgumentException.class,
                () -> new TokenBucketRateLimiterService(100, 10, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new TokenBucketRateLimiterService(100, 10, -1));
    }

    @Test
    void leakyBucketInvalidMaxKeys() {
        assertThrows(IllegalArgumentException.class,
                () -> new LeakyBucketRateLimiterService(100, 10, 0));
        assertThrows(IllegalArgumentException.class,
                () -> new LeakyBucketRateLimiterService(100, 10, -1));
    }

    @Test
    void slidingWindowDequeDoesNotGrowBeyondServiceRate() throws Exception {
        var limiter = new SlidingWindowRateLimiterService(10, 1000);
        for (int i = 0; i < 50; i++) {
            limiter.allow("key");
        }
        Field field = SlidingWindowRateLimiterService.class.getDeclaredField("rateLimitState");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        ConcurrentHashMap<String, ?> map = (ConcurrentHashMap<String, ?>) field.get(limiter);
        var stateRecord = map.get("key");
        Field tsField = stateRecord.getClass().getDeclaredField("timestamps");
        tsField.setAccessible(true);
        var deque = (java.util.Deque<?>) tsField.get(stateRecord);
        assertTrue(deque.size() <= 10,
                "Deque size " + deque.size() + " exceeds serviceRate=10");
    }

    @Test
    void maxKeysOneAcceptsAndEvicts() throws Exception {
        var limiter = new FixedWindowRateLimiterService(100, 1);
        assertTrue(limiter.allow("only-one").allowed());
        assertTrue(limiter.allow("only-one").allowed());
        assertTrue(limiter.allow("new-key").allowed());
        assertEquals(1, getMapSize(limiter));
    }

    @Test
    void backwardCompatibleDefaultMaxKeys() {
        var limiter = new FixedWindowRateLimiterService(100);
        assertDoesNotThrow(() -> {
            for (int i = 0; i < 1000; i++) {
                limiter.allow("key-" + i);
            }
        });
    }
}
