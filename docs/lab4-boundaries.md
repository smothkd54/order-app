# Laboratory 4 — module boundaries and enforcement

## Shape

The project stays a single Gradle module; the boundaries are packages, not
subprojects:

| Package | Contents | May depend on |
|---|---|---|
| `com.example.customers.domain` | `Customer` | nothing |
| `com.example.customers.application` | `CustomerRepository`, `CustomerService` | `customers.domain` |
| `com.example.customers.infrastructure` | `Customers` table, `CustomerEntity`, `ExposedCustomerRepository`, `CustomerSubscriber` | `customers.application`, `shared.events` |
| `com.example.orders.domain` | `Order`, `OrderItem`, `OrderStatus`, `Product`, `InvalidOrderStateException` | nothing |
| `com.example.orders.application` | `OrderRepository`, `OrderService`, `NewOrderItem`, `CustomerLookup`, `ProductPrices` | `orders.domain`, `shared.events` |
| `com.example.orders.infrastructure` | `Orders` / `OrderItems` / `Products` tables, `ExposedOrderRepository`, `ExposedProductPrices` | `orders.application`, `orders.domain`, `customers.infrastructure` (the `Customers` table object only) |
| `com.example.shared` | `DatabaseFactory`, `DomainEvent`, `OrderPlaced`, `InProcessEventBus` | nothing project-specific |
| `com.example.api` | DTOs, routes, `CustomerLookupAdapter`, composition root | everything above |

Domain and application never see the other module. The single cross-module
import is infrastructure-to-infrastructure: `orders.infrastructure.Orders`
declares `customer_id ... references Customers.id`, so it needs the customers
table object for the foreign key (and the Lab 2 join reads customer name and
email from it). That edge is deliberate and does not violate the lab's rule,
which forbids `customers → orders`, not the reverse. Everything else crosses
through `shared.events` or the `CustomerLookup` port; `api` is the only package
that imports both application layers.

## The two cross-module cases

1. **Orders needs to know a customer exists.** `OrderService` depends on
   `CustomerLookup` (a one-method port in `orders.application`). The
   implementation, `CustomerLookupAdapter`, lives in `api` and delegates to
   `CustomerService`. `orders` therefore compiles without `customers` on its
   import list.
2. **Customers reacts to a placed order.** The event contract
   `DomainEvent` / `OrderPlaced` lives in `shared.events`, not in `orders`. This
   is the one recorded deviation from the lab text ("define a domain event in
   the Orders module"): if `OrderPlaced` sat in `orders`, `CustomerSubscriber`
   in `customers.infrastructure` would have to import `orders.domain`, which the
   lab's own boundary rule forbids. `shared` is the neutral package both sides
   may depend on.

Delivery is in-process: `OrderService.placeOrder` commits the order through
`OrderRepository.save`, then publishes to `InProcessEventBus` (a
`MutableSharedFlow` with `replay = 0`, `extraBufferCapacity = 64`). The
subscriber is started with `CoroutineStart.UNDISPATCHED` before the Netty server
binds, so no event is published into an empty flow. Delivery is at-most-once and
lost on restart; that is acceptable for a log-only subscriber and is stated here
rather than hidden.

## Enforcement

`internal` is not used. These are packages inside one compilation unit, and
Kotlin's `internal` is module-wide, so it cannot express "orders must not see
customers". The lab offers ArchUnit as the alternative, and that is what is
installed (`src/test/kotlin/com/example/architecture/ModuleBoundariesTest.kt`,
ArchUnit 1.5.1):

- `customers` (any subpackage) must not depend on `orders`;
- `orders.domain` and `orders.application` must not depend on `customers`.

Both rules run in `gradlew test` against the compiled class files, so a stray
import fails the build instead of surviving review. `api` is deliberately
outside both rules because it is the composition root, and
`orders.infrastructure → customers.infrastructure` is deliberately outside them
because it is the foreign key, not a business dependency.

The order state machine is enforced on the aggregate, not in the service:
`Order.confirm()` accepts only `PENDING` with at least one item, and
`Order.cancel()` rejects `SHIPPED` and `CANCELLED`. The service tests exercise
those transitions against an in-memory repository, so they run without a
database.
