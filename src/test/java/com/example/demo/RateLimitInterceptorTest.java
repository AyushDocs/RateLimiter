package com.example.demo;

import com.example.demo.domain.RateLimiter;
import com.example.demo.domain.RateLimiterResult;
import com.example.demo.web.RateLimitInterceptor;
import com.example.demo.web.RateLimitProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RateLimitInterceptorTest {

    private RateLimiter mockLimiter;
    private RateLimitProperties properties;
    private RateLimitInterceptor interceptor;

    @BeforeEach
    void setup() {
        mockLimiter = mock(RateLimiter.class);
        properties = new RateLimitProperties();
        properties.setEnabled(true);
        properties.setKeySource(RateLimitProperties.KeySource.IP);
        interceptor = new RateLimitInterceptor(mockLimiter, properties);
    }

    private MockHttpServletRequest req(String path) {
        var request = new MockHttpServletRequest("GET", path);
        request.setRemoteAddr("192.168.1.100");
        return request;
    }

    @Test
    void allowed_requestPassesThrough() throws Exception {
        when(mockLimiter.allow("192.168.1.100")).thenReturn(new RateLimiterResult(true, 0));
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(req("/api/hello"), response, new Object()));
        assertEquals(200, response.getStatus());
        assertEquals("0", response.getHeader("X-RateLimit-Retry-After"));
    }

    @Test
    void rejected_returns429() throws Exception {
        when(mockLimiter.allow("192.168.1.100")).thenReturn(new RateLimiterResult(false, 5000));
        var response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(req("/api/hello"), response, new Object()));
        assertEquals(429, response.getStatus());
    }

    @Test
    void rejected_setsRetryAfterHeader_seconds() throws Exception {
        when(mockLimiter.allow("192.168.1.100")).thenReturn(new RateLimiterResult(false, 5000));
        var response = new MockHttpServletResponse();

        interceptor.preHandle(req("/api/hello"), response, new Object());

        assertEquals("5", response.getHeader("Retry-After"));
        assertEquals("5000", response.getHeader("X-RateLimit-Retry-After"));
    }

    @Test
    void rejected_retryAfterMinimumOneSecond() throws Exception {
        when(mockLimiter.allow("192.168.1.100")).thenReturn(new RateLimiterResult(false, 500));
        var response = new MockHttpServletResponse();

        interceptor.preHandle(req("/api/hello"), response, new Object());

        assertEquals("1", response.getHeader("Retry-After"));
    }

    @Test
    void rejected_returnsJsonBody() throws Exception {
        when(mockLimiter.allow("192.168.1.100")).thenReturn(new RateLimiterResult(false, 3000));
        var response = new MockHttpServletResponse();

        interceptor.preHandle(req("/api/hello"), response, new Object());

        assertEquals("application/json", response.getContentType());
        assertTrue(response.getContentAsString().contains("Too Many Requests"));
        assertTrue(response.getContentAsString().contains("3000"));
    }

    @Test
    void disabled_interceptorPassesThrough() throws Exception {
        properties.setEnabled(false);
        when(mockLimiter.allow(anyString())).thenReturn(new RateLimiterResult(false, 9999));
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(req("/api/hello"), response, new Object()));
        assertEquals(200, response.getStatus());
        verify(mockLimiter, never()).allow(anyString());
    }

    @Test
    void keySource_header_usesHeaderValue() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.HEADER);
        properties.setKeyHeader("X-Api-Key");
        when(mockLimiter.allow("my-api-key-123")).thenReturn(new RateLimiterResult(true, 0));

        var request = req("/api/hello");
        request.addHeader("X-Api-Key", "my-api-key-123");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter).allow("my-api-key-123");
    }

    @Test
    void keySource_queryParam_usesParamValue() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.QUERY_PARAM);
        properties.setKeyParam("api_key");
        when(mockLimiter.allow("param-key-abc")).thenReturn(new RateLimiterResult(true, 0));

        var request = req("/api/hello");
        request.setParameter("api_key", "param-key-abc");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter).allow("param-key-abc");
    }

    @Test
    void keySource_ip_usesRemoteAddr() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.IP);
        when(mockLimiter.allow("10.0.0.1")).thenReturn(new RateLimiterResult(true, 0));

        var request = req("/api/hello");
        request.setRemoteAddr("10.0.0.1");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter).allow("10.0.0.1");
    }

    @Test
    void keySource_ip_xffPreferredOverRemoteAddr() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.IP);
        when(mockLimiter.allow("203.0.113.50")).thenReturn(new RateLimiterResult(true, 0));

        var request = req("/api/hello");
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Forwarded-For", "203.0.113.50, 70.41.3.18");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter).allow("203.0.113.50");
    }

    @Test
    void keySource_ip_realIpFallback() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.IP);
        when(mockLimiter.allow("198.51.100.77")).thenReturn(new RateLimiterResult(true, 0));

        var request = req("/api/hello");
        request.setRemoteAddr("127.0.0.1");
        request.addHeader("X-Real-IP", "198.51.100.77");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter).allow("198.51.100.77");
    }

    @Test
    void blankKey_passesThrough() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.HEADER);
        properties.setKeyHeader("X-Api-Key");
        var request = req("/api/hello");
        request.addHeader("X-Api-Key", "   ");
        var response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        verify(mockLimiter, never()).allow(anyString());
    }

    @Test
    void multipleKeys_independentLimits() throws Exception {
        properties.setKeySource(RateLimitProperties.KeySource.HEADER);
        properties.setKeyHeader("X-Api-Key");
        when(mockLimiter.allow("client-a")).thenReturn(new RateLimiterResult(false, 2000));
        when(mockLimiter.allow("client-b")).thenReturn(new RateLimiterResult(true, 0));

        var reqA = req("/api/hello");
        reqA.addHeader("X-Api-Key", "client-a");
        var resA = new MockHttpServletResponse();

        var reqB = req("/api/hello");
        reqB.addHeader("X-Api-Key", "client-b");
        var resB = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(reqA, resA, new Object()));
        assertEquals(429, resA.getStatus());

        assertTrue(interceptor.preHandle(reqB, resB, new Object()));
        assertEquals(200, resB.getStatus());
    }
}
