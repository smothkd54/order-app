# Order Management — Laboratories 1–10

Kotlin + Exposed + PostgreSQL baseline for the *Corporate Application Development with Kotlin and SQL* course.
This project is the starting point for all ten laboratory works.

## What Lab 1 establishes

| Piece | Value |
|---|---|
| IDE | GIGA IDE 2026.1 (`C:\Program Files\GIGA IDE\GIGA IDE 2026.1`), Kotlin/Database/Gradle plugins bundled |
| Kotlin | 2.3.20 (resolved by Gradle, no local compiler needed) |
| Gradle | 8.9 via wrapper (`gradlew`), local install at `C:\Gradle\gradle-8.9` |
| JDK | 21 for the build, bytecode target 17 (matches the Lab 10 image) |
| PostgreSQL | **14.25**, native Windows installer (EDB), not a container |
| Service | `postgresql-x64-14`, `StartType = Automatic` |
| Host port | **5434** — see *Port deviation* below |
| Database | `corporate_dev`, owner `gigaide` |
| Test database | `corporate_test`, owner `gigaide` (Labs 5–6; created once as `postgres`) |
| Client | `psql` 14.25 from `C:\Program Files\PostgreSQL\14\bin` (on PATH) |
| Pool | HikariCP 6.2.1, `maximumPoolSize = 10`, `isAutoCommit = false` |

## PostgreSQL installation (Lab 1, step 2)

Installed with the official EDB installer, `postgresql-14.25-2-windows-x64.exe`:

- install directory `C:\Program Files\PostgreSQL\14`
- data directory `C:\Program Files\PostgreSQL\14\data`
- components `server,commandlinetools` (no pgAdmin, no Stack Builder)
- port **5434**, service `postgresql-x64-14`

14.25 is the newest 14.x. PostgreSQL 14 reached end of life in November 2026; the syllabus pins 14.8,
so this stays on 14.x as a lab constraint, not a production recommendation.

### Port deviation

The syllabus uses 5432. On this machine:

| Port | Owner |
|---|---|
| 5432 | `tourist_project-db-1` (another project, left untouched) |
| 5433 | `vision_serve-postgres-1` (compose file claims it) |
| **5434** | **this project** |

Every connection string, the GigaIDE data source and the Lab 7 Flyway URL use 5434.
Lab 10's compose file must **not** publish Postgres on 5434 — the app reaches it at `postgres:5432`
inside the compose network.

### Credentials

Nothing is stored in the repository.

| Use | Mechanism |
|---|---|
| Application | `DB_PASSWORD` user environment variable (`setx`), read by `DatabaseFactory` |
| App URL / user | defaults `localhost:5434` / `gigaide`, overridable with `DB_URL` / `DB_USER` |
| Admin `psql` | `%APPDATA%\postgresql\pgpass.conf` (two lines: `gigaide` and `postgres`) |

The app has **no password default** — if `DB_PASSWORD` is missing it exits with a checklist instead of
guessing. `setx` only affects processes started afterwards, so restart terminals and GigaIDE after changing it.

Provisioning was:

```sql
CREATE ROLE gigaide LOGIN PASSWORD '<password>';
CREATE DATABASE corporate_dev OWNER gigaide;
CREATE DATABASE corporate_test OWNER gigaide;   -- Lab 5 integration tests
```

All `psql` checks run with `-w` so a missing pgpass entry fails immediately instead of prompting and
hanging a captured log:

```powershell
psql -w -h localhost -p 5434 -U gigaide -d corporate_dev -c "SELECT version();"
```

Proof captured in `logs\lab1-psql.txt` (client version, service state, `version()`, `\conninfo`, `\du`, `\l`).

## One-click run (no technical steps)

Double-click **`Lab 1 - See Result`** / **`Lab 2 - See Result`** on the Desktop (or `RUN-LAB1.cmd` /
`RUN-LAB2.cmd` in this folder). The launcher:

1. finds `pg_isready` even if PATH is stale (checks `C:\Program Files\PostgreSQL\14\bin`);
2. checks `pg_isready` on `localhost:5434`;
3. if the service is stopped, prints the one-line Administrator command and stops — it never elevates;
4. reads `DB_PASSWORD` from the environment, or from the user environment registry if Explorer cached an
   old block;
5. runs the requested Gradle task and leaves the output on screen.

`scripts\run-lab.cmd` holds the shared logic; later labs add a two-line wrapper (`RUN-LAB2.cmd`, ...).

## Laboratory 2 — domain model, DSL and DAO

### What it demonstrates

| Step | Code |
|---|---|
| Domain model + `init` validation | `customers/domain/Customer.kt`, `orders/domain/{Product,OrderItem,Order}.kt` |
| `OrderStatus` | `orders/domain/OrderStatus.kt` — an **enum**, see the note below |
| Exposed tables | `customers/infrastructure/Customers.kt`, `orders/infrastructure/{Products,Orders,OrderItems}.kt` |
| DSL CRUD (+ joins) | `lab2/dsl/Lab2CustomerDsl.kt`, `Lab2ProductDsl.kt`, `Lab2OrderDsl.kt` |
| DAO entity | `customers/infrastructure/CustomerEntity.kt` (`CustomerEntity : UUIDEntity`) |
| Test script | `lab2/Lab2Script.kt`, run with `.\gradlew.bat lab2` |

The script is labelled `[0/8]` … `[8/8]` and covers schema creation, `init` validation, insert, select,
update, delete, `orders innerJoin customers`, the DAO lifecycle, and a deliberate duplicate-email
failure that proves the whole transaction rolls back.

### Run it

```powershell
.\gradlew.bat lab2            # or double-click RUN-LAB2.cmd
```

Each run uses a `UUID` suffix in names and emails, so repeat runs never collide with earlier rows.
`logs\lab2-run.txt` keeps the full console output, including every statement printed by the `Exposed`
DEBUG logger.

### The two `customers` mappings

The syllabus uses the DSL `Table` for `Customers` and the DAO `UUIDTable` for the entity. Those are two
Kotlin objects over **one physical table**:

