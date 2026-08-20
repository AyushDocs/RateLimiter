# Loom Video Script — Rate Limiter Service

## Opening (15s)

"Hey, I want to walk you through a rate limiter service I built with Spring Boot. It supports 4 different algorithms, works both in-memory and distributed with Redis, and has full observability with Micrometer. Let me show you how it's structured."

---

## The Problem (30s)

"Rate limiting is fundamental to any API — you need to control how many requests a client can make in a given time window. But different use cases call for different strategies. A fixed window is simple but has boundary spike issues. A sliding window smooths that out. Token bucket allows bursts. Leaky bucket enforces constant output.

I wanted a single service that supports all four, is configurable via YAML, and works whether you're running a single instance or multiple instances behind a load balancer."

---

## Algorithms (1m)

"Let me quickly explain the four algorithms.

**Fixed Window** — Counts requests per second. Simple, but you can get a burst of 2x at window boundaries.

**Sliding Window** — Same concept but uses a rolling window with actual timestamps, so no boundary spikes. Smoother.

**Token Bucket** — Tokens refill at a steady rate. Each request consumes one. Allows bursts up to the bucket capacity, then enforces the refill rate.

**Leaky Bucket** — Requests flow into a bucket that leaks at a fixed rate. If the bucket is full, requests are rejected. This gives you constant, smooth output regardless of input spikes.

Each has tradeoffs — that's why I support all four. You pick the one that fits your use case."

---

## Architecture (1m)

"Let me show the package structure.

The `domain` layer has just the core interface — `RateLimiter` with a single method: `allow(String key)`. Returns whether the request was allowed and a retry-after time. I split observability into a separate `ObservableRateLimiter` interface so distributed implementations don't return misleading zero metrics.

The `services` layer has two abstract base classes. `AbstractLocalRateLimiter` handles the Template Method pattern — eviction, null checks, memory estimation. Subclasses just implement `computeAllow()`. `AbstractDistributedRateLimiter` handles Redis Lua execution and response parsing. Subclasses provide the script and arguments.

`config` has the factory — it uses a registry pattern with a `Map` instead of switch statements, so adding a new algorithm doesn't require modifying the factory.

`metrics` has the `InstrumentedRateLimiter` — a decorator that wraps any rate limiter with Micrometer counters and gauges.

And `web` has the HTTP interceptor that extracts the client key from IP, header, or query param, and returns 429 with proper headers when the limit is hit."

---

## Distributed Mode (1m)

"For distributed mode — multiple app instances sharing the same rate limit — I use Redis Lua scripts.

The key insight is that a rate limiter needs to atomically check a count and then increment it. Without Lua, that's two separate Redis calls, and two instances can both read the same count, both see room, and both increment — you get more requests through than the limit allows.

Lua scripts run atomically inside Redis because Redis is single-threaded. While the script executes, nothing else can touch those keys. So the check-and-increment happens as one indivisible operation. No races.

Each of the four algorithms has its own Lua script tailored to its data structure — hashes for fixed window and token bucket, sorted sets for sliding window."

---

## Configuration (30s)

"Everything is configurable in `application.yaml`. You set the algorithm, mode (local or distributed), max keys for LRU eviction, and per-algorithm parameters.

The interceptor is also configurable — you can set the key source to IP, header, or query param, and exclude specific paths.

Switching algorithms is a one-line YAML change. No code changes needed."

---

## Observability (30s)

"Five Micrometer metrics are exposed at `/actuator/prometheus`.

Three counters — total requests, allowed, rejected — tagged by algorithm.

Two gauges — active keys and estimated memory usage — only wired when the rate limiter is local (not distributed, since the state lives in Redis).

All tagged by `algorithm` so you can filter in Grafana."

---

## Tests (30s)

"134 tests, all green. This includes unit tests for each algorithm, concurrency tests with 50 threads hitting the same key, key eviction tests verifying the map never exceeds `maxKeys`, distributed integration tests with real Redis, interceptor tests, factory tests, and observability tests verifying the gauges track actual key counts."

---

## Key Takeaways (15s)

"To summarize — this is a production-ready rate limiter with 4 algorithms, local and distributed modes, HTTP middleware, YAML-based configuration, full Micrometer observability, and clean architecture with Template Method, Registry, and Decorator patterns. 134 tests, zero warnings.

That's it. Thanks for watching."
