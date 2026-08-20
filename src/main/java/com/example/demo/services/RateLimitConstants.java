package com.example.demo.services;

public final class RateLimitConstants {
    public static final int MAX_RATE = 1_000_000;
    public static final long MAX_CAPACITY = 1_000_000;
    public static final int DEFAULT_MAX_KEYS = 10_000;

    private RateLimitConstants() {}

    public static void requireValidServiceRate(int rate) {
        if (rate < 0 || rate > MAX_RATE)
            throw new IllegalArgumentException("service rate must be between 0 and " + MAX_RATE);
    }

    public static void requireValidCapacity(long capacity) {
        if (capacity <= 0 || capacity > MAX_CAPACITY)
            throw new IllegalArgumentException("capacity must be between 1 and " + MAX_CAPACITY);
    }

    public static void requireValidRate(double rate, String name) {
        if (rate <= 0 || rate > MAX_RATE)
            throw new IllegalArgumentException(name + " must be between 0 (exclusive) and " + MAX_RATE);
    }

    public static void requirePositiveKeys(int maxKeys) {
        if (maxKeys <= 0)
            throw new IllegalArgumentException("maxKeys must be > 0, got " + maxKeys);
    }
}
