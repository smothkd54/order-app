# Laboratory 10 — Docker, structured logging, metrics and graceful shutdown

## What was added

| File | Role |
|---|---|
| `build.gradle.kts` | Shadow plugin `8.3.11`; `shadowJar` writes `build/libs/app.jar` with `Main-Class: com.example.api.ApplicationKt`; Micrometer + Logstash encoder dependencies |
| `Dockerfile` | Multi-stage build: `gradle:8-jdk17` builds the fat JAR, `eclipse-temurin:17-jre` runs it |
| `docker-compose.yml` | `postgres:14.8` with a named volume + the `order-app` image on one network |
| `.dockerignore` | Keeps `build/`, `logs/`, `.git/`, IDE dirs and other lab artifacts out of the build context |
| `src/main/resources/logback.xml` | JSON encoder: `timestamp`, `level`, `logger`, `message`, `requestId`, `userId` on every line |
| `api/RequestLogging.kt` | Ktor plugin that assigns/echoes `X-Request-ID`, reads the JWT user, sets MDC and writes one access log per request |
| `api/Application.kt` | Wires `/health` to `SELECT 1`, owns the ordered shutdown hook (drain Ktor, then close HikariCP) |
| `api/Routes.kt` | Public `GET /health` and `GET /metrics`; `MicrometerMetrics` timer named `http.server.requests` |
| `shared/infrastructure/DatabaseFactory.kt` | `openFromEnvironment()` / `open(registerShutdownHook = ...)` so the server controls pool shutdown |
| `api/Lab10OperationsTest.kt` | 5 Ktor `testApplication` tests for health, metrics, request IDs and MDC correlation |
| `scripts/lab10-graceful-shutdown.ps1` | Reproducible SIGTERM + in-flight request test against the compose stack |
| `http/lab10-operations.http` | Optional HTTP-client requests for health, metrics, login and a correlated order read |

`gradlew run` and `installDist` still start Laboratory 1's `com.example.MainKt`. The API entry point
is written into the fat JAR only, by Shadow's `ManifestResourceTransformer`; the inherited manifest
from the `application` plugin alone would otherwise keep `com.example.MainKt`.

## Fat JAR

```powershell
.\gradlew.bat shadowJar
java -jar build\libs\app.jar
```

`build/libs/app.jar` is **31,551,481 bytes**. Its manifest is:

```
Manifest-Version: 1.0
Main-Class: com.example.api.ApplicationKt
```

It is self-contained: `io/ktor/**` (Netty engine, content negotiation, auth/JWT, status pages,
Micrometer plugin), `io/netty/**`, `io/micrometer/**` (Prometheus registry), `org/postgresql/**`,
Exposed, HikariCP, Logback, `net/logstash/**` and `com/example/**` are all inside the one archive.
Ktor's `META-INF/services` files are merged with `mergeServiceFiles()`.

## Dockerfile and Compose

```dockerfile
FROM gradle:8-jdk17 AS build
WORKDIR /app
COPY . .
RUN --mount=type=cache,target=/root/.gradle gradle shadowJar --no-daemon --console=plain

FROM eclipse-temurin:17-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/build/libs/app.jar app.jar
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=15s --retries=5 \
    CMD curl -fsS http://localhost:8080/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
```

The build stage (`gradle:8-jdk17`, Gradle 8.14.9, JDK 17) contains the JDK and Gradle; the runtime
stage (`eclipse-temurin:17-jre`) contains only the JRE, `curl` for the health check, and `app.jar`.
The finished image `order-app` is 490,273,434 bytes (~468 MiB). The build log is
`logs/lab10-docker-build.txt`.

`docker-compose.yml` runs two services:

