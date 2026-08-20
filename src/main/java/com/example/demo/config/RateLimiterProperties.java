package com.example.demo.config;

import com.example.demo.domain.Algorithm;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "rate-limiter")
public class RateLimiterProperties {

    public enum Mode { LOCAL, DISTRIBUTED }

    private Algorithm algorithm = Algorithm.FIXED_WINDOW;
    private Mode mode = Mode.LOCAL;
    private int maxKeys = 10_000;
    private final FixedWindow fixedWindow = new FixedWindow();
    private final SlidingWindow slidingWindow = new SlidingWindow();
    private final TokenBucket tokenBucket = new TokenBucket();
    private final LeakyBucket leakyBucket = new LeakyBucket();

    public Algorithm getAlgorithm() { return algorithm; }
    public void setAlgorithm(Algorithm algorithm) { this.algorithm = algorithm; }

    public Mode getMode() { return mode; }
    public void setMode(Mode mode) { this.mode = mode; }

    public int getMaxKeys() { return maxKeys; }
    public void setMaxKeys(int maxKeys) { this.maxKeys = maxKeys; }

    public FixedWindow getFixedWindow() { return fixedWindow; }
    public SlidingWindow getSlidingWindow() { return slidingWindow; }
    public TokenBucket getTokenBucket() { return tokenBucket; }
    public LeakyBucket getLeakyBucket() { return leakyBucket; }

    public static class FixedWindow {
        private int serviceRate = 100;
        public int getServiceRate() { return serviceRate; }
        public void setServiceRate(int serviceRate) { this.serviceRate = serviceRate; }
    }

    public static class SlidingWindow {
        private int serviceRate = 100;
        public int getServiceRate() { return serviceRate; }
        public void setServiceRate(int serviceRate) { this.serviceRate = serviceRate; }
    }

    public static class TokenBucket {
        private long capacity = 100;
        private double refillRate = 10.0;
        public long getCapacity() { return capacity; }
        public void setCapacity(long capacity) { this.capacity = capacity; }
        public double getRefillRate() { return refillRate; }
        public void setRefillRate(double refillRate) { this.refillRate = refillRate; }
    }

    public static class LeakyBucket {
        private long capacity = 100;
        private double leakRate = 10.0;
        public long getCapacity() { return capacity; }
        public void setCapacity(long capacity) { this.capacity = capacity; }
        public double getLeakRate() { return leakRate; }
        public void setLeakRate(double leakRate) { this.leakRate = leakRate; }
    }
}
