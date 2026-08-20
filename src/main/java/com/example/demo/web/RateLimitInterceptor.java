package com.example.demo.web;

import com.example.demo.domain.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;

    public RateLimitInterceptor(RateLimiter rateLimiter, RateLimitProperties properties) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!properties.isEnabled()) return true;

        String key = extractKey(request);
        if (key == null || key.isBlank()) return true;

        var result = rateLimiter.allow(key);

        if (result.allowed()) {
            response.setHeader("X-RateLimit-Retry-After", "0");
            return true;
        }

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader("Retry-After", String.valueOf(Math.max(1, result.retryTime() / 1000)));
        response.setHeader("X-RateLimit-Retry-After", String.valueOf(result.retryTime()));
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(
                "{\"error\":\"Too Many Requests\",\"retryAfter\":" + result.retryTime() + "}"
        );
        return false;
    }

    String extractKey(HttpServletRequest request) {
        return switch (properties.getKeySource()) {
            case IP -> extractClientIp(request);
            case HEADER -> request.getHeader(properties.getKeyHeader());
            case QUERY_PARAM -> request.getParameter(properties.getKeyParam());
        };
    }

    private String extractClientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }
}
