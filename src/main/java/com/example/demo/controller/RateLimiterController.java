package com.example.demo.controller;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/rate-limit")
public class RateLimiterController {

    private final RateLimiter rateLimiter;

    public RateLimiterController(RateLimiter rateLimiter) {
        this.rateLimiter = rateLimiter;
    }

    @GetMapping
    public RateLimiterResult check(@RequestParam String key) {
        return rateLimiter.allow(key);
    }
}
