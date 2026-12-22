# Laboratory 9 — unit, integration and API tests for the order module

## What was added

| File | Role |
|---|---|
| `src/test/kotlin/com/example/support/InMemoryOrderRepository.kt` | Map-backed fake of `OrderRepository` used by the unit tests |
| `src/test/kotlin/com/example/orders/OrderDomainUnitTest.kt` | 6 unit tests: no database, no Docker |
| `src/test/kotlin/com/example/support/DatabaseTest.kt` | Base class that starts `postgres:14.8` with Testcontainers and runs Flyway |
| `src/test/kotlin/com/example/orders/ExposedOrderRepositoryContainerTest.kt` | 6 integration tests against the containerised PostgreSQL |
| `src/test/kotlin/com/example/api/OrderApiTest.kt` | 3 Ktor `testApplication` tests (happy path, validation failure, missing token) |

`build.gradle.kts` adds `ktor-server-test-host:3.4.4`, `testcontainers` / `testcontainers-postgresql` /
`testcontainers-junit-jupiter:1.21.4`, and Flyway 10.22.0 in the test runtime so the base class can
apply `db/migration` to the container. JUnit 5 was already configured with `useJUnitPlatform()`.

Testcontainers **1.21.4** is the version that works with the local Docker Engine (29.9.3, API 1.56).
The older 1.20.4 failed the Docker handshake with a 400 from `/info`; 1.21.4 needs no system
property or `DOCKER_API_VERSION` override.

## Unit tests — `OrderDomainUnitTest`

The fake replaces `ExposedOrderRepository`; the real `OrderService` and `Order` aggregate run
unchanged. Each test completes in milliseconds and needs neither PostgreSQL nor Docker.

| Test | Assertion |
|---|---|
| `placeOrder creates a PENDING order with the catalogue price` | status `PENDING`, total `25.00`, stored in the fake |
| `confirmOrder moves PENDING to CONFIRMED` | returned and stored status both `CONFIRMED` |
| `cancelOrder rejects a SHIPPED order` | `assertFailsWith<InvalidOrderStateException>`, stored status unchanged |
| `placeOrder rejects an empty item list` | `assertFailsWith<IllegalArgumentException>` |
| `placeOrder rejects an unknown customer` | `assertFailsWith<CustomerNotFoundException>` |
| `changeStatus rejects PENDING and SHIPPED targets` | both targets raise `InvalidOrderStateException` |

## Integration tests — `ExposedOrderRepositoryContainerTest`

`DatabaseTest` starts `PostgreSQLContainer<Nothing>("postgres:14.8")` once, opens a HikariCP pool
through `DatabaseFactory.open`, applies all nine Flyway migrations (V5 needs
`flyway.postgresql.transactional.lock=false`, same as the application), and truncates
`audit_log, order_items, orders, products, customers` before each test. The container is discarded
with the JVM; the native `corporate_test` database is untouched.

| Test | Assertion |
|---|---|
| `create inserts the order and its items together` | one `orders` row, two `order_items` rows, version 0 |
| `findWithItems returns the order with items populated` | both products present, total `30.00` |
| `a failed insert rolls back the order and all of its items` | unknown customer raises `ExposedSQLException`; 0 orders and 0 items remain |
| `a stale aggregate cannot overwrite a newer version` | second `save` raises `OptimisticLockException`; winner's status/version survive |
| `updateStatus is atomic and bumps the version` | status changes, version becomes 1, unknown id returns `false` |
| `findPendingOlderThan only returns old PENDING orders` | only the 10-day-old PENDING order is returned |

## API tests — `OrderApiTest`

`testApplication` runs the real `module(...)` in-process: real routes, real JWT verification and
real JSON serialization. Only persistence is the in-memory fake.

| Test | Expected |
|---|---|
| `POST orders with a valid JWT returns 201 and the created order` | `201`, body `status=PENDING`, `customerId` echoed, `total="25.00"` (JSON string), one item |
| `POST orders with an empty item list returns 400` | `400`, `error="validation failed"`, detail `items must not be empty` |
| `POST orders without a token returns 401` | `401` |

## Test execution report

`.\gradlew.bat cleanTest test` against the real `corporate_test` database and the Testcontainers
box — **53 tests, 0 failures, 0 errors, 0 skipped**:

| Suite | Tests | Failures |
|---|---:|---:|
| `CreateOrderValidationTest` | 3 | 0 |
| `OrderApiTest` (Lab 9) | 3 | 0 |
| `OrderResponseSerializationTest` | 1 | 0 |
| `ModuleBoundariesTest` | 2 | 0 |
| `AuditTrailIntegrationTest` | 3 | 0 |
| `ExposedOrderRepositoryContainerTest` (Lab 9) | 6 | 0 |
| `OptimisticLockingTest` | 3 | 0 |
| `OrderDomainUnitTest` (Lab 9) | 6 | 0 |
| `OrderRepositoryIntegrationTest` | 7 | 0 |
| `OrderServiceTest` | 11 | 0 |
| `AuthServiceTest` | 7 | 0 |
| `ConnectionPoolLoadTest` | 1 | 0 |
| **Total** | **53** | **0** |

Gradle's HTML report is generated at `build/reports/tests/test/index.html`; the captured console
output is `logs/lab9-tests.txt`, the per-class summary is `logs/lab9-summary.txt`, and the XML
summaries are in `build/test-results/test/`.

## Notes

- The Lab 8 tests and the earlier corporate_test integration tests were left unchanged; the new
  container tests are additive. `OrderServiceTest` now shares `InMemoryOrderRepository` with
  `OrderDomainUnitTest` instead of keeping a private copy.
- Docker must be running for `ExposedOrderRepositoryContainerTest`; the other 47 tests still run if
  it is not, using `--tests` filters.
- `lab3/schema.sql` still resets `corporate_test` for the native integration tests; the container
  uses `db/migration` V1–V9, so it also verifies the migrations that the application ships.
