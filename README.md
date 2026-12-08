# Hook Relay

Hook Relay is a self-hostable webhook relay and reliable event delivery service built as a Java 21 / Spring Boot 3 modular monolith using PostgreSQL as a durable event queue.

## Architecture

Hook Relay receives incoming webhook POST requests, persists them to PostgreSQL before returning `202 Accepted`, and dispatches deliveries asynchronously across a bounded `ExecutorService` worker pool.

```text
Source ──POST /hook/{relayId}──▶ WebhookController ──▶ WebhookAuthenticator + IngestionRateLimiter
                                         │
                                         ▼ (persisted before 202 Accepted)
                                PostgreSQL (webhook_events)
                                         │
                  ┌──────────────────────┴──────────────────────┐
                  ▼                                             ▼
      DeliveryScheduler (1s poll)                   RecoveryScheduler (15s sweep)
   SELECT ... FOR UPDATE SKIP LOCKED              Expires timed-out events & abandoned leases
                  │
                  ▼
       WorkerManager (bounded ExecutorService, default 10 workers)
                  │
                  ▼ (outside DB transaction)
       DeliveryService + DestinationValidator + HookRelayDnsResolverProvider
                  │
        ┌─────────┴──────────┬──────────────────────┐
        ▼                    ▼                      ▼
   2xx -> DELIVERED     408/429/5xx/IO         3xx/4xx/Exhausted/Expired
                       -> RETRY_SCHEDULED          -> DEAD_LETTER
```

### Logical Components
- **Relay Management (`RelayController`, `RelayService`)**: CRUD for relay endpoints, per-relay secret hashing (`SHA-256`), optional HMAC-SHA256 signature verification, retry/retention defaults, and SSRF validation.
- **Webhook Ingestion (`WebhookController`, `IngestionService`)**: Streaming payload size enforcement (`maxPayloadBytes`), secret/HMAC authentication, token-bucket rate limiting, header filtering, and policy/destination snapshotting at ingestion time.
- **Persistent Queue & Delivery (`EventRepository`, `DeliveryScheduler`, `WorkerManager`, `DeliveryService`)**: Atomic claiming via `SELECT ... FOR UPDATE SKIP LOCKED`, processing leases with `claimToken` fencing so stale workers cannot overwrite newer states, and Java `HttpClient` forwarding with redirects disabled (`HttpClient.Redirect.NEVER`).
- **Retry & Dead Letter Queue (`RetryPolicy`, `RetryService`, `DeadLetterController`, `DeadLetterService`)**: Exponential backoff with jitter, `Retry-After` clamping, and logical DLQ (`DEAD_LETTER` status) supporting manual replay (`replayOfEventId`) and deletion.
- **Security & SSRF Protection (`SecurityConfig`, `DestinationValidator`, `HookRelayDnsResolverProvider`)**: Spring Security HTTP Basic auth on `/api/**` and `/actuator/**` (with `/actuator/health` and `/hook/**` open as required), blocked private/loopback/link-local/reserved IPv4 & IPv6 CIDRs, and Java 21 `InetAddressResolverProvider` enforcement at socket resolution time.
- **Operational Dashboard (`src/main/resources/static/`)**: Lightweight HTML/CSS/JS UI served at `/` for overview stats, relay CRUD, event/attempt inspection, and DLQ replay/deletion.

### Delivery Guarantee
Hook Relay provides **at-least-once delivery** within each event's configured retry and retention policy. Forwarded requests include `X-Hook-Relay-Event-Id`, `X-Hook-Relay-Id`, `X-Hook-Relay-Delivery-Attempt`, and (on replays) `X-Hook-Relay-Original-Event-Id` so destinations can deduplicate.

---

## Setup & Deployment

### 1. Docker Compose (Recommended)
1. Copy `.env.example` to `.env` and update `HOOKRELAY_ADMIN_PASSWORD` and `POSTGRES_PASSWORD`:
   ```bash
   cp .env.example .env
   ```
2. Build and start Hook Relay and PostgreSQL 16:
   ```bash
   docker compose up --build
   ```
3. Open the operational dashboard at `http://localhost:8080/` and sign in with `HOOKRELAY_ADMIN_USERNAME` / `HOOKRELAY_ADMIN_PASSWORD`.

### 2. Local Development (Maven + PostgreSQL)
Prerequisites: Java 21, Maven 3.9+, and a running PostgreSQL 16 instance (or Docker for Testcontainers).
```bash
export SPRING_PROFILES_ACTIVE=dev
mvn spring-boot:run
```

---

## Configuration Options

All settings can be overridden via environment variables (see `.env.example` and `src/main/resources/application.yml`):