- `Customers : Table("customers")` owns the DDL. It is the only object passed to
  `SchemaUtils.create(Customers, Products, Orders, OrderItems)`.
- `CustomersDao : UUIDTable("customers")` exists only so `UUIDEntity` can inherit from an `IdTable`.
  It redeclares `name` and `email` because `UUIDTable` cannot inherit columns from `Customers`; it must
  **never** be passed to `SchemaUtils.create`, or Exposed would try to create the table twice.

Exposed 1.0's `references` signature is
`<T, S : T, C : Column<S>> C.references(C, Column<T>)`. Because the DSL uses `javaUUID` for every UUID
column, `customer_id` and `customers.id` are both `Column<java.util.UUID>`, so the reference compiles.
Using `UUIDTable` for the DSL side would make `customers.id` an `EntityID<UUID>` column and break that call.

### DSL vs DAO

The DSL is a typed query builder: it is concise for joins, projections, aggregates and bulk updates, and
it makes the generated SQL obvious while learning. The DAO wraps a row in an entity with property
delegates; `new`, `findById`, mutation and `delete()` need no explicit SQL, which is convenient for simple
CRUD but hides when statements are flushed and is awkward for reporting queries. This project keeps both:
DSL repositories for the interesting queries, one DAO entity to show the alternative. The trade-off is
recorded here rather than turning the whole model into entities.

### `OrderStatus` is an enum

The syllabus says "sealed class", but `enumerationByName("status", 20, OrderStatus::class)` needs a real
enum so it can map constants by name to a `VARCHAR(20)`. A sealed class cannot be used there; the enum is
the compatible choice.

### Schema note

`order_items` has its own UUID primary key instead of a composite `(order_id, product_id)` key, so the
same product can appear on two lines of one order. The script places three items across two products to
show that. Lab 3 keeps the same column shape.

`orders.status` also carries `orders_status_check`, a four-value `CHECK` the lab text does not name;
the header of `lab3/schema.sql` explains why it is there and what Lab 7's V3 migration must reproduce.

## Laboratory 3 — analytical SQL

`lab3/schema.sql`, `seed.sql`, `queries.sql` and `explain.sql` hold the analytical
schema and five reporting queries (top customers, revenue by month, product
ranking, category roll-up, recent pending orders). The schema is a superset of
the Lab 2 tables — `categories`, `product_categories`, indexes — and keeps the
`orders_status_check` constraint described above. Proof: `logs/lab3-queries.txt`
and `logs/lab3-explain.txt`.

## Laboratory 4 — modular monolith

| Piece | Code |
|---|---|
| Module packages | `customers`, `orders`, `shared`, `api` |
| Customer use cases | `customers/application/CustomerService.kt` |
| Order use cases + invariants | `orders/application/OrderService.kt`, `orders/domain/Order.kt` |
| Ports | `CustomerLookup`, `ProductPrices` in `orders/application/Ports.kt` |
| Event contract + bus | `shared/events/{DomainEvent,OrderPlaced,InProcessEventBus}.kt` |
| Subscriber | `customers/infrastructure/CustomerSubscriber.kt` |
| REST endpoints | `POST /api/v1/customers`, `POST /api/v1/orders` in `api/Routes.kt` |
| Composition root | `api/Application.kt` |
| Boundary tests | `src/test/kotlin/com/example/architecture/ModuleBoundariesTest.kt` |

```powershell
.\gradlew.bat test           # ArchUnit boundaries + service invariants
.\gradlew.bat installDist
java -cp "build/install/order-app/lib/*" com.example.api.ApplicationKt
```

The server listens on 8080 and uses the same `DB_PASSWORD`. Register a customer,
then place an order; `CustomerSubscriber` logs `OrderPlaced` after the inserts
commit. `logs/lab4-api.txt` captures a full run (201 / 201 / 400 / 400 / 404 /
400). The one-page boundary document is `docs/lab4-boundaries.md`.

`internal` is not used for the boundaries: the modules are packages inside one
compilation unit, where `internal` is module-wide. ArchUnit is the lab's stated
alternative and fails the build on a forbidden import.

## Laboratory 5 — data access, optimistic locking, pool behaviour

| Piece | Code |
|---|---|
| HikariCP + Exposed factory | `shared/infrastructure/DatabaseFactory.kt` (`open()` is the test hook) |
| Repository port | `orders/application/OrderRepository.kt` |
| Exposed implementation | `orders/infrastructure/ExposedOrderRepository.kt` |
| `version` column | `orders/infrastructure/Orders.kt`, `orders/domain/Order.kt`, `lab3/schema.sql` |
| Conflict exception | `OptimisticLockException` in `orders/application/OrderExceptions.kt` |
| Integration tests | `src/test/kotlin/com/example/orders/{OrderRepositoryIntegrationTest,OptimisticLockingTest}.kt` |
| Test database helper | `src/test/kotlin/com/example/support/TestDatabase.kt` |
| Pool load test | `src/test/kotlin/com/example/shared/ConnectionPoolLoadTest.kt` |

The pool is the Lab 1 configuration: HikariCP 6.2.1, `maximumPoolSize = 10`,
`isAutoCommit = false`, `connectionTimeout = 5_000`. `DatabaseFactory.open(url, user, password)`
builds the same pool against an explicit target and returns both the Exposed `Database` and the
`HikariDataSource`, so the tests can read Hikari's MXBean.

### Repository methods

| Method | Behaviour |
|---|---|
| `create(order)` | inserts `orders` + `order_items` in one transaction; returns version 0 |
| `findWithItems(orderId)` | one `orders leftJoin order_items` query, so an empty order still returns |
| `findById`, `findPendingOrders` | Lab 4 queries, unchanged |
| `findPendingOlderThan(days)` | `status = 'PENDING' AND created_at < cutoff`, matching `idx_orders_pending_created_at` |
| `updateStatus(orderId, status)` | one atomic `UPDATE`; status and version bump together, so `false` means only that the id does not exist |
| `save(order)` | insert when new, otherwise `UPDATE ... WHERE id = ? AND version = ?` |

