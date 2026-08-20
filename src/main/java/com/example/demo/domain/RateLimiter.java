package com.example.demo.domain;

public interface RateLimiter {
    RateLimiterResult allow(String key);

    default int getActiveKeyCount() { return 0; }

    default long getEstimatedMemoryBytes() { return 0L; }
}
