import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

public class LeakyBucketRateLimiterService implements RateLimiter {
    private final long capacity;
    private final double leakRate;
    private final ConcurrentHashMap<String, BucketState> buckets;
    public static final int MAX_LEAK_RATE=(int) 1e6;
    public static final int MAX_BUCKET_CAPACITY=(int) 1e6;

    private record BucketState(double water,long lastLeakTime) {}

    public LeakyBucketRateLimiterService(long capacity, double leakRate) {
        if (capacity <= 0 || capacity>MAX_BUCKET_CAPACITY) 
            throw new IllegalArgumentException("capacity must be greater than 0");

        if (leakRate <= 0 || leakRate>MAX_LEAK_RATE) 
            throw new IllegalArgumentException("leak rate must be greater than 0");
        
        this.capacity = capacity;
        this.leakRate = leakRate;
        this.buckets = new ConcurrentHashMap<>();
    }

    @Override
    public RateLimiterResult allow(String key) {
        if (key == null)
            throw new IllegalArgumentException("key cannot be null");

        long currentTime = System.nanoTime();
        AtomicReference<RateLimiterResult> result =new AtomicReference<>();

        buckets.compute(key, (k, state) -> {
            if (state == null) {
                result.set(new RateLimiterResult(true, 0L));
                return new BucketState(1.0,currentTime);
            }

            long elapsedNanos =currentTime - state.lastLeakTime();
            double elapsedSeconds =elapsedNanos / 1_000_000_000.0;
            double leaked =elapsedSeconds * leakRate;
            double water =Math.max(0.0, state.water() - leaked);

            if (water >= capacity) {
                double excess = water - capacity + 1.0;
                long retryAfterMillis =(long) Math.ceil((excess / leakRate) * 1000.0);
                result.set(new RateLimiterResult(false,retryAfterMillis));
                return new BucketState(water,currentTime);
            }

            water += 1.0;
            result.set(new RateLimiterResult(true,0L));
            return new BucketState(water,currentTime);
        });

        return result.get();
    }
}