| Service | Image / build | Configuration |
|---|---|---|
| `postgres` | `postgres:14.8` | database `corporate_dev`, user `gigaide`, password `${DB_PASSWORD:-orderapp}`; named volume `postgres-data:/var/lib/postgresql/data`; `./db/migration` mounted read-only at `/docker-entrypoint-initdb.d` so V1–V9 run once on an empty volume; health check `pg_isready -U gigaide -d corporate_dev`. No host port is published, so the native Windows PostgreSQL on 5434 is untouched. |
| `order-app` | `build: .`, image `order-app` | `depends_on: postgres (service_healthy)`; `DB_URL=jdbc:postgresql://postgres:5432/corporate_dev`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`, `JWT_ISSUER`, `JWT_AUDIENCE`; port `8080:8080`; `stop_grace_period: 30s`; inherits the image `HEALTHCHECK` on `/health`. |

The first start applied all nine scripts in name order:

```
running /docker-entrypoint-initdb.d/V1__create_customers.sql
...
running /docker-entrypoint-initdb.d/V9__create_audit_log.sql
```

Verification:

```powershell
docker build -t order-app .
docker compose up -d --no-build
docker compose ps
# NAME                    IMAGE           STATUS                   PORTS
# order-app-order-app-1   order-app       Up (healthy)             0.0.0.0:8080->8080/tcp
# order-app-postgres-1    postgres:14.8   Up (healthy)             5432/tcp
```

`docker compose down -v` removes the containers and resets the database volume; the next
`docker compose up -d` reruns the migration scripts.

## Structured JSON logs

`src/main/resources/logback.xml` uses `LoggingEventCompositeJsonEncoder` from
`logstash-logback-encoder:8.1`. Every event has the six required fields:

| Field | Source |
|---|---|
| `timestamp` | UTC, `yyyy-MM-dd'T'HH:mm:ss.SSSXXX` |
| `level` | Logback level (`INFO`, `WARN`, ...) |
| `logger` | Full logger name, e.g. `com.example.api.RequestLog` |
| `message` | Formatted log message |
| `requestId` | `X-Request-ID` from the call, or a generated UUID; falls back to `service` for non-request events |
| `userId` | JWT `userId` for authenticated calls, `anonymous` for public calls, falls back to `anonymous` outside a request |

`thread` and `stackTrace` are additional fields. `RequestLogging` accepts an incoming
`X-Request-ID` only if it matches `^[A-Za-z0-9._-]{1,64}$`, otherwise generates a UUID; it echoes the
chosen value in the response header. The values are placed in SLF4J's MDC only for the duration of
the log call and removed in `finally`, so pooled Netty threads cannot leak correlation data between
requests. `testApplication` keeps `logback-test.xml` (plain text plus HikariCP/Exposed DEBUG); the
JSON encoder is the production configuration.

Container evidence (`docker logs order-app-order-app-1`, saved as `logs/lab10-app-logs.jsonl`):

```json
{"timestamp":"2026-12-22T14:19:49.623Z","level":"INFO","logger":"io.ktor.server.Application","message":"Responding at http://0.0.0.0:8080","requestId":"service","userId":"anonymous","thread":"DefaultDispatcher-worker-1"}
{"timestamp":"2026-12-22T14:26:51.588Z","level":"INFO","logger":"com.example.api.RequestLog","message":"POST /api/v1/auth/login -\u003e 200 in 220 ms","requestId":"37f33731-819c-47e1-8173-5b913e8c5e63","userId":"anonymous","thread":"eventLoopGroupProxy-3-5"}
{"timestamp":"2026-12-22T14:26:51.990Z","level":"INFO","logger":"com.example.api.RequestLog","message":"GET /api/v1/orders -\u003e 200 in 54 ms","requestId":"lab10-container-demo-001","userId":"a0000000-0000-4000-8000-000000000001","thread":"eventLoopGroupProxy-3-1"}
```

`\u003e` is Jackson's valid JSON escape for `>`. All 14 captured lines parsed with
`ConvertFrom-Json`, 0 were invalid, and every line contained all six required fields with non-empty
values. The request with `X-Request-ID: lab10-container-demo-001` came back with the same header and
logged the seeded admin's UUID as `userId`; the anonymous health, login and metrics calls logged
`userId: "anonymous"` and either the supplied or a generated request ID.

## Health and metrics

- `GET /health` runs `HealthCheck { transaction(database) { exec("SELECT 1") } }`. It returns
  `200` with compact `{"status":"UP"}`. If the probe throws, it logs a warning and returns `503`
  `{"status":"DOWN"}` (covered by a unit test; the live database returned UP).
- `GET /metrics` scrapes a process-wide `PrometheusMeterRegistry` with
  `text/plain; version=0.0.4; charset=utf-8`. `MicrometerMetrics` is configured with
  `metricName = "http.server.requests"`, so Prometheus exports the required
  `http_server_requests_seconds_count` timer plus JVM binders.

Evidence: `logs/lab10-health.txt` and `logs/lab10-metrics.txt` (161 lines in the scrape).

```
HTTP/1.1 200 OK
Content-Type: application/json