| Environment Variable | Default | Description |
| :--- | :--- | :--- |
| `SERVER_PORT` | `8080` | HTTP server port |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/hookrelay` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `hookrelay` | Database username |
| `SPRING_DATASOURCE_PASSWORD` | `hookrelay_secret` | Database password |
| `HOOKRELAY_ADMIN_USERNAME` | `admin` | Management API & dashboard username |
| `HOOKRELAY_ADMIN_PASSWORD` | `admin` | Management API & dashboard password |
| `HOOKRELAY_WORKERS` | `10` | Bounded delivery worker pool size |
| `HOOKRELAY_POLL_INTERVAL_MS` | `1000` | Queue polling interval in ms |
| `HOOKRELAY_CONNECT_TIMEOUT_MS` | `5000` | Outbound HTTP connect timeout in ms |
| `HOOKRELAY_REQUEST_TIMEOUT_MS` | `10000` | Outbound HTTP request timeout in ms |
| `HOOKRELAY_LEASE_SECONDS` | `60` | Worker processing lease duration in seconds |
| `HOOKRELAY_MAX_PAYLOAD_BYTES` | `1048576` | Maximum webhook payload size (1 MB) |
| `HOOKRELAY_MAX_QUEUE_SIZE` | `100000` | Maximum active queue depth before 503 backpressure |
| `HOOKRELAY_DEFAULT_MAX_ATTEMPTS` | `5` | Default maximum delivery attempts (including initial) |
| `HOOKRELAY_DEFAULT_INITIAL_RETRY_DELAY_MS` | `10000` | Default initial retry delay in ms |
| `HOOKRELAY_DEFAULT_MAX_RETRY_DELAY_MS` | `1800000` | Default maximum retry delay (30 minutes) |
| `HOOKRELAY_DEFAULT_RETENTION_SECONDS` | `86400` | Default pending event retention (24 hours) |
| `HOOKRELAY_COMPLETED_RETENTION_DAYS` | `7` | Delivered event history retention in days |
| `HOOKRELAY_DLQ_RETENTION_DAYS` | `30` | Dead letter history retention in days |
| `HOOKRELAY_ALLOW_PRIVATE_DESTINATIONS` | `false` | Allow private/loopback destinations (keep `false` in production) |
| `HOOKRELAY_RATE_LIMIT_REQUESTS_PER_SECOND` | `100` | Per-relay sustained ingestion rate limit |
| `HOOKRELAY_RATE_LIMIT_BURST` | `200` | Per-relay token bucket burst size |

---

## REST API Examples

### Create a Relay
```bash
curl -u admin:changeme_admin_password -X POST http://localhost:8080/api/relays \
  -H "Content-Type: application/json" \
  -d '{
    "name": "orders-prod",
    "destinationUrl": "https://example.com/webhooks/orders",
    "maxAttempts": 5,
    "initialRetryDelay": 10000,
    "maxRetryDelay": 1800000,
    "retentionDuration": 86400
  }'
```
The response returns the generated `id`, `ingestionPath` (`/hook/{relayId}`), and one-time `secret` (`hr_sec_...`).

### Send a Webhook to the Relay
```bash
curl -X POST http://localhost:8080/hook/<relayId> \
  -H "Content-Type: application/json" \
  -H "X-Hook-Secret: <secret>" \
  -d '{"event":"order.created","orderId":"ord_123"}'
```
Returns `202 Accepted` with `{ "eventId": "...", "relayId": "...", "status": "PENDING", "receivedAt": "..." }`.

### Inspect Events & Attempts
```bash
curl -u admin:changeme_admin_password "http://localhost:8080/api/events?status=RETRY_SCHEDULED&page=0&size=20"
curl -u admin:changeme_admin_password http://localhost:8080/api/events/<eventId>
curl -u admin:changeme_admin_password http://localhost:8080/api/events/<eventId>/attempts
```

### Dead Letter Queue Replay & Deletion
```bash
curl -u admin:changeme_admin_password http://localhost:8080/api/dlq
curl -u admin:changeme_admin_password -X POST http://localhost:8080/api/dlq/<eventId>/replay
curl -u admin:changeme_admin_password -X DELETE http://localhost:8080/api/dlq/<eventId>
```

### Monitoring
```bash
curl http://localhost:8080/actuator/health
curl -u admin:changeme_admin_password http://localhost:8080/api/stats
curl -u admin:changeme_admin_password http://localhost:8080/actuator/metrics
```

---

## Failure Simulation Guide

1. **Transient Outage & Automatic Recovery**:
   - Create a relay with `maxAttempts: 4`, `initialRetryDelay: 2000`, `HOOKRELAY_ALLOW_PRIVATE_DESTINATIONS=true` (for local testing), pointing to `http://host.docker.internal:9000/hook`.
   - Start Hook Relay while port `9000` is stopped and send a webhook. The event transitions `PENDING` -> `PROCESSING` -> `RETRY_SCHEDULED` with increasing `nextAttemptAt`.
   - Start a listener on port `9000` (`python3 -m http.server 9000` or an HTTP sink returning `200`). The next scheduled retry delivers the event and moves it to `DELIVERED`.
2. **Dead Letter Queue & Manual Replay**:
   - Point a relay to a listener returning `400 Bad Request` (permanent failure) or exhaust `maxAttempts` with `500 Internal Server Error`.
   - Confirm the event appears in `GET /api/dlq` and the dashboard's Dead Letter Queue tab.
   - Fix the destination response to `200`, then trigger **Replay** (`POST /api/dlq/{eventId}/replay`) to enqueue a new event referencing `replayOfEventId`.
3. **Crash / Lease Recovery**:
   - While an event is `PROCESSING` (for instance against a slow destination exceeding `HOOKRELAY_LEASE_SECONDS`), stop the app (`docker compose stop hook-relay`) and restart it (`docker compose start hook-relay`). `RecoveryScheduler` reclaims expired leases and resumes delivery.

---

## Testing & Benchmark Execution

Run unit tests (no Docker required):
```bash
mvn test -Dtest="com.hookrelay.unit.*"
```

Run the full suite including Testcontainers PostgreSQL integration, concurrency, and security tests (requires Docker):
```bash
mvn test
```

Run the sustained-load performance benchmark (`PerformanceBenchmarkIntegrationTest`, requires Docker):
```bash
mvn test -Dtest=PerformanceBenchmarkIntegrationTest -Dgroups=benchmark
```

### Observed Benchmark Results
Run `PerformanceBenchmarkIntegrationTest` against your target Docker/PostgreSQL host and record the printed `BENCHMARK_RESULTS` metrics (`ingestRps`, `deliveryRps`, `p50IngestMs`, `p95IngestMs`, `peakQueueDepth`) directly from test output.
