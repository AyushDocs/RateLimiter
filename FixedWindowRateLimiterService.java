
import java.util.HashMap;
import java.util.Map;


class FixedWindowRateLimiterService implements RateLimiter {
    // in number of requests per second
    private final int serviceRate;
    public static final int MAX_SERVICE_RATE=(int) 1e6;
    private final Map<String,RateLimitState> ratelimitState;

    private record RateLimitState(long windowStart,long requestCount) {}

    public FixedWindowRateLimiterService(int serviceRate) {
        if(serviceRate<0 || serviceRate>MAX_SERVICE_RATE)
            throw new  RuntimeException("service rate must be a number between 0 and "+MAX_SERVICE_RATE);
        this.serviceRate = serviceRate;
        this.ratelimitState=new HashMap<>();
    }
    
    @Override
    public RateLimiterResult allow(String key) {
        if(serviceRate==0){
            return new RateLimiterResult(false,10000l);     
        }
        long currentTime=System.currentTimeMillis();
        currentTime/=1000;

        if(!ratelimitState.containsKey(key)){
            ratelimitState.put(key, new RateLimitState(currentTime, 1l));
            return new RateLimiterResult(true,0l);
        }
        RateLimitState state=ratelimitState.get(key);
        long windowStart=state.windowStart;
        long requestCount=state.requestCount;

        if (windowStart < currentTime) {
            ratelimitState.put(
                key,
                new RateLimitState(currentTime, 1L)
            );
            return new RateLimiterResult(true, 0L);
        }

        if (windowStart > currentTime) {
            throw new RuntimeException(
                "how is your request time less than your last request time"
            );
        }

        if (requestCount >= serviceRate) {
            return new RateLimiterResult(false, 1L);
        }

        ratelimitState.put(
            key,
            new RateLimitState(windowStart, requestCount + 1)
        );

        return new RateLimiterResult(true, 0L);
    }
}