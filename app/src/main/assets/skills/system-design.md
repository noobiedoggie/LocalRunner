---
name: system-design
description: Software architecture and system design: scale, data, trade-offs.
triggers: system design, architecture, scalable, scalability, microservices, design a system, high availability, load balancer, caching strategy, message queue, distributed system, design twitter, design uber
---
# System design

## Framework (use in this order)
1. Requirements: functional (core use cases, 3-5) and non-functional (users, QPS, latency, availability, consistency, durability, cost, compliance). Ask or assume and state numbers.
2. Estimates (run_js for math): DAU × actions/day ÷ 86,400 = average QPS; peak ≈ 2-10× average; storage = items/day × size × retention; bandwidth.
3. API: main endpoints with request/response.
4. Data model: entities, relationships, access patterns → choose storage.
5. High-level architecture: clients → CDN → load balancer → stateless services → cache → databases/queues/object storage.
6. Deep dives on the hardest parts (hot keys, feed generation, search, consistency).
7. Bottlenecks, failure modes and trade-offs; how it evolves at 10× scale.

## Building blocks
- Load balancer (L4/L7), health checks, autoscaling stateless services.
- Cache: CDN for static, Redis/Memcached for hot reads; patterns: cache-aside, write-through; TTL + invalidation; watch for stampedes (request coalescing, jitter).
- Databases: relational (transactions, joins) for core data; key-value/wide-column (DynamoDB, Cassandra) for massive simple access; document stores for flexible schemas; search (Elasticsearch/OpenSearch); time-series; object storage (S3) for files.
- Scaling data: read replicas, partitioning/sharding (by user_id, hash; avoid hot partitions), consistent hashing.
- Async: queues (SQS, RabbitMQ) for work, logs/streams (Kafka) for events and fan-out; idempotent consumers, dead-letter queues, retries with backoff.
- Consistency: strong vs eventual; CAP/PACELC trade-off; outbox pattern for DB + event atomicity; sagas for distributed transactions.
- Rate limiting: token bucket at gateway.
- Observability: logs, metrics (RED/USE), traces, alerts on SLOs.
- Reliability: redundancy across zones, timeouts, circuit breakers, graceful degradation, backups + tested restores.

## Monolith vs microservices
Start with a modular monolith; split services when team size, independent scaling or deploy cadence demands it. Microservices add network, consistency and ops costs.

## Classic designs (key ideas)
- URL shortener: base62 IDs from counter/Snowflake, KV store, cache hot links, 301/302.
- News feed: fan-out on write for normal users, fan-out on read for celebrities (hybrid), ranked timeline cache.
- Chat: WebSockets, message store partitioned by conversation, delivery receipts, push notifications, offline queue.
- Ride sharing: geospatial index (geohash/H3), matching service, location updates via streaming, surge pricing.
- Rate limiter, file storage (chunking, dedup), notification system (queues per channel, user preferences).

## Output
Requirements + estimates, an ASCII or bullet architecture diagram, component table (Component | Choice | Why), data model, then trade-offs and scaling notes.
