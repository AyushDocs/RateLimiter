
import java.util.HashMap;
import java.util.Map;


class FixedWindowRateLimiterService implements RateLimiter {
    // in number of requests per second
    private final int serviceRate;
    public static final int MAX_SERVICE_RATE=(int) 1e6;
    private final Map<String,Long> windowStart;
    private final Map<String,Long> requestCount;
    
    public FixedWindowRateLimiterService(int serviceRate) {
        if(serviceRate<0 || serviceRate>MAX_SERVICE_RATE)
            throw new  RuntimeException("service rate must be a number between 0 and "+MAX_SERVICE_RATE);
        this.serviceRate = serviceRate;
        this.windowStart=new HashMap<>();
        this.requestCount=new HashMap<>();
    }
    
    @Override
    public RateLimiterResult allow(String key) {
        if(serviceRate==0){
            return new RateLimiterResult(false,10000l);     
        }
        long currentTime=System.currentTimeMillis();
        currentTime/=1000;
        if((!windowStart.containsKey(key) && requestCount.containsKey(key))||(windowStart.containsKey(key) && !requestCount.containsKey(key)))
            throw new RuntimeException("how did you reach here, invariant broken");

        if(!windowStart.containsKey(key)){
            windowStart.put(key, currentTime);
            requestCount.put(key, 1l);
            return new RateLimiterResult(true,0l);
        }
        if(windowStart.get(key)<currentTime){
            windowStart.replace(key, currentTime);
            requestCount.replace(key, 1l);
            return new RateLimiterResult(true,0l);
        }
        if(windowStart.get(key)>currentTime){
            throw new RuntimeException("how is your request time less than you rlast request time");
        }
        if(requestCount.get(key)>=serviceRate){
            return new RateLimiterResult(false,1l);
        }
        requestCount.replace(key,requestCount.get(key)+1);
        return new RateLimiterResult(true,0l);
    }
}