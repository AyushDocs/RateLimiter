package com.example.demo;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "rate-limiter.algorithm=SLIDING_WINDOW",
        "rate-limiter.mode=LOCAL",
        "rate-limiter.sliding-window.service-rate=3",
        "rate-limiter.interceptor.enabled=true",
        "rate-limiter.interceptor.key-source=HEADER",
        "rate-limiter.interceptor.key-header=X-Api-Key"
})
@AutoConfigureMockMvc
class RateLimitInterceptorIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void allowedRequest_returns200WithBody() throws Exception {
        mockMvc.perform(get("/api/hello").header("X-Api-Key", "test-client"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Hello, world!"))
                .andExpect(header().exists("X-RateLimit-Retry-After"));
    }

    @Test
    void rateLimited_returns429WithRetryAfter() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/hello").header("X-Api-Key", "burst-client"))
                    .andExpect(status().isOk());
        }

        mockMvc.perform(get("/api/hello").header("X-Api-Key", "burst-client"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.error").value("Too Many Requests"));
    }

    @Test
    void differentClients_independentLimits() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/hello").header("X-Api-Key", "client-a"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/hello").header("X-Api-Key", "client-a"))
                .andExpect(status().isTooManyRequests());

        mockMvc.perform(get("/api/hello").header("X-Api-Key", "client-b"))
                .andExpect(status().isOk());
    }

    @Test
    void rateLimitEndpoint_notIntercepted() throws Exception {
        mockMvc.perform(get("/api/rate-limit").param("key", "test"))
                .andExpect(status().isOk());
    }

    @Test
    void multipleEndpoints_protectedBySameLimiter() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(get("/api/hello").header("X-Api-Key", "multi-ep"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/status").header("X-Api-Key", "multi-ep"))
                .andExpect(status().isTooManyRequests());
    }
}
