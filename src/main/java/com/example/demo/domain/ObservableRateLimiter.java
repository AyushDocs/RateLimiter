package com.example.demo.domain;

public interface ObservableRateLimiter extends RateLimiter {
    int getActiveKeyCount();
    long getEstimatedMemoryBytes();
}