Every method owns its `transaction { }`. `OrderService.placeOrder` now calls `create`; `confirmOrder`
and `cancelOrder` load an aggregate and call `save`, so they inherit the optimistic guard.

`orders.version` is `INTEGER NOT NULL DEFAULT 0`. The canonical schema in `lab3/schema.sql` includes
it, and Lab 7's `V3__create_orders_and_items.sql` must reproduce the column. An existing database can
take it without a reset:

```sql
ALTER TABLE orders ADD COLUMN IF NOT EXISTS version INTEGER NOT NULL DEFAULT 0;
```

### Integration tests

`TestDatabase` points at `corporate_test` by default (`TEST_DB_URL` overrides it), refuses any database
whose name does not end in `_test`, applies `lab3/schema.sql` once, then truncates and inserts one
customer and two products before each test. `gradlew test` now therefore needs `corporate_test` and
`DB_PASSWORD`:

```powershell
psql -w -h localhost -p 5434 -U postgres -d postgres -c "CREATE DATABASE corporate_test OWNER gigaide;"
.\gradlew.bat test
```

The suite covers create + join, rollback when an item references a missing product (the foreign key
fails), `updateStatus`, `findPendingOlderThan`, a stale snapshot, a stale snapshot after
`updateStatus`, and a two-thread race where exactly one writer wins. Full output is
`logs/lab5-tests.txt`. Lab 6's `PUT /api/v1/orders/{id}/status` goes through
`confirmOrder`/`cancelOrder`, so two concurrent PUTs produce one 200 and one 409.

| Test class | Tests |
|---|---:|
| `ModuleBoundariesTest` | 2 |
| `OrderServiceTest` | 11 |
| `OrderDomainUnitTest` (Lab 9) | 6 |
| `OrderRepositoryIntegrationTest` | 7 |
| `ExposedOrderRepositoryContainerTest` (Lab 9) | 6 |
| `OptimisticLockingTest` | 3 |
| `CreateOrderValidationTest` | 3 |
| `OrderResponseSerializationTest` | 1 |
| `OrderApiTest` (Lab 9) | 3 |
| `ConnectionPoolLoadTest` | 1 |
| `AuthServiceTest` (Lab 8) | 7 |
| `AuditTrailIntegrationTest` (Lab 8) | 3 |
| **Total** | **53** |

`CreateOrderValidationTest` covers the Lab 6 request rules and `OrderResponseSerializationTest`
pins `total` to a JSON string. Lab 9 adds the three rows marked above: unit tests on a fake
repository, integration tests against a Testcontainers PostgreSQL, and Ktor `testApplication`
tests. `logs/lab5-tests.txt` is the Lab 5 capture and therefore shows the earlier 19.

### Pool behaviour

`src/test/resources/logback-test.xml` keeps `com.zaxxer.hikari` at DEBUG; the main
`logback.xml` stays at INFO so `gradlew run` and `gradlew lab2` remain quiet (Lab 10 turns it into
one JSON object per line). `ConnectionPoolLoadTest` runs 100 concurrent
transactions, each holding a connection for 200 ms, through the 10-connection pool. The captured run
reported:

```
lab5 pool: 100 queries in 2863ms, maxActive=10, maxWaiting=62, totalConnections=10
```

`logs/lab5-pool.txt` is the filtered HikariCP excerpt: pool growth from 1 to 10 connections and the
housekeeper's `total/10, active, waiting` lines while callers queue.

## Laboratory 6 — REST order API

| Piece | Code |
|---|---|
| Routes | `api/Routes.kt` — `GET /api/v1/orders`, `GET /api/v1/orders/{id}`, `POST /api/v1/orders`, `PUT /api/v1/orders/{id}/status` |
| DTOs | `api/Dtos.kt` — `OrderResponse`, `ErrorResponse`, `BigDecimalStringSerializer` |
| Validation | `api/Validation.kt` — canonical 8-4-4-4-12 UUID check and the create-order rules |
| Use cases | `OrderService.getOrder`, `listOrders`, `changeStatus` |
| Queries | `ExposedOrderRepository.findByStatus`, optimistic `save` |
| HTTP deliverable | `http/lab6-orders.http` — 14 order cases with `client.test` assertions (plus login/setup) |
| Reflection | `docs/lab6-reflection.md` — Ktor versus Spring Boot |

Routes stay thin: they validate the HTTP shape, then call a use case. They never touch the
repository or a table, and they never write a status directly — `changeStatus` loads the aggregate
and calls `confirm()`/`cancel()`, so the domain decides which transitions are legal.

### Contract

| Case | Result |
|---|---|
| `GET /orders` | `200`, every order, `created_at DESC` then `id ASC`; there is no pagination |
| `GET /orders?status=PENDING` | `200`, filtered; the value must exactly match one of `PENDING`, `CONFIRMED`, `SHIPPED`, `CANCELLED` |
| `GET /orders?status=pending` or `?status=` | `400`; the filter is case-sensitive and an empty value is not "all" |
| `GET /orders/{id}` | `200`; `400` if the id is not a canonical UUID; `404` if it does not exist |
| `POST /orders` | `201`; `400` lists every validation problem at once; `404` for an unknown customer or product |
| `PUT /orders/{id}/status` | `200` with the updated order |
| `PUT` target `PENDING` or `SHIPPED` | `409`; those are not transitions the aggregate exposes |
| `PUT` target `CONFIRMED` | only from `PENDING` and only when the order has items |
| `PUT` target `CANCELLED` | from `PENDING` or `CONFIRMED`; `SHIPPED` and `CANCELLED` are terminal |
| Stale version (two concurrent PUTs) | one `200`, one `409` with `was modified concurrently (expected version N)` |
| Unexpected failure | `500 {"error":"internal error"}`; the stack trace stays in the server log |

