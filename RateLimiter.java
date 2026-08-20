interface RateLimiter{
    boolean allow(String key);
}