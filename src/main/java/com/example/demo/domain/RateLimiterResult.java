package com.example.demo.domain;

public record RateLimiterResult(boolean allowed, long retryTime) {

}
