interface RateLimiter{
    RateLimiterResult allow(String key);
}