There is no `DELETE`: cancelling is a status transition, not a row removal. `PUT` (rather than
`PATCH`) is the verb the lab prescribes. `total` and `unitPrice` are JSON **strings**
(`"129.00"`) so the decimal scale survives; a JSON number would invite a double on the client.
Error bodies are `{"error": "...", "details": [...]}`; `details` is populated only for the
multi-error create validation.

### Running the API

`gradlew run` still runs Lab 1's `MainKt`. The server entry point is `ApplicationKt`, and Lab 6
should point at `corporate_test` so the `HTTP` file can create rows without disturbing the Lab 3
dataset:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5434/corporate_test"
.\gradlew.bat installDist
java -cp "build/install/order-app/lib/*" com.example.api.ApplicationKt
```

GigaIDE 2026.1 does not bundle JetBrains' HTTP Client plugin, and the Marketplace build targets
platform `252.*` while GigaIDE is `261.*`, so the `.http` file has no Run icon there. The official
CLI drives the same file, including its assertions:

```powershell
docker run --rm -v "${PWD}:/workdir" -w /workdir `
  jetbrains/intellij-http-client -D http/lab6-orders.http
```

Captured result: **16 requests (14 lab cases + login + setup), 0 failed tests**. After Lab 8 the
file starts with a login and sends the admin token on every order request; the order contract is
unchanged. The two paths the file
does not exercise were checked live: holding `SELECT ... FOR UPDATE` in a second session and
firing two PUTs yielded one `200` and one `409 (expected version 0)`, and renaming `orders`
temporarily turned `GET /api/v1/orders` into `500 {"error":"internal error"}` with the full trace
in the log. Both checks are repeatable without code changes.

## Laboratory 7 — versioned migrations with Flyway

`db/migration` holds seven versioned SQL files. V1–V4 are the baseline that reproduces the Lab 3
schema, V5 evolves it, and V6/V7 demonstrate a rollback expressed as forward migrations:

| Version | File | Change |
|---|---|---|
| V1 | `V1__create_customers.sql` | `customers` + unique email |
| V2 | `V2__create_products.sql` | `products` with JSONB `attributes` |
| V3 | `V3__create_orders_and_items.sql` | `orders` (status check, `version`) and `order_items` (quantity check, FKs) |
| V4 | `V4__add_indexes.sql` | the four reporting indexes, including the partial pending index |
| V5 | `V5__add_loyalty_points.sql` | `customers.loyalty_points` (default 0) + `idx_customers_loyalty` |
| V6 | `V6__add_temporary_column.sql` | throwaway `temp_column` |
| V7 | `V7__remove_temporary_column.sql` | drops `temp_column` |

The plugin and connection settings live in `build.gradle.kts`; the database module is on the
buildscript classpath because Flyway 10 loads database types from that classloader. `flyway.conf`
sets `flyway.postgresql.transactional.lock=false`: V5 runs `CREATE INDEX CONCURRENTLY` with
`executeInTransaction=false`, and Flyway's default transactional advisory lock would otherwise
leave a transaction open and make the concurrent build wait for itself forever.

```powershell
.\gradlew.bat flywayMigrate        # corporate_dev, port 5434
.\gradlew.bat flywayInfo
.\gradlew.bat flywayMigrate -PflywayUrl=jdbc:postgresql://localhost:5434/corporate_fresh
```

The default URL is `corporate_dev` on **5434** (this machine's port, not the syllabus's 5432).
`-PflywayUrl` / `-PflywayUser` override it, as do `FLYWAY_*` and `DB_*` environment variables;
`DB_PASSWORD` supplies the password.

Verification:

- `corporate_fresh` (created empty): `flyway_schema_history` has seven rows, versions 1–7,
  `success = t`; `customers` ends with `loyalty_points` and no `temp_column`.
- `corporate_dev`: migrated from empty the same way after a `TEMPLATE` backup. The Lab 3 data was
  restored from a data-only `pg_dump` afterwards, so it still holds 5 customers / 10 products /
  20 orders / 40 items, the top-customer revenue figures match `logs/lab3-queries.txt`, every
  customer has `loyalty_points = 0`, and `flyway_schema_history` has all seven versions.

`lab3/schema.sql` stays in the repository because `TestDatabase` still uses it to reset
`corporate_test`; it now mirrors V5 by including `loyalty_points`. `docs/lab7-migrations.md`
compares `CREATE INDEX CONCURRENTLY` with a naive `ALTER TABLE` and explains the forward-rollback
choice.

## Laboratory 8 — JWT authentication, RBAC and audit logging

Two more migrations extend the history:

| Version | File | Change |
|---|---|---|
| V8 | `V8__create_users.sql` | `users` (unique username, role check `ADMIN`/`CLERK`) and two BCrypt-seeded accounts |
| V9 | `V9__create_audit_log.sql` | `audit_log` (user, action, order, timestamp) + `idx_audit_log_order_id` |

Seeded accounts are `admin` / `admin123` (ADMIN) and `clerk` / `clerk123` (CLERK). Only the
BCrypt hashes are stored. `audit_log` has no foreign keys on purpose: an audit entry must survive
the deletion of its user or order.

| Piece | Code |
|---|---|
| Login + token | `security/AuthService.kt`, `security/JwtService.kt`, `POST /api/v1/auth/login` |
| Password hashing | `security/PasswordHasher.kt` — `at.favre.lib:bcrypt` cost 10 |
| Accounts | `security/Users.kt`, `security/ExposedUserRepository.kt`, V8 seed |
| Authentication | Ktor `Authentication` + `jwt("auth-jwt")` in `api/Routes.kt` |
| Current user | `security/UserPrincipal.kt` — `userId`, `username`, `role` |
| Authorization | `Role.canCancelOrders`, checked in the status route |
| Audit | `orders/application/AuditTrail.kt`, `ExposedAuditTrail`, `orders/infrastructure/AuditLog.kt` |
| HTTP deliverable | `http/lab8-security.http` — 14 requests with `client.test` assertions |
| Report | `docs/lab8-security.md` |

