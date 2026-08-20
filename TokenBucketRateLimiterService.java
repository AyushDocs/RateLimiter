import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class TokenBucketRateLimiterService implements RateLimiter {
    private final long capacity;
    private final double refillRate;
    private final ConcurrentHashMap<String, BucketState> buckets;
    public static final int MAX_REFILL_RATE=(int) 1e6;
    public static final int MAX_BUCKET_CAPACITY=(int) 1e6;
    private record BucketState(
        double tokens,
        long lastRefillTime
    ) {}

    public TokenBucketRateLimiterService(long capacity, double refillRate) {
        if (capacity <= 0 || capacity > MAX_BUCKET_CAPACITY)
            throw new IllegalArgumentException("capacity must be greater than 0 and less than 1e6");

        if (refillRate <= 0 || refillRate> MAX_REFILL_RATE) {
            throw new IllegalArgumentException("refill rate must be greater than 0 and less than 1e6");
        }

        this.capacity = capacity;
        this.refillRate = refillRate;
        this.buckets = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        long currentTime = System.nanoTime();
        AtomicReference<RateLimiterResult> result = new AtomicReference<>();

        buckets.compute(key, (k, state) -> {
            if (state == null) {
                result.set(new RateLimiterResult(true, 0L));
                return new BucketState(capacity - 1,currentTime);
            }

            long elapsedNanos = currentTime - state.lastRefillTime();
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;

            double tokens = Math.min(capacity,state.tokens() + elapsedSeconds * refillRate);

            if (tokens < 1.0) {
                result.set(new RateLimiterResult(false, 1L));
                return new BucketState(
                    tokens,
                    currentTime
                );
            }
            tokens -= 1.0;
            result.set(new RateLimiterResult(true, 0L));
            return new BucketState(tokens,currentTime);
        });

        return result.get();
    }
}