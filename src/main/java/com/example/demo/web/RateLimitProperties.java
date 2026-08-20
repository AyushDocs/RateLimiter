package com.example.demo.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "rate-limiter.interceptor")
public class RateLimitProperties {

    public enum KeySource {
        IP,
        HEADER,
        QUERY_PARAM
    }

    private boolean enabled = true;
    private KeySource keySource = KeySource.IP;
    private String keyHeader = "X-Api-Key";
    private String keyParam = "api_key";
    private List<String> excludePaths = List.of();

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public KeySource getKeySource() { return keySource; }
    public void setKeySource(KeySource keySource) { this.keySource = keySource; }

    public String getKeyHeader() { return keyHeader; }
    public void setKeyHeader(String keyHeader) { this.keyHeader = keyHeader; }

    public String getKeyParam() { return keyParam; }
    public void setKeyParam(String keyParam) { this.keyParam = keyParam; }

    public List<String> getExcludePaths() { return excludePaths; }
    public void setExcludePaths(List<String> excludePaths) { this.excludePaths = excludePaths; }
}
