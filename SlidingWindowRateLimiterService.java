import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

class SlidingWindowRateLimiterService implements RateLimiter {
    // number of requests allowed per second
    private final int serviceRate;
    public static final int MAX_SERVICE_RATE = (int) 1e6;
    private static final long WINDOW_SIZE = 1000L;
    private final ConcurrentHashMap<String, RateLimitState> rateLimitState;
    private record RateLimitState(Deque<Long> timestamps) {}

    public SlidingWindowRateLimiterService(int serviceRate) {
        if (serviceRate < 0 || serviceRate > MAX_SERVICE_RATE) {
            throw new RuntimeException(
                "service rate must be a number between 0 and " + MAX_SERVICE_RATE
            );
        }

        this.serviceRate = serviceRate;
        this.rateLimitState = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (serviceRate == 0) {
            return new RateLimiterResult(false, 10000L);
        }
        long currentTime = System.currentTimeMillis();
        long windowStart = currentTime - WINDOW_SIZE;
        AtomicReference<RateLimiterResult> result = new AtomicReference<>();
        rateLimitState.compute(key, (k, state) -> {
            Deque<Long> timestamps;

            if (state == null) timestamps = new ArrayDeque<>();
            else timestamps = state.timestamps();
        
            while (!timestamps.isEmpty() && timestamps.peekFirst() <= windowStart)
                timestamps.pollFirst();
            
            if (timestamps.size() >= serviceRate) {
                result.set(new RateLimiterResult(false, 1L));
                return new RateLimitState(timestamps);
            }
            timestamps.addLast(currentTime);
            result.set(new RateLimiterResult(true, 0L));
            return new RateLimitState(timestamps);
        });

        return result.get();
    }
}