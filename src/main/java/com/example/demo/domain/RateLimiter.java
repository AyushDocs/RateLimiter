package com.example.demo.domain;

public interface RateLimiter {
    RateLimiterResult allow(String key);
}
