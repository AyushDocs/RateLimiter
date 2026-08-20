import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

class FixedWindowRateLimiterService implements RateLimiter {

    // in number of requests per second
    private final int serviceRate;

    public static final int MAX_SERVICE_RATE = (int) 1e6;

    private final ConcurrentHashMap<String, RateLimitState> rateLimitState;

    private record RateLimitState(
        long windowStart,
        long requestCount
    ) {}

    public FixedWindowRateLimiterService(int serviceRate) {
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

        long currentTime = System.currentTimeMillis() / 1000;

        AtomicReference<RateLimiterResult> result =
            new AtomicReference<>();

        rateLimitState.compute(key, (k, state) -> {

            if (state == null) {
                result.set(new RateLimiterResult(true, 0L));
                return new RateLimitState(currentTime, 1L);
            }

            long windowStart = state.windowStart();
            long requestCount = state.requestCount();

            if (windowStart < currentTime) {
                result.set(new RateLimiterResult(true, 0L));
                return new RateLimitState(currentTime, 1L);
            }

            if (windowStart > currentTime) {
                throw new RuntimeException(
                    "how is your request time less than your last request time"
                );
            }

            if (requestCount >= serviceRate) {
                result.set(new RateLimiterResult(false, 1L));
                return state;
            }

            result.set(new RateLimiterResult(true, 0L));

            return new RateLimitState(
                windowStart,
                requestCount + 1
            );
        });

        return result.get();
    }
}