Every `/api/v1/orders` route is inside `authenticate("auth-jwt")`. The login route and
`POST /api/v1/customers` stay public; see the note at the end of this file. A token carries
`userId`, `username` and `role`, plus issuer `corporate-api`, audience `corporate-clients` and a
one-hour expiry. The secret comes from `JWT_SECRET`; the in-code fallback is for local runs only.

| Operation | ADMIN | CLERK |
|---|---|---|
| Create / read orders | yes | yes |
| Confirm (`PUT … {"status":"CONFIRMED"}`) | yes | yes |
| Cancel (`PUT … {"status":"CANCELLED"}`) | yes | **403** |
| Delete | no DELETE route exists | no DELETE route exists |

`OrderService` records `ORDER_CONFIRMED` / `ORDER_CANCELLED` through the `AuditTrail` port, using
the user id from the JWT rather than the request body. Blocked requests never reach the service,
so a `403` or a domain `409` writes no audit row.

Verification:

- `gradlew test`: **38 tests, 0 failures at the end of Lab 8** (53 after Lab 9's 15 tests, 58 after
  Lab 10's 5).
  `AuthServiceTest` (7) verifies the seeded hashes,
  claim mapping, the one-hour lifetime, expired and tampered tokens, and the role flag;
  `AuditTrailIntegrationTest` (3) covers confirm, cancel and one row per transition.
- `http/lab8-security.http`: **14 requests, 0 failed tests** against a scratch `corporate_demo`
  database — both logins, wrong password, missing/expired/malformed token, admin and clerk
  creation, clerk confirm, two clerk cancels (`403`), admin cancel, an impossible `SHIPPED`
  transition (`409`), and a read.
- The run left exactly two audit rows: `clerk ORDER_CONFIRMED` and `admin ORDER_CANCELLED`.

Run the HTTP file against a scratch database so the Lab 3 counts stay intact:

```powershell
psql -U postgres -d postgres -c "CREATE DATABASE corporate_demo OWNER gigaide;"
.\gradlew.bat flywayMigrate -PflywayUrl=jdbc:postgresql://localhost:5434/corporate_demo
psql -U gigaide -d corporate_demo -f lab3/seed.sql
$env:DB_URL = "jdbc:postgresql://localhost:5434/corporate_demo"
$env:DB_PASSWORD = "<from pgpass>"        # plus JWT_SECRET in a real deployment
.\gradlew.bat installDist
java -cp "build/install/order-app/lib/*" com.example.api.ApplicationKt

docker run --rm --add-host=host.docker.internal:host-gateway `
  -v "${PWD}:/workdir" -w /workdir `
  jetbrains/intellij-http-client -D http/lab8-security.http
```

## Laboratory 9 — unit and integration tests

| Piece | Code |
|---|---|
| Repository fake | `support/InMemoryOrderRepository.kt` — mutable map behind the real `OrderRepository` port |
| Unit tests | `orders/OrderDomainUnitTest.kt` — 6 tests, no database, no Docker |
| Container base | `support/DatabaseTest.kt` — `postgres:14.8` via Testcontainers + Flyway V1–V9 |
| Integration tests | `orders/ExposedOrderRepositoryContainerTest.kt` — 6 tests against that container |
| API tests | `api/OrderApiTest.kt` — Ktor `testApplication`: 201 happy path, 400 validation, 401 no token |
| Test report | `docs/lab9-testing.md` |

Dependencies added to `build.gradle.kts`: `ktor-server-test-host:3.4.4`,
`org.testcontainers:testcontainers`, `:postgresql`, `:junit-jupiter` at **1.21.4**, and Flyway
10.22.0 in the test runtime so the base class can apply `db/migration` to the container. JUnit 5
was already enabled with `useJUnitPlatform()`.

- **Unit tests** run the real `OrderService` and `Order` aggregate against the in-memory fake and
  finish in milliseconds: create, confirm, cancel a `SHIPPED` order (`InvalidOrderStateException`
  via `assertFailsWith`), empty item list (`IllegalArgumentException`), unknown customer, and
  illegal `changeStatus` targets.
- **Integration tests** start `PostgreSQLContainer<Nothing>("postgres:14.8")` once in `@BeforeAll`,
  open a HikariCP pool through `DatabaseFactory.open`, apply the nine migrations, and truncate
  `audit_log, order_items, orders, products, customers` before each test. They cover atomic
  create, `findWithItems`, rollback of a failed insert (unknown customer leaves 0 orders and 0
  items), optimistic locking (`OptimisticLockException` on a stale snapshot), `updateStatus`, and
  `findPendingOlderThan`.
- **API tests** call the real `module(...)` through `testApplication`, so routing, JWT
  authentication and JSON serialization are the production code; only persistence is the fake.
  The happy path asserts `201`, `status=PENDING` and `total="25.00"` as a JSON string.

Testcontainers 1.21.4 is required on this machine: 1.20.4's Docker handshake fails against Docker
Engine 29.9.3 (API 1.56), while 1.21.4 works with no `api.version` override.

Verification — `.\gradlew.bat cleanTest test`:

```
53 tests, 0 failures, 0 errors, 0 skipped   (38 existing + 6 unit + 6 container + 3 API)
```

Docker must be running for the six container tests. Gradle's HTML report is written to
`build/reports/tests/test/index.html`, the console capture is `logs\lab9-tests.txt`, and
`docs/lab9-testing.md` lists every test method and its assertion.

## Laboratory 10 — Docker, structured logging, metrics and health

| Piece | Code / file |
|---|---|
| Fat JAR | Shadow plugin `8.3.11`; `.\gradlew.bat shadowJar` → `build/libs/app.jar` (31,551,481 bytes), manifest `Main-Class: com.example.api.ApplicationKt` |
| Image | `Dockerfile`: `gradle:8-jdk17` build stage → `eclipse-temurin:17-jre` runtime stage, `app.jar`, `curl`, `HEALTHCHECK`, exec-form `ENTRYPOINT` |
| Stack | `docker-compose.yml`: `postgres:14.8` with named volume + V1–V9 init scripts, `order-app` with `DB_URL=jdbc:postgresql://postgres:5432/corporate_dev`, port `8080:8080`, `stop_grace_period: 30s` |
| JSON logs | `src/main/resources/logback.xml` (`LoggingEventCompositeJsonEncoder`, logstash-logback-encoder 8.1) + `api/RequestLogging.kt` |
| Health | `GET /health` → `SELECT 1` → `{"status":"UP"}` (or `503 {"status":"DOWN"}`) |
| Metrics | `GET /metrics` → Prometheus scrape with `http_server_requests_seconds_count`; `MicrometerMetrics` timer `http.server.requests` |
| Graceful shutdown | `api/Application.kt`: Ktor `stop(2000, 20000)` then HikariCP close; script `scripts/lab10-graceful-shutdown.ps1` |
| Tests | `api/Lab10OperationsTest.kt` — 5 `testApplication` tests (health UP/DOWN, metrics, request id, MDC correlation) |
| Report | `docs/lab10-deployment.md`; optional requests `http/lab10-operations.http` |

`gradlew run` still runs Lab 1's `com.example.MainKt`; only the shaded JAR manifest points at the
Ktor API (`ManifestResourceTransformer` overrides the manifest inherited from the `application`
plugin). The fat JAR bundles Ktor/Netty, Exposed, HikariCP, PostgreSQL driver, Logback + Logstash
encoder and Micrometer, so the runtime image needs no dependency directory.

```powershell
.\gradlew.bat shadowJar
docker build -t order-app .
docker compose up -d --build
docker compose ps
curl.exe -sS http://localhost:8080/health
curl.exe -sS http://localhost:8080/metrics
```

- **Structured logs:** one JSON object per line with `timestamp`, `level`, `logger`, `message`,
  `requestId`, `userId` (plus `thread`; `stackTrace` when an exception is logged). `RequestLogging`
  accepts a sane `X-Request-ID` or generates a UUID, echoes it in the response, and maps the JWT
  principal to `userId` (`anonymous` on public routes; `service`/`anonymous` on startup/shutdown
  lines). Container evidence `logs\lab10-app-logs.jsonl` had 14 lines, all valid JSON, all six
  fields present; a request with `X-Request-ID: lab10-container-demo-001` logged that ID with the
  admin UUID as `userId`.
- **Health and metrics:** the container health check calls `/health`, which executes `SELECT 1`
  through the Exposed transaction and returns compact `{"status":"UP"}`. `/metrics` returns
  `text/plain` with `http_server_requests_seconds_count{address=...,method="GET",route="/api/v1/orders",status="200",throwable="n/a"} 1`
  and the other timer/JVM series.
- **Graceful shutdown:** the app disables Ktor's and HikariCP's individual hooks and owns one hook:
  log signal, `server.stop(grace = 2 s, timeout = 20 s)`, then `dataSource.close()`. The reproduction
  script holds `ACCESS EXCLUSIVE` on `orders` for 8 s, starts `GET /api/v1/orders`, waits until
  PostgreSQL shows the SELECT waiting on the lock, then sends SIGTERM. Result: the request returned
  **200 in 7.92 s** (7.9 s after SIGTERM), the access log line was written, HikariCP logged
  `Shutdown initiated/completed`, then `Shutdown complete`; container `ExitCode=143`,
  `OOMKilled=false` (no SIGKILL), ~11.5 s after the lock started.
- **Tests:** 5 new tests in `Lab10OperationsTest` cover `/health` UP + probe invocation, `/health`
  DOWN on failure, `http_server_requests_seconds_count` tags, Logback MDC `requestId`/`userId` for
  anonymous and authenticated calls, and generated/invalid `X-Request-ID` replacement.

Verification — `.\gradlew.bat cleanTest test`:

```
58 tests, 0 failures, 0 errors, 0 skipped   (53 from Labs 1–9 + 5 Lab 10)
```

`http/lab10-operations.http` run through the Dockerized JetBrains HTTP client against the compose
stack reported `5 requests completed, 0 have failed tests` (`logs\lab10-http-client.txt`): health,
metrics scrape, admin login, correlated `GET /api/v1/orders` and a generated `X-Request-ID`.

Evidence: `logs\lab10-docker-build.txt`, `logs\lab10-health.txt`, `logs\lab10-metrics.txt`,
`logs\lab10-app-logs.jsonl`, `logs\lab10-tests.txt`, `logs\lab10-summary.txt`,
`logs\lab10-graceful-shutdown.txt`, `logs\lab10-graceful-app.jsonl` and
`docs\lab10-graceful-shutdown.png`. `docker compose down -v` removes the stack and resets the
database volume; `docker compose up -d` reruns the V1–V9 init scripts.

## Project layout

```
order-app/
  build.gradle.kts
  settings.gradle.kts
  gradle.properties
  Dockerfile                 # Lab 10: multi-stage Gradle build + Temurin JRE runtime
  docker-compose.yml         # Lab 10: postgres:14.8 (volume) + order-app
  .dockerignore
  RUN-LAB1.cmd
  RUN-LAB2.cmd
  scripts/lab10-graceful-shutdown.ps1  # SIGTERM + in-flight request evidence
  lab3/                      # schema.sql, seed.sql, queries.sql, explain.sql
  db/migration/              # Flyway V1..V9 (also mounted as Compose init scripts)
  flyway.conf                # session-level PostgreSQL advisory lock for V5
  http/lab6-orders.http      # Lab 6 REST deliverable, runnable with the ijhttp CLI
  http/lab8-security.http    # Lab 8 login, 401/403/409 scenarios
  http/lab10-operations.http # Lab 10 health, metrics, login, correlated order read
  docs/lab4-boundaries.md
  docs/lab6-reflection.md
  docs/lab7-migrations.md
  docs/lab8-security.md
  docs/lab9-testing.md
  docs/lab10-deployment.md
  docs/lab10-graceful-shutdown.png
  src/main/kotlin/com/example/
    Main.kt                  # Lab 1: SELECT version(), SELECT 1
    shared/infrastructure/   # DatabaseFactory (Hikari + Exposed, optional hook)
    shared/events/           # DomainEvent, OrderPlaced, InProcessEventBus
    customers/domain/        # Customer
    customers/application/   # CustomerRepository, CustomerService
    customers/infrastructure/# Customers, CustomerEntity, repositories, subscriber
    orders/domain/           # Product, Order, OrderItem, OrderStatus
    orders/application/      # OrderRepository, OrderService, ports, AuditTrail
    orders/infrastructure/   # tables, ExposedOrderRepository, ExposedProductPrices,
                             # ExposedAuditTrail
    security/                # User, Role, Users table, AuthService, JwtService, BCrypt
    api/                     # DTOs, routes, RequestLogging, CustomerLookupAdapter, composition root
    lab2/                    # Lab 2 script + its DSL helpers
  src/test/kotlin/com/example/
    api/                     # Ktor testApplication tests: OrderApiTest, Lab10OperationsTest, ...
    architecture/            # ArchUnit boundary rules
    orders/                  # service invariants, event delivery, repository integration,
                             # optimistic locking, audit trail, Lab 9 unit + container tests
    security/                # login, token lifetime, expired/tampered tokens, roles
    shared/                  # ConnectionPoolLoadTest
    support/                 # TestDatabase + fixtures for corporate_test, InMemoryOrderRepository,
                             # DatabaseTest (Testcontainers)
  src/main/resources/logback.xml        # Lab 10 JSON encoder for production/container logs
  src/test/resources/logback-test.xml   # HikariCP + Exposed DEBUG for tests only
  logs/                      # ignored by git; captured in proof-of-work.zip
```

## Build and run

```powershell
.\gradlew.bat build          # compile + test
.\gradlew.bat test           # full suite (58): corporate_test + one Testcontainers PostgreSQL
.\gradlew.bat test --tests "com.example.orders.OrderDomainUnitTest" --tests "com.example.api.OrderApiTest"  # Lab 9, no database or Docker needed
.\gradlew.bat flywayMigrate  # Lab 7/8: apply db/migration to corporate_dev
.\gradlew.bat flywayInfo     # show applied and pending versions
.\gradlew.bat run            # Lab 1: connect and print the PostgreSQL version
.\gradlew.bat lab2           # Lab 2: DSL + DAO + validation + rollback demo
.\gradlew.bat installDist    # produces build/install/order-app/bin/order-app.bat
.\gradlew.bat shadowJar      # Lab 10: produces build/libs/app.jar (API main class, all deps)
java -jar build\libs\app.jar # run the fat JAR (needs DB_URL / DB_PASSWORD, default native DB)
docker build -t order-app .  # Lab 10: multi-stage image
docker compose up -d --build # Lab 10: postgres:14.8 + order-app, API on http://localhost:8080
docker compose down          # stop the stack (add -v to delete the database volume)
```

Expected output:

```
Connecting to jdbc:postgresql://localhost:5434/corporate_dev (user 'gigaide') ...
Connected successfully.
PostgreSQL : PostgreSQL 14.25, compiled by Visual C++ build 1944, 64-bit
SELECT 1   : 1
```

## GigaIDE setup

Installed: GIGA IDE 2026.1 (build `261.26222.65.2`), launcher
`C:\Program Files\GIGA IDE\GIGA IDE 2026.1\bin\idea64.exe`.

1. **Open** `C:\Users\User\Desktop\System_Analysis\App_Dev\order-app` (the Gradle root).
2. Gradle JVM is auto-detected as JDK 21. If it is not: `Settings → Build, Execution, Deployment →
   Build Tools → Gradle → Gradle JVM → C:\Program Files\Java\jdk-21`.
3. **Database** tool window. The project ships a data source named
   `corporate_dev@localhost` in `.idea\dataSources.xml`:

| Field | Value |
|---|---|
| Host | `localhost` |
| Port | `5434` |
| Database | `corporate_dev` |
| User | `gigaide` |
| Password | the value of `DB_PASSWORD` (the IDE asks once; choose *Save password*) |

   The file contains no password. To put it on the clipboard without printing it:

   ```powershell
   ((Get-Content "$env:APPDATA\postgresql\pgpass.conf")[0] -split ':')[4] | Set-Clipboard
   ```

   Then **Test Connection**. For the Lab 1 deliverable, expand the tree and screenshot the active
   connection. For Lab 2, refresh `corporate_dev → public` so `customers`, `products`, `orders` and
   `order_items` are visible, then open a SQL console and run:

   ```sql
   SELECT * FROM orders ORDER BY created_at;
   SELECT * FROM customers;
   ```

4. Run `Main.kt` from the gutter, or `.\gradlew.bat run` / `.\gradlew.bat lab2`.

Two stale-state rules learned the hard way:

- Setting the **project SDK** does not rebuild the module model. Restart the IDE (or reload the Gradle
  project) after changing it, otherwise `No JDK for module 'order-app.main'` persists.
- After `setx DB_PASSWORD`, restart GigaIDE so its run configurations inherit the variable.

## Troubleshooting

- **`password authentication failed`** — `DB_PASSWORD` does not match the role. Reset it:
  `psql -w -h localhost -p 5434 -U postgres -d postgres -c "ALTER ROLE gigaide PASSWORD '<new>';"`
  then `setx DB_PASSWORD "<new>"` and open a new window.
- **`Connection refused`** — service stopped: `Start-Service postgresql-x64-14` (Administrator).
- **`DB_PASSWORD is not set`** — `setx DB_PASSWORD "<password>"`, new terminal, restart the IDE.
- **`psql` / `pg_isready` not found** — open a new terminal, or add
  `C:\Program Files\PostgreSQL\14\bin` to PATH. The `.cmd` launchers check that path directly.
- **Wrapper wants to download Gradle** — `gradle-8.9-bin` is cached in `~/.gradle/wrapper/dists`.

## Proof of work

| File | Contents |
|---|---|
| `logs\lab1-psql.txt` | `psql` client, service state, `version()`, `\conninfo`, `\du`, `\l` (pgpass only, `-w`) |
| `logs\lab1-run.txt` | Lab 1 app output with HikariCP INFO and Exposed DEBUG SQL |
| `logs\lab2-run.txt` | full `[0/8]`…`[8/8]` script output, including the expected unique violation |
| `logs\lab2-psql.txt` | `\dt`, `\d` for all four tables, row counts, join and line-total queries |
| `logs\lab3-queries.txt` | the five reporting queries against the seeded schema |
| `logs\lab3-explain.txt` | `EXPLAIN (ANALYZE, BUFFERS)` for the same queries |
| `logs\lab4-api.txt` | live Ktor transcript: 201/201/400/400/404/400 and the delivered `OrderPlaced` |
| `logs\lab5-tests.txt` | full `gradlew test` at Lab 5: 19 tests, HikariCP and Exposed output included |
| `logs\lab5-pool.txt` | HikariCP pool excerpt under 100 concurrent transactions |
| `logs\lab6-http.txt` | `lab6-orders.http` re-run after Lab 8: 16 requests, 0 failed tests |
| `logs\lab7-flyway.txt` | `gradlew flywayInfo` against `corporate_dev`: versions 1–7 applied |
| `logs\lab7-history.txt` | `flyway_schema_history`: seven rows, all `success = t` |
| `logs\lab8-flyway.txt` | `gradlew flywayInfo` after Lab 8: versions 1–9 applied |
| `logs\lab8-http.txt` | `lab8-security.http` through the JetBrains CLI: 14 requests, 0 failed tests |
| `logs\lab8-audit.txt` | `audit_log` after the run: clerk confirm + admin cancel, no rows from 403/409 |
| `logs\lab9-tests.txt` | `gradlew cleanTest test` at Lab 9: every test PASSED, 0 failed, Testcontainers output included |
| `logs\lab9-summary.txt` | Lab 9 per-class summary from the JUnit XML: 53 tests, 0 failures, 0 errors, 0 skipped |
| `docs\lab9-testing.md` | Lab 9 test report: per-class counts, every test method and its assertion |
| `logs\lab10-docker-build.txt` | `docker build -t order-app .`: multi-stage build, `shadowJar`, image export |
| `logs\lab10-health.txt` | `curl -i /health` against the compose stack: `200`, `{"status":"UP"}` |
| `logs\lab10-metrics.txt` | full Prometheus scrape (161 lines) with `http_server_requests_seconds_count` series |
| `logs\lab10-app-logs.jsonl` | `docker logs` of the app container: every line valid JSON with all six fields |
| `logs\lab10-graceful-shutdown.txt` | SIGTERM while `GET /api/v1/orders` was blocked: timeline, HTTP 200, exit 143, log order |
| `logs\lab10-graceful-app.jsonl` | container JSON logs for the graceful shutdown run (signal, access log, pool close) |
| `logs\lab10-tests.txt` / `logs\lab10-summary.txt` | `gradlew cleanTest test` at Lab 10: 58 tests, 0 failures, 0 errors, 0 skipped |
| `logs\lab10-http-client.txt` | `lab10-operations.http` via `jetbrains/intellij-http-client`: 5 requests, 0 failed tests |
| `docs\lab10-deployment.md` | Lab 10 report: Dockerfile/Compose, JSON schema, `/health`, `/metrics`, shutdown, tests |
| `docs\lab10-graceful-shutdown.png` | screenshot of the captured graceful-shutdown evidence |

The GigaIDE screenshots are the one manual deliverable: open the Database tool window, connect to
`corporate_dev@localhost`, refresh `public`, and capture the schema tree and the two SQL-console queries
listed above. Everything else is reproducible with the commands in this file.

### Docker rollback

The old container is gone; its volume is kept as `corporate_pgdata`. Recreating it requires stopping the
native service first (both bind 5434):

```powershell
Stop-Service postgresql-x64-14        # Administrator
docker run -d --name pg-corporate -p 5434:5432 -v corporate_pgdata:/var/lib/postgresql/data postgres:14.8
```

## Notes for the following labs

- Flyway migrations are **append-only**. Lab 10 makes no schema change; any future migration must
  be `V10__…`. Never edit V1–V9 after they have been applied, or `flywayValidate` fails on the
  checksum.
- Testcontainers **1.21.4** is pinned for Docker Engine 29 (API 1.56). Do not downgrade to 1.20.4:
  its Docker handshake fails with a 400 from `/info` on this machine.
- `ExposedOrderRepositoryContainerTest` needs Docker running. The other 52 tests do not start a
  container; the unit + API tests need neither Docker nor PostgreSQL.
- `CREATE INDEX CONCURRENTLY` needs both `executeInTransaction=false` in its `.sql.conf` and
  `flyway.postgresql.transactional.lock=false` in `flyway.conf`.
- Lab 8 tokens are HMAC-SHA256 with a one-hour expiry and no refresh token. A real deployment sets
  `JWT_SECRET`; the in-code fallback is for local runs.
- `POST /api/v1/customers` is still public because Lab 8 only asks to protect the order routes.
  Wrapping it in `authenticate("auth-jwt")` is a one-line change if that is wanted later.
- Exposed **1.0.0** uses `org.jetbrains.exposed.v1.*`; the syllabus snippets are 0.4x/0.5x code.
- The SQL logger is named **`Exposed`** (not `org.jetbrains.exposed`).
  `src/test/resources/logback-test.xml` sets it to DEBUG for tests; `src/main/resources/logback.xml`
  is the Lab 10 JSON encoder at INFO, so Lab 1/Lab 2 runs print one JSON object per line with the
  same fields as the container logs.
- Lab 10 Compose publishes only `8080:8080`; PostgreSQL is reachable only on the Compose network
  as `postgres:5432`, so the native Windows service on 5434 is unaffected. Container schema setup
  uses the Flyway scripts as one-time `docker-entrypoint-initdb.d` SQL; the Gradle `flyway*` tasks
  remain the migration path for native databases (`corporate_dev`, `corporate_test`).
