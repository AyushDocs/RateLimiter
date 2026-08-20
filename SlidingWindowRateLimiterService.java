import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

class SlidingWindowRateLimiterService implements RateLimiter {
    private final int serviceRate;
    private final long windowSize;
    public static final int MAX_SERVICE_RATE = (int) 1e6;

    private final ConcurrentHashMap<String, Deque<Long>> rateLimitState;

    public SlidingWindowRateLimiterService(int serviceRate,int windowSize) {
        if (serviceRate < 0 || serviceRate > MAX_SERVICE_RATE) {
            throw new RuntimeException(
                "service rate must be a number between 0 and " + MAX_SERVICE_RATE
            );
        }

        this.serviceRate = serviceRate;
        this.windowSize=windowSize;
        this.rateLimitState = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0)
            return new RateLimiterResult(false, 10000L);
        long currentTime = System.currentTimeMillis();
        Deque<Long> q = rateLimitState.computeIfAbsent(key,k -> new ConcurrentLinkedDeque<>());
        long windowStart = currentTime - windowSize;

        while (true) {
            Long timestamp = q.peekFirst();
            if (timestamp == null || timestamp > windowStart)
                break;
            q.pollFirst();
        }

        if (q.size() >= serviceRate)
            return new RateLimiterResult(false, 1L);

        q.addLast(currentTime);
        return new RateLimiterResult(true, 0L);
    }
}