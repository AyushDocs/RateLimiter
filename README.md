# Rate Limiter Service

A production-ready rate limiter built with Spring Boot, supporting 4 algorithms in both local (in-memory) and distributed (Redis-backed) modes.

## Algorithms

| Algorithm | How It Works | Best For |
|-----------|-------------|----------|
| **Fixed Window** | Counts requests per fixed time window (1s) | Simple, predictable limits |
| **Sliding Window** | Counts requests in a rolling 1s window using timestamps | Smoother rate limiting, no boundary spikes |
| **Token Bucket** | Tokens refill at a steady rate, each request consumes one | Burst-tolerant with sustained limits |
| **Leaky Bucket** | Requests queue in a bucket that leaks at a fixed rate | Smooth, constant-rate output |

## Quick Start

```bash
# Start Redis (required for distributed mode)
docker run -d --name redis-rate-limiter -p 6379:6379 redis:7-alpine

# Run the app
mvn spring-boot:run
```

## Configuration

All settings live in `application.yaml` under `rate-limiter`:

```yaml
rate-limiter:
  algorithm: FIXED_WINDOW    # FIXED_WINDOW | SLIDING_WINDOW | TOKEN_BUCKET | LEAKY_BUCKET
  mode: LOCAL                # LOCAL | DISTRIBUTED
  max-keys: 10000            # max tracked keys (LRU eviction)
  fixed-window:
    service-rate: 100
  sliding-window:
    service-rate: 100
  token-bucket:
    capacity: 100
    refill-rate: 10.0
  leaky-bucket:
    capacity: 100
    leak-rate: 10.0
  interceptor:
    enabled: true
    key-source: IP           # IP | HEADER | QUERY_PARAM
    key-header: X-Api-Key
    key-param: api_key
```

## API Endpoints

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/hello` | Demo endpoint (rate-limited) |
| `GET` | `/api/status` | Demo endpoint (rate-limited) |
| `GET` | `/api/rate-limit?key=<name>` | Manual rate limit check |

## HTTP Middleware

The `RateLimitInterceptor` automatically rate-limits all `/api/**` requests (excluding `/api/rate-limit`). When the limit is exceeded:

- Returns `429 Too Many Requests`
- Sets `Retry-After` header (seconds)
- Sets `X-RateLimit-Retry-After` header (milliseconds)
- Response body: `{"error": "Too Many Requests", "retryAfter": <ms>}`

## Observability

Micrometer metrics are exposed at `/actuator/prometheus`:

| Metric | Type | Description |
|--------|------|-------------|
| `rate_limit_requests_total` | Counter | Total requests (tagged by `algorithm`) |
| `rate_limit_allowed_total` | Counter | Allowed requests |
| `rate_limit_rejected_total` | Counter | Rejected requests |
| `rate_limit_keys_active` | Gauge | Currently tracked keys (local mode only) |
| `rate_limit_state_memory_bytes` | Gauge | Estimated memory usage (local mode only) |

## Architecture

```
com.example.demo
├── domain/              # Core interfaces and types
│   ├── RateLimiter            — allow(String key) interface
│   ├── ObservableRateLimiter  — adds getActiveKeyCount/getEstimatedMemoryBytes
│   ├── RateLimiterResult      — record(boolean allowed, long retryTime)
│   └── Algorithm              — enum of 4 algorithms
├── services/            # Implementations
│   ├── AbstractLocalRateLimiter       — template method (eviction, null check, observability)
│   ├── AbstractDistributedRateLimiter — template method (Redis Lua exec, response parsing)
│   ├── RateLimitConstants             — centralized validation
│   ├── FixedWindowRateLimiter         — local
│   ├── SlidingWindowRateLimiter       — local
│   ├── TokenBucketRateLimiter         — local
│   ├── LeakyBucketRateLimiter         — local
│   ├── DistributedFixedWindowRateLimiter   — Redis Lua
│   ├── DistributedSlidingWindowRateLimiter — Redis Lua
│   ├── DistributedTokenBucketRateLimiter   — Redis Lua
│   └── DistributedLeakyBucketRateLimiter   — Redis Lua
├── config/              # Spring configuration
│   ├── RateLimiterConfig      — @Bean wiring via factory
│   ├── RateLimiterFactory     — registry pattern (Map<Algorithm, Function>)
│   └── RateLimiterProperties  — @ConfigurationProperties
├── metrics/             # Observability
│   └── InstrumentedRateLimiter — decorator adding Micrometer counters/gauges
├── web/                 # HTTP layer
│   ├── RateLimitInterceptor   — key extraction (IP/header/query), 429 response
│   ├── RateLimitProperties    — interceptor config
│   └── WebMvcConfig           — registers interceptor
└── controller/          # REST endpoints
    ├── RateLimiterController  — /api/rate-limit
    └── SampleController       — /api/hello, /api/status
```

## Design Patterns

- **Template Method** — `AbstractLocalRateLimiter` handles eviction, null checks, observability; subclasses only implement `computeAllow()`
- **Template Method** — `AbstractDistributedRateLimiter` handles Redis execution and response parsing; subclasses only provide Lua script and args
- **Registry** — `RateLimiterFactory` uses `Map<Algorithm, Function>` instead of switch statements (OCP)
- **Decorator** — `InstrumentedRateLimiter` wraps any `RateLimiter` with metrics (SRP)
- **ISP** — Split `RateLimiter` from `ObservableRateLimiter` so distributed impls don't return misleading zero metrics

## Key Design Decisions

- **Lua scripts** — All distributed rate limiters use Redis Lua scripts for atomic check-and-modify operations, preventing race conditions between multiple app instances
- **LRU eviction** — Local mode evicts oldest-accessed keys when `maxKeys` is reached
- **`ConcurrentHashMap.compute()`** — Per-key atomic operations without external locks
- **Null key handling** — All implementations throw `IllegalArgumentException` for null keys

## Tech Stack

- Java 17
- Spring Boot 4.1.0
- Spring Data Redis (Lettuce)
- Micrometer + Actuator
- JUnit 5 + Mockito
- 134 tests (all green)
