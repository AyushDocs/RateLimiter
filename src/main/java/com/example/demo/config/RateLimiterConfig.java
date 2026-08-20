package com.example.demo.config;

import com.example.demo.domain.Algorithm;
import com.example.demo.domain.RateLimiter;
import com.example.demo.metrics.InstrumentedRateLimiter;
import com.example.demo.services.*;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.beans.factory.ObjectProvider;

@Configuration
@EnableConfigurationProperties(RateLimiterProperties.class)
public class RateLimiterConfig {

    @Bean
    @ConditionalOnMissingBean(RateLimiter.class)
    public RateLimiter rateLimiter(
            RateLimiterProperties props,
            MeterRegistry registry,
            ObjectProvider<StringRedisTemplate> redisTemplate) {
        return RateLimiterFactory.create(props, redisTemplate.getIfAvailable(), registry);
    }
}