{"status":"UP"}
```

```
http_server_requests_seconds_count{address="f50615daf89d:8080",method="GET",route="/api/v1/orders",status="200",throwable="n/a"} 1
http_server_requests_seconds_count{address="f50615daf89d:8080",method="GET",route="/health",status="200",throwable="n/a"} 1
http_server_requests_seconds_count{address="f50615daf89d:8080",method="POST",route="/api/v1/auth/login",status="200",throwable="n/a"} 1
```

## Graceful shutdown test

Implementation in `api/Application.kt`:

1. `System.setProperty("io.ktor.server.engine.ShutdownHook", "false")` before the server starts,
   disabling Ktor's own hook; HikariCP's individual hook is also disabled with
   `DatabaseFactory.openFromEnvironment(registerShutdownHook = false)`.
2. One JVM shutdown hook logs `Shutdown signal received; draining in-flight requests ...`, then
   calls `server.stop(2000, 20000)` (2 s grace period, 20 s hard timeout).
3. Only after Ktor has drained and stopped does the hook call `handle.dataSource.close()`, then logs
   `Shutdown complete; HTTP server stopped and connection pool closed`.
4. Compose sets `stop_grace_period: 30s`, longer than the 20 s drain deadline, so Docker never
   sends SIGKILL before the JVM finishes.

`scripts/lab10-graceful-shutdown.ps1` reproduces the test against the running compose stack. It
holds `ACCESS EXCLUSIVE` on `orders` in a `pg_sleep(8)` transaction, sends
`GET /api/v1/orders` with an admin JWT, waits until `pg_locks` shows that SELECT waiting on the
lock, then sends SIGTERM to the `order-app` container. Running it (`logs/lab10-graceful-shutdown.txt`):

| When (ms from lock start) | Event |
|---:|---|
| 0 | `BEGIN; LOCK TABLE orders IN ACCESS EXCLUSIVE MODE; SELECT pg_sleep(8); COMMIT;` starts |
| 617 | `GET /api/v1/orders` starts with `X-Request-ID: lab10-graceful-drain-20261222-152901` |
| 1113 | PostgreSQL confirms the SELECT is waiting on the lock (request is genuinely in flight) |
| 1114 | **SIGTERM sent** to `order-app` |
| 8607 | curl receives **HTTP 200** (request time 7.92 s) with `X-Request-ID: lab10-graceful-drain-20261222-152901` |
| 11535 | container is `exited`; `ExitCode=143`, `OOMKilled=false`, `Error=''` |

Structured log order during that shutdown:

```
14:29:02.264Z Shutdown signal received; draining in-flight requests (grace=2000 ms, timeout=20000 ms)
14:29:09.552Z GET /api/v1/orders -> 200 in 7898 ms   [requestId=lab10-graceful-drain-20261222-152901, userId=a0000000-0000-4000-8000-000000000001]
14:29:11.697Z corporate-pool - Shutdown initiated...
14:29:11.701Z corporate-pool - Shutdown completed.
14:29:11.701Z Shutdown complete; HTTP server stopped and connection pool closed
```

The request logged its 200 response before HikariCP closed, and the JVM exited with 143
(128 + SIGTERM) rather than 137 (SIGKILL). Note the roughly 2 s quiet period between the response
and pool shutdown: Ktor's `shutdownGracePeriod` is 2 s, still far below the 20 s timeout.

Evidence files: `logs/lab10-graceful-shutdown.txt` (timeline and checks),
`logs/lab10-graceful-app.jsonl` (full container JSON logs), `logs/lab10-graceful-lock.txt` (SQL
output `COMMIT`) and `docs/lab10-graceful-shutdown.png` (screenshot of the result).

To repeat after the container has stopped:

```powershell
docker compose up -d --no-build order-app   # start it again and wait for healthy
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\lab10-graceful-shutdown.ps1
```

## Tests

`api/Lab10OperationsTest.kt` adds 5 `testApplication` tests:

| Test | Assertion |
|---|---|
| `health returns 200 UP after running the database probe` | exact body `{"status":"UP"}`, `application/json`, probe counted once |
| `health returns 503 DOWN when the database probe fails` | throws from `HealthCheck`, exact body `{"status":"DOWN"}` |
| `metrics expose http_server_requests_seconds_count with method route and status tags` | scrape is `text/plain`, contains `http_server_requests_seconds_count` with `method="GET"`, `route="/health"`, `status="200"` |
| `request logs carry requestId and the authenticated userId` | captured Logback events carry the supplied `X-Request-ID` and admin UUID in MDC; anonymous health call has `anonymous` |
| `missing or invalid X-Request-ID is replaced with a generated id` | generated and invalid headers both become distinct UUIDs |

```powershell
.\gradlew.bat cleanTest test
```

Result: **58 tests, 0 failures, 0 errors, 0 skipped** (53 from Labs 1–9 + 5 Lab 10). Console capture:
`logs/lab10-tests.txt`; per-class table: `logs/lab10-summary.txt`; HTML report:
`build/reports/tests/test/index.html`.

`http/lab10-operations.http` can be run against the same compose stack with the JetBrains HTTP
client container:

```powershell
docker run --rm --add-host=host.docker.internal:host-gateway `
  -v "${PWD}:/workdir" -w /workdir `
  jetbrains/intellij-http-client -D --no-progress http/lab10-operations.http
```

The recorded run (`logs/lab10-http-client.txt`) completed all five requests with 0 failed tests:
`/health` 200 UP with `X-Request-ID`, `/metrics` containing `http_server_requests_seconds_count`,
admin login, correlated `/api/v1/orders` (echoed `lab10-http-client-demo`), and a generated request ID.

## Commands

```powershell
.\gradlew.bat shadowJar                         # build/libs/app.jar (fat JAR, API main class)
java -jar build\libs\app.jar                    # run API locally (needs DB_URL/DB_PASSWORD or defaults)
docker build -t order-app .                     # multi-stage image
docker compose up -d --build                    # start postgres + order-app
docker compose ps                               # both healthy, port 8080 published
curl.exe -sS http://localhost:8080/health       # {"status":"UP"}
curl.exe -sS http://localhost:8080/metrics      # Prometheus text, includes http_server_requests_seconds_count
docker logs order-app-order-app-1               # JSON log lines
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\lab10-graceful-shutdown.ps1
docker compose down                             # stop; add -v to delete the database volume
```
