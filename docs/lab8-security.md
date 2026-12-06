# Laboratory 8 — JWT authentication, RBAC and audit logging

## Schema

Two append-only migrations extend the Lab 7 history:

| Version | File | Change |
|---|---|---|
| V8 | `V8__create_users.sql` | `users` (unique username, role check) and two BCrypt-seeded accounts |
| V9 | `V9__create_audit_log.sql` | `audit_log` (user, action, order, timestamp) and `idx_audit_log_order_id` |

V8 seeds `admin` / `admin123` with role `ADMIN` and `clerk` / `clerk123` with role `CLERK`.
Only the BCrypt hashes are stored; the plaintext exists in the course handout and in the local
`.http` file. The hashes use cost 10 and are verified by `at.favre.lib:bcrypt`.

`audit_log` intentionally has no foreign keys. An audit entry must survive the deletion of the
user or order it refers to; a cascading foreign key would silently erase the trail.

## Token flow

`POST /api/v1/auth/login` is the only public endpoint. `AuthService` loads the account, verifies
the BCrypt hash, and asks `JwtService` for a token. Both an unknown username and a wrong password
return the same `401 {"error":"invalid username or password"}`, so the response itself does not
confirm which accounts exist.

The token carries `userId`, `username` and `role`, plus issuer `corporate-api`, audience
`corporate-clients`, `iat`, and `exp` one hour later. It is signed with HMAC-SHA256. The Ktor
`Authentication` plugin verifies signature, issuer, audience and expiry on every protected call;
`validate` then converts the claims into a `UserPrincipal` that routes can read.

The secret comes from `JWT_SECRET`, with `JWT_ISSUER` and `JWT_AUDIENCE` as optional overrides.
The fallback in `Application.kt` (`lab8-dev-secret-change-me-32-bytes-min`) exists so the lab runs
without configuration; a deployment that keeps it would let anyone mint valid tokens.

## Authorization

All `/api/v1/orders` routes sit inside `authenticate("auth-jwt")`. The login route is registered
outside that block, so it needs no token.

| Operation | ADMIN | CLERK | Notes |
|---|---|---|---|
| `POST /orders` | yes | yes | both roles may create |
| `GET /orders`, `GET /orders/{id}` | yes | yes | both roles may read |
| `PUT /orders/{id}/status` → `CONFIRMED` | yes | yes | normal confirm |
| `PUT /orders/{id}/status` → `CANCELLED` | yes | **403** | the destructive transition |
| `DELETE /orders/{id}` | — | — | Lab 6 deliberately has no DELETE route |

The role check is a property of `Role` (`canCancelOrders`), evaluated in the route before the
use case runs. A forbidden request never reaches `OrderService`, so it cannot change state or
write an audit row. Domain rules still apply to ADMIN: `SHIPPED` is not a legal target and a
second cancel is rejected with `409`, not `403`.

The customers route remains public. The handout only asks to protect the order routes; in a
production system `POST /customers` would use the same `authenticate` block, probably with an
ADMIN-only requirement.

## Audit trail

`OrderService` receives an `AuditTrail` port and an optional actor id. Every successful
`confirmOrder` / `cancelOrder` call with an actor records `ORDER_CONFIRMED` or `ORDER_CANCELLED`
with the JWT user id. The API always passes `principal.userId`; the default no-op exists only so
the pre-Lab-8 service tests keep compiling.

The audit insert is a separate transaction after the order update commits. That keeps the
optimistic-lock transaction small, but it means a crash between the two statements would leave a
change without its audit row. A stricter design would move both statements into one transaction
inside the repository, at the cost of coupling the repository to the audit port.

## Verification

- `gradlew test`: **38 tests, 0 failures**. The ten new tests are `AuthServiceTest` (BCrypt
  verification of the actual V8 hashes, claim mapping, one-hour lifetime, expired and tampered
  tokens, role policy) and `AuditTrailIntegrationTest` (confirm, cancel, one row per transition).
- `http/lab8-security.http`: **14 requests, 0 failed tests** against a scratch `corporate_demo`
  database. It covers both logins, a wrong password, a missing token, an expired token, a
  malformed token, admin and clerk order creation, clerk confirm, two clerk cancel attempts
  (`403`), admin cancel, an impossible `SHIPPED` transition (`409`), and a final read.
- The run left exactly two audit rows:

  ```
  clerk | CLERK | ORDER_CONFIRMED
  admin | ADMIN | ORDER_CANCELLED
  ```

  The blocked `403` and `409` requests produced no rows because they never reached the